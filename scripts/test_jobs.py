"""Exercise the job CLI across actual processes without using the developer's registry."""
import os
from pathlib import Path
import shutil
import subprocess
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
        self.env = {k: v for k, v in os.environ.items() if not k.startswith("TARA_")}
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

    def test_newer_install_wins_while_device_is_busy(self):
        child = self.holder()
        scripts = self.home / "scripts"
        scripts.mkdir()
        for name in ("tara_jobs.py", "android-emulator"):
            shutil.copy(SCRIPTS / name, scripts)
        android = self.home / "android"
        android.mkdir()
        apk = android / "app/build/outputs/apk/emulator/app-emulator.apk"
        apk.parent.mkdir(parents=True)
        gradle = android / "gradlew"
        gradle.write_text(f'#!/bin/sh\necho "$BUILD" > "{apk}"\n')
        adb = self.home / "adb"
        adb.write_text('#!/bin/sh\ncat "$5" >> "$HOME/installed"\n')
        for path in (gradle, adb):
            path.chmod(0o700)
        self.env.update(PATH=str(self.home) + os.pathsep + os.environ["PATH"], TARA_WAIT_SECONDS="12")
        command = (scripts / "android-emulator", "--install", "emulator-5554")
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


if __name__ == "__main__":
    unittest.main()
