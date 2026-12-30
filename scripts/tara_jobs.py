#!/usr/bin/env python3
"""Local Tara jobs. Show status without arguments, or reserve resources for a command."""
import argparse
import contextlib
import fcntl
import json
import math
import os
from pathlib import Path
import platform
import socket
import subprocess
import sys
import time
import uuid

ROOT = Path(__file__).resolve().parents[1]
DIRECTORY = Path.home() / ".tara-jobs"
HOST = socket.gethostname()
CORES = os.cpu_count() or 1


def snapshot():
    load = os.getloadavg()[0]
    memory = "memory pressure unknown"
    if sys.platform == "darwin":
        try:
            level = subprocess.check_output(
                ["sysctl", "-n", "kern.memorystatus_vm_pressure_level"],
                stderr=subprocess.DEVNULL, text=True, timeout=2).strip()
            memory = "memory pressure " + {"1": "normal", "2": "warning", "4": "critical"}.get(level, "unknown")
        except (OSError, subprocess.SubprocessError):
            pass
    elif Path("/proc/meminfo").exists():
        for line in Path("/proc/meminfo").read_text().splitlines():
            if line.startswith("MemAvailable:"):
                memory = f"{int(line.split()[1]) // 1024} MiB available"
    return load, memory, f"{HOST} ({platform.system()}) · 1 min load {load:.2f} on {CORES} CPUs · {memory}"


def external_activity():
    """Include older worktrees and GUI builds without exposing command lines."""
    processes = subprocess.check_output(["ps", "-axo", "pid=,pcpu=,comm="], text=True, timeout=5)
    for line in processes.splitlines():
        fields = line.split(None, 2)
        if len(fields) != 3:
            continue
        pid, cpu, executable = fields
        name = Path(executable).name
        if name in {"xcodebuild", "swift-frontend", "java"} or name.startswith("qemu-system-"):
            yield f"{name} pid {pid} ({cpu}% CPU)"


def worktree(platform_name):
    return f"{platform_name}@{ROOT}"


def try_lock(file, mode=fcntl.LOCK_EX):
    try:
        fcntl.flock(file, mode | fcntl.LOCK_NB)
        return True
    except BlockingIOError:
        return False


@contextlib.contextmanager
def registry():
    # Only registration and updates hold this lock. Never sleep or run a job inside it.
    DIRECTORY.mkdir(mode=0o700, exist_ok=True)
    with (DIRECTORY / "guard").open("a") as guard:
        end = time.monotonic() + 5
        while not try_lock(guard):
            if time.monotonic() >= end:
                print("Tara job registry busy for 5s. No job started.", file=sys.stderr)
                sys.exit(75)
            time.sleep(.05)
        yield


def live_jobs(exclude=None):
    jobs = []
    for path in DIRECTORY.glob("*.json"):
        if path.stem == exclude:
            continue
        with path.open() as file:
            # The owner holds the file for its lifetime. No PID reuse or stale timestamps.
            if try_lock(file):
                path.unlink()
                continue
            jobs.append(json.load(file))
    return sorted(jobs, key=lambda job: job["created"])


def describe(job):
    age = max(0, int(time.time() - job["created"]))
    return (f"{job['id']} {job['state']} {age // 60}m{age % 60:02}s · {job['label']} "
            f"({job['branch']}, pid {job['pid']}) · {', '.join(job['resources']) or 'no exclusive resource'}")


def number(name, default):
    try:
        value = float(os.environ.get(name, default))
        if math.isfinite(value) and value >= 0:
            return value
    except ValueError:
        pass
    sys.exit(f"{name} must be a finite nonnegative number.")


