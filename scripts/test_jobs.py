"""Exercise the job CLI across actual processes without using the developer's registry."""
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import time
import unittest

SCRIPTS = Path(__file__).resolve().parent
JOBS = SCRIPTS / "tara_jobs.py"


class Jobs(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.home = Path(temp.name)
        self.env = {k: v for k, v in os.environ.items()
                    if not k.startswith("TARA_") and k != "ANDROID_HOME"}
        self.env.update(HOME=temp.name, TARA_ALLOW_PRESSURE="1", TARA_WAIT_SECONDS="0")

    def cli(self, *args, **env):
        return subprocess.run([JOBS, *args], env={**self.env, **env}, timeout=8,
                              text=True, capture_output=True)

    def start(self, *args, **env):
        child = subprocess.Popen(args, env={**self.env, **env}, stderr=subprocess.PIPE, text=True)
        self.addCleanup(child.communicate, timeout=5)
        self.addCleanup(child.kill)
        return child

    def wait_for(self, text):
        end = time.monotonic() + 6
        while time.monotonic() < end:
            status = self.cli().stdout
            if text in status:
                return status
            time.sleep(.05)
        self.fail(f"Missing {text} in {status}")

    def holder(self):
        child = self.start(JOBS, "--label", "reader", "--device", "emulator-5554", "--", "sleep", "60")
        self.wait_for("· reader (")
        return child

    def fake_adb(self, directory):
        directory.mkdir(parents=True, exist_ok=True)
        adb = directory / "adb"
        adb.write_text('#!/bin/sh\nif [ "$1" = "start-server" ]; then exit 0; fi\n'
                       'cat "$5" >> "$HOME/installed"\n')
        adb.chmod(0o700)
        return adb

    def checkout(self, base):
        scripts = base / "scripts"
        scripts.mkdir(parents=True)
        for name in ("tara_jobs.py", "android-emulator"):
            shutil.copy(SCRIPTS / name, scripts)
        apk = base / "android/app/build/outputs/apk/emulator/app-emulator.apk"
        apk.parent.mkdir(parents=True)
        gradle = base / "android/gradlew"
        gradle.write_text(f'#!/bin/sh\nprintf "%s\\n" "$BUILD" > "{apk}"\n')
        gradle.chmod(0o700)
        return scripts / "android-emulator", apk

    def fake_ios_tools(self):
        bin_dir = self.home / "bin"
        bin_dir.mkdir(parents=True, exist_ok=True)
        devices = ('{"devices":{"iOS 27.0":[{"udid":"SIM-UUID",'
                   '"name":"Tara unit and UI tests (27.3)","state":"Shutdown"}]}}')
        xcrun = bin_dir / "xcrun"
        xcrun.write_text('#!/bin/sh\n'
                         'if [ "$1" = "--sdk" ]; then echo 27.3; exit 0; fi\n'
                         'if [ "$1" = "simctl" ] && [ "$2" = "list" ]; then\n'
                         f"  printf '%s\\n' '{devices}'\n"
                         '  exit 0\n'
                         'fi\n'
                         'exit 0\n')
        xcodebuild = bin_dir / "xcodebuild"
        xcodebuild.write_text('#!/bin/sh\nexit 0\n')
        for path in (xcrun, xcodebuild):
            path.chmod(0o700)
        return bin_dir

    def test_device_is_exclusive_until_owner_dies(self):
        child = self.holder()
        self.assertEqual(self.cli("--device", "other", "--", "true").returncode, 0)
        command = ("--device", "emulator-5554", "--", "touch", self.home / "started")
        busy = self.cli(*command)
        self.assertEqual(busy.returncode, 75, busy.stderr)
        self.assertIn("reader", busy.stderr)
        self.assertFalse((self.home / "started").exists())
        child.kill()
        child.wait(timeout=5)
        self.assertEqual(self.cli(*command).returncode, 0)
        self.assertTrue((self.home / "started").exists())

    def test_dependency_wakes_without_a_model_or_another_status_call(self):
        child = self.holder()
        key = next(line.split()[0] for line in self.cli().stdout.splitlines() if "· reader (" in line)
        waiter = self.start(JOBS, "--label", "next", "--", "true", TARA_AFTER=key, TARA_WAIT_SECONDS="10")
        self.wait_for("waiting for reader")
        child.terminate()
        self.assertEqual(waiter.wait(timeout=6), 0)

    def test_same_checkout_output_is_exclusive(self):
        self.start(JOBS, "--output", "ios", "--label", "archive", "--", "sleep", "60")
        self.wait_for("· archive (")
        self.assertEqual(self.cli("--output", "ios", "--", "true").returncode, 75)
        self.assertEqual(self.cli("--output", "android", "--", "true").returncode, 0)

    def test_install_selects_dex_metadata_for_emulator_api(self):
        script, apk = self.checkout(self.home.resolve())
        sdk = self.home / "sdk"
        adb = self.fake_adb(sdk / "platform-tools")
        adb.write_text("""#!/bin/sh
if [ "$1" = start-server ]; then exit 0; fi
if [ "$3" = shell ]; then echo "$API"; exit 0; fi
echo "$3 $5 $6" > "$HOME/installed"
""")
        groups = []
        for low, high in [(31, 2147483647), (28, 30)]:
            dm = apk.parent / str(low) / "app-emulator.dm"
            dm.parent.mkdir()
            dm.touch()
            groups.append(dict(minApi=low, maxApi=high, baselineProfiles=[str(dm.relative_to(apk.parent))]))
        apk.with_name("output-metadata.json").write_text(json.dumps(dict(baselineProfiles=groups)))
        for api, group in [(26, None), (30, 28), (31, 31), (34, 31)]:
            child = self.start(script, "--install", "emulator-5554", ANDROID_HOME=str(sdk), API=str(api))
            self.assertEqual(child.wait(timeout=8), 0, child.stderr.read())
            expected = f"install-multiple {apk} {apk.parent}/{group}/app-emulator.dm" if group else f"install {apk}"
            self.assertEqual((self.home / "installed").read_text().strip(), expected)

    def test_newer_install_wins_while_device_is_busy(self):
        child = self.holder()
        script, apk = self.checkout(self.home)
        bin_dir = self.home / "bin"
        self.fake_adb(bin_dir)
        self.env.update(PATH=str(bin_dir) + os.pathsep + os.environ["PATH"], TARA_WAIT_SECONDS="12")
        command = (script, "--install", "emulator-5554")
        old = self.start(*command, BUILD="old")
        self.wait_for("· Android install (")
        new = self.start(*command, BUILD="new")
        end = time.monotonic() + 5
        while apk.read_text().strip() != "new":
            if time.monotonic() >= end:
                self.fail("Second build was blocked by the first install")
            time.sleep(.05)
        child.terminate()
        self.assertNotEqual(old.wait(timeout=8), 0)
        self.assertEqual(new.wait(timeout=8), 0, new.stderr.read())
        self.assertEqual((self.home / "installed").read_text(), "new\n")

    def test_newer_request_from_other_checkout_wins(self):
        child = self.holder()
        sdk = self.home / "sdk"
        self.fake_adb(sdk / "platform-tools")
        first, first_apk = self.checkout(self.home / "first")
        second, second_apk = self.checkout(self.home / "second")
        (self.home / "first/android/local.properties").write_text(f"sdk.dir={sdk}\n")
        self.env.update(ANDROID_HOME=str(sdk), TARA_WAIT_SECONDS="12")
        old = self.start(first, "--install", "emulator-5554", BUILD="old")
        self.wait_for("· Android install (")
        new = self.start(second, "--install", "emulator-5554", BUILD="new")
        end = time.monotonic() + 5
        while not second_apk.exists() or second_apk.read_text().strip() != "new":
            if time.monotonic() >= end:
                self.fail("Second build was blocked by the first install")
            time.sleep(.05)
        child.terminate()
        self.assertNotEqual(old.wait(timeout=8), 0)
        self.assertEqual(new.wait(timeout=8), 0, new.stderr.read())
        self.assertEqual((self.home / "installed").read_text(), "new\n")
        self.assertEqual(first_apk.read_text().strip(), "old")

    def test_ios_runner_reserves_the_simulator_uuid(self):
        bin_dir = self.fake_ios_tools()
        self.env.update(PATH=str(bin_dir) + os.pathsep + os.environ["PATH"], TARA_WAIT_SECONDS="0")
        holder = self.start(JOBS, "--label", "device user", "--device", "SIM-UUID", "--", "sleep", "60")
        self.wait_for("· device user (")
        busy = subprocess.run([SCRIPTS / "test", "ios"], env=self.env, timeout=8,
                              text=True, capture_output=True)
        self.assertEqual(busy.returncode, 75, busy.stderr)
        self.assertIn("device user", busy.stderr)
        holder.terminate()
        holder.wait(timeout=5)
        self.env.update(TARA_WAIT_SECONDS="8")
        passed = subprocess.run([SCRIPTS / "test", "ios"], env=self.env, timeout=8,
                                text=True, capture_output=True)
        self.assertEqual(passed.returncode, 0, passed.stderr)
        self.assertIn("iOS unit tests passed", passed.stdout)

    def simulator_poster_fixture(self):
        bin_dir = self.fake_ios_tools()
        self.env.update(PATH=str(bin_dir) + os.pathsep + os.environ["PATH"], TARA_WAIT_SECONDS="0")
        data = self.home / "Library/Developer/CoreSimulator/Devices/SIM-UUID/data"
        extension = (data / "Library/Application Support/PRBPosterExtensionDataStore/61/Extensions"
                     "/com.apple.ClockPoster.ClockPosterExtension")
        (extension / "configurations/POSTER").mkdir(parents=True)
        (extension / "descriptors").mkdir(parents=True)
        for relative in ("Library/Application Support/com.apple.PosterKit",
                         "Library/Caches/com.apple.PosterBoard"):
            (data / relative).mkdir(parents=True)
        return data, extension

    def test_ios_runner_resets_broken_poster_data(self):
        data, extension = self.simulator_poster_fixture()
        result = subprocess.run([SCRIPTS / "test", "ios"], env=self.env, timeout=8,
                                text=True, capture_output=True)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("broken poster data", result.stdout)
        self.assertFalse((data / "Library/Application Support/PRBPosterExtensionDataStore").exists())
        self.assertFalse((data / "Library/Application Support/com.apple.PosterKit").exists())
        self.assertFalse((data / "Library/Caches/com.apple.PosterBoard").exists())

    def test_ios_runner_keeps_healthy_poster_data(self):
        data, extension = self.simulator_poster_fixture()
        (extension / "configurations/POSTER/com.apple.posterkit.provider.descriptor.identifier").write_text("clock")
        (extension / "descriptors/DESCRIPTOR").mkdir()
        result = subprocess.run([SCRIPTS / "test", "ios"], env=self.env, timeout=8,
                                text=True, capture_output=True)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertNotIn("broken poster data", result.stdout)
        self.assertTrue((data / "Library/Application Support/PRBPosterExtensionDataStore").exists())
        self.assertTrue((data / "Library/Application Support/com.apple.PosterKit").exists())
        self.assertTrue((data / "Library/Caches/com.apple.PosterBoard").exists())

    def test_registry_wait_expires_with_75(self):
        guard = self.home / ".tara-jobs" / "guard"
        guard.parent.mkdir(mode=0o700)
        ready = self.home / "guard-ready"
        code = (
            "import fcntl, pathlib, time\n"
            f"guard = open({str(guard)!r}, 'a')\n"
            "fcntl.flock(guard, fcntl.LOCK_EX)\n"
            f"pathlib.Path({str(ready)!r}).write_text('yes')\n"
            "time.sleep(20)\n"
        )
        self.start(sys.executable, "-c", code)
        end = time.monotonic() + 5
        while not ready.exists():
            if time.monotonic() >= end:
                self.fail("Guard was not held")
            time.sleep(.05)
        result = self.cli("--", "true")
        self.assertEqual(result.returncode, 75, result.stderr)
        self.assertIn("registry busy", result.stderr)


if __name__ == "__main__":
    unittest.main()
