"""Record real Android animations and milestone screenshots on a disposable emulator."""
import json
import os
from pathlib import Path
import subprocess
import time

PACKAGE = "io.github.upasnarayan.midnightchess"
OUT = Path("showcase-evidence")
STAGES = ["01-computer", "02-move", "03-suggest", "04-undo", "05-flip", "05b-local",
          "06-checkmate", "07-reset", "08-new-settings", "09-suggestion-settings", "10-themes"]
requested = os.environ.get("SHOWCASE_STAGES", "")
if requested:
    selected = requested.split(",")
    if any(stage not in STAGES for stage in selected) or len(set(selected)) != len(selected):
        raise ValueError("Unknown or duplicate showcase stage")
    STAGES = selected


def adb(*args):
    return subprocess.check_output(["adb", *args], text=True).strip()


OUT.mkdir(exist_ok=True)
adb("shell", "wm", "size", "1080x2400")
adb("shell", "wm", "density", "420")
adb("shell", "settings", "put", "system", "font_scale", "1.0")
adb("shell", "settings", "put", "global", "animator_duration_scale", "1.0")
adb("shell", "settings", "put", "global", "window_animation_scale", "1.0")
adb("shell", "settings", "put", "global", "transition_animation_scale", "1.0")
adb("shell", "settings", "put", "secure", "immersive_mode_confirmations", "confirmed")
ime = f"{PACKAGE}.test/{PACKAGE}.ShowcaseKeyboard"
adb("shell", "ime", "enable", ime)
adb("shell", "ime", "set", ime)
manifest = []
for stage in STAGES:
    remote = f"/sdcard/Download/{stage}-screen.mp4"
    started = int(float(adb("shell", "cat", "/proc/uptime").split()[0]) * 1000)
    log = (OUT / f"{stage}-recorder.log").open("w")
    recording = subprocess.Popen(["adb", "shell", "screenrecord", "--bit-rate", "8000000",
                                 "--time-limit", "90", remote], stdout=log, stderr=log)
    try:
        time.sleep(1)
        if recording.poll() is not None:
            raise RuntimeError(f"Screen recorder failed for {stage}")
        result = subprocess.run(["adb", "shell", "am", "instrument", "-w", "-e", "class",
                                 f"{PACKAGE}.ShowcaseCaptureTest", "-e", "showcaseStage", stage,
                                 f"{PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner"],
                                text=True, capture_output=True, timeout=75)
        (OUT / f"{stage}-test.log").write_text(result.stdout + result.stderr)
        if result.returncode or "OK (1 test)" not in result.stdout or "FAILURES" in result.stdout:
            raise RuntimeError(f"Native showcase failed for {stage}: {result.stdout}")
    finally:
        if recording.poll() is None:
            pid = adb("shell", "pidof", "screenrecord")
            if not pid.isdigit():
                raise RuntimeError(f"Expected one owned screenrecord PID, got {pid!r}")
            adb("shell", "kill", "-2", pid)
            recording.wait(timeout=15)
        log.close()
    adb("pull", remote, str(OUT / f"{stage}-raw.mp4"))
    for extension in ("png", "json"):
        adb("pull", f"/sdcard/Download/midnight-showcase/{stage}.{extension}",
            str(OUT / f"{stage}.{extension}"))
    if stage in ("08-new-settings", "09-suggestion-settings"):
        adb("pull", f"/sdcard/Download/midnight-showcase/{stage}-settings.png",
            str(OUT / f"{stage}-settings.png"))
    if stage == "10-themes":
        for name in ("green", "blue", "purple", "rose", "amber", "teal"):
            adb("pull", f"/sdcard/Download/midnight-showcase/{stage}-{name}-board.png",
                str(OUT / f"{stage}-{name}-board.png"))
        adb("pull", f"/sdcard/Download/midnight-showcase/{stage}-custom-rgb.png",
            str(OUT / f"{stage}-custom-rgb.png"))
    report = json.loads((OUT / f"{stage}.json").read_text())
    report["recordingStartedMs"] = started
    manifest.append(report)
(OUT / "manifest.json").write_text(json.dumps(manifest, indent=2))