@contextlib.contextmanager
def reserve(label, resources, *, test=False, light=False):
    """Yield the descriptor to inherit in the worker, including across exec."""
    limit = number("TARA_WAIT_SECONDS", 900)
    ceiling = number("TARA_MAX_LOAD", 0)
    after = os.environ.get("TARA_AFTER", "").split()
    if not all(len(key) == 12 and all(c in "0123456789abcdef" for c in key) for key in after):
        sys.exit("TARA_AFTER expects space-separated job IDs from scripts/tara_jobs.py.")
    branch = subprocess.run(["git", "branch", "--show-current"], cwd=ROOT, capture_output=True,
                            text=True, timeout=5).stdout.strip() or ROOT.name
    key = uuid.uuid4().hex[:12]
    path = DIRECTORY / (key + ".json")
    job = dict(id=key, label=label, pid=os.getpid(), branch=branch, resources=sorted(set(resources)),
               created=time.time(), state="waiting")
    deadline = time.monotonic() + limit
    delay = 1
    previous = None
    with contextlib.ExitStack() as stack:
        # Older worktrees take this exclusively. Updated runners can share it.
        legacy = stack.enter_context((Path.home() / ".tara-tests.lock").open("a")) if test else None
        owner = None
        while True:
            if previous and time.monotonic() >= deadline:
                print(f"Wait expired after {limit:g}s: {previous}. No command started. "
                      "Check scripts/tara_jobs.py and choose another target or a new wait.",
                      file=sys.stderr)
                sys.exit(75)
            load, memory, summary = snapshot()
            with registry():
                if owner is None:
                    owner = stack.enter_context(path.open("x+"))
                    fcntl.flock(owner, fcntl.LOCK_EX)
                others = live_jobs(key)
                # Queue only on contested resources. An install waiting for a
                # device must not prevent the next build using the same folder.
                blockers = []
                contested = set()
                for other in others:
                    held = other["resources"] if other["state"] == "running" else (
                        other.get("queued", []) if other["created"] < job["created"] else [])
                    overlap = set(resources).intersection(held)
                    if overlap or other["id"] in after:
                        blockers.append(other)
                        contested.update(overlap)
                job["queued"] = [] if any(j["id"] in after for j in blockers) else sorted(contested)
                reason = ", ".join(f"{j['label']} [{j['id']}]" for j in blockers)
                if not reason and not light:
                    if ceiling and load > ceiling:
                        reason = f"1 min load above {ceiling:g}"
                    elif memory == "memory pressure critical" and not os.getenv("TARA_ALLOW_PRESSURE"):
                        reason = memory
                if not reason and legacy and not try_lock(legacy, fcntl.LOCK_SH):
                    reason = "older Tara test runner"
                if not reason:
                    job["state"] = "running"
                job["reason"] = reason
                owner.seek(0)
                json.dump(job, owner)
                owner.truncate()
                owner.flush()
            if reason != previous:
                print(f"{summary}\n{describe(job)}" + (f" · waiting for {reason}" if reason else ""),
                      file=sys.stderr, flush=True)
                previous = reason
            if not reason:
                break
            left = deadline - time.monotonic()
            time.sleep(max(0, min(delay, left)))
            delay = min(30, delay * 2)
        yield owner.fileno()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--label", help="Short description, never credentials")
    parser.add_argument("--output", choices=["android", "ios", "js"], help="Worktree build directory")
    parser.add_argument("--device", help="Exclusive emulator serial or simulator UUID")
    parser.add_argument("command", nargs=argparse.REMAINDER)
    args = parser.parse_args()
    command = args.command
    if command[:1] == ["--"]:
        command = command[1:]
    if not command:
        if args.label or args.output or args.device:
            parser.error("Provide a command after --")
        print(snapshot()[2])
        with registry():
            jobs = live_jobs()
        for job in jobs:
            print(describe(job) + (f" · waiting for {job['reason']}" if job["reason"] else ""))
        if not jobs:
            print("No registered Tara jobs.")
        activity = list(external_activity())
        if activity:
            print("Host processes (including registered jobs, Java may be unrelated):")
            print(", ".join(activity[:12]) + (" …" if len(activity) > 12 else ""))
        return
    resources = [worktree(args.output)] if args.output else []
    if args.device:
        resources.append(args.device)
    with reserve(args.label or Path(command[0]).name, resources) as fd:
        os.set_inheritable(fd, True)
        os.execvp(command[0], command)


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        sys.exit(130)
