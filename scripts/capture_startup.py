#!/usr/bin/env python3
"""Record an unmodified cold start on the CI emulator with system animation enabled."""
import pathlib
import subprocess
import time

PACKAGE = "io.github.upasnarayan.midnightchess"
OUTPUT = pathlib.Path("app/build/reports/androidTests/startup-validation")
OUTPUT.mkdir(parents=True, exist_ok=True)


def adb(*args):
    return subprocess.run(["adb", *args], check=True, text=True, capture_output=True).stdout.strip()


original = adb("shell", "settings", "get", "global", "animator_duration_scale")
recorder = None
try:
    adb("shell", "settings", "put", "global", "animator_duration_scale", "1")
    adb("shell", "am", "force-stop", PACKAGE)
    recorder = subprocess.Popen(
        ["adb", "shell", "screenrecord", "--time-limit", "5", "--size", "540x960",
         "/sdcard/Download/midnight-cold-start.mp4"],
        stdout=subprocess.PIPE, stderr=subprocess.PIPE,
    )
    time.sleep(0.5)
    print(adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity"))
    stdout, stderr = recorder.communicate(timeout=20)
    if recorder.returncode:
        raise RuntimeError(f"Screen recording failed: {stdout!r} {stderr!r}")
    adb("pull", "/sdcard/Download/midnight-cold-start.mp4", str(OUTPUT / "actual-cold-start.mp4"))
finally:
    if recorder is not None and recorder.poll() is None:
        recorder.terminate()
        recorder.wait(timeout=10)
    if original == "null":
        adb("shell", "settings", "delete", "global", "animator_duration_scale")
    else:
        adb("shell", "settings", "put", "global", "animator_duration_scale", original)
