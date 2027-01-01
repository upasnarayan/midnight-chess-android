#!/usr/bin/env python3
"""Exercise bounded native UI scenarios and collect full-resolution screenshots."""
import argparse
import hashlib
import html
import json
import pathlib
import shutil
import subprocess
import time

PACKAGE = "io.github.upasnarayan.midnightchess"
CHAPTERS = ("01-play", "02-menus-settings", "03-training-endings")


def run(*args, **kwargs):
    result = subprocess.run(args, text=True, capture_output=True, **kwargs)
    if result.returncode:
        raise RuntimeError(f"Command failed: {args!r}\n{result.stdout}\n{result.stderr}")
    return result.stdout.strip()


def adb(*args):
    return run("adb", *args)


def display_configuration(profile):
    width = round(profile["width"] * profile["density"] / 160)
    height = round(profile["height"] * profile["density"] / 160)
    rotate = width > height and profile["name"].startswith("phone-")
    return [
        ("shell", "wm", "size", f"{height}x{width}" if rotate else f"{width}x{height}"),
        ("shell", "settings", "put", "system", "accelerometer_rotation", "0"),
        ("shell", "settings", "put", "system", "user_rotation", "1" if rotate else "0"),
        ("shell", "wm", "density", str(profile["density"])),
        ("shell", "wm", "user-rotation", "lock", "1" if rotate else "0"),
    ]


def write_gallery(output, manifest):
    titles = {
        "01-play": "Loading, play, special moves and promotion",
        "02-menus-settings": "Menus, dialogs, difficulty, colors and privacy",
        "03-training-endings": "Training, rewinds and final boards",
    }
    sections = []
    for chapter in manifest["chapters"]:
        rows, figures = [], []
        for step in chapter["steps"]:
            anchor = html.escape(f"{chapter['id']}-{step['id']}", quote=True)
            rows.append(f"<tr><td><a href='#{anchor}'>{html.escape(step['id'])}</a></td>"
                        f"<td>{html.escape(step['description'])}</td><td>{html.escape(step['status'])}</td></tr>")
            frames = list(step.get("checkpoints", []))
            if "still" in step:
                frames.append(dict(step, timeMs=step.get("endMs", 0)))
            images = []
            for frame in frames:
                name = frame["still"]
                if pathlib.PurePosixPath(name).name != name or not name.endswith(".png"):
                    raise ValueError(f"Invalid screenshot filename: {name}")
                images.append(
                    f"<figure><figcaption><strong>{html.escape(frame['id'])}</strong> · "
                    f"{html.escape(step['status'])}<br>{html.escape(frame['description'])}</figcaption>"
                    f"<img loading='lazy' src='stills/{html.escape(name, quote=True)}' "
                    f"alt='{html.escape(frame['description'], quote=True)}' onclick='openImage(this)'></figure>")
            figures.append(f"<div id='{anchor}' class='gallery'>{''.join(images)}</div>")
        sections.append(
            f"<section><h2>{titles[chapter['id']]}</h2><p>Assertions: {chapter['status']}</p>"
            f"<p>{html.escape(chapter.get('error', ''))} "
            f"<a href='logs/{chapter['id']}.txt'>Assertion log</a></p>"
            f"<table><tr><th>Step</th><th>Coverage</th><th>Status</th></tr>{''.join(rows)}</table>"
            + "".join(figures) + "</section>")
    limitations = "".join(f"<li>{html.escape(value)}</li>" for value in manifest["limitations"])
    (output / "README.html").write_text(
        "<!doctype html><meta charset='utf-8'><title>Midnight Chess screenshot review</title>"
        "<style>body{font:16px system-ui;max-width:1100px;margin:auto;padding:20px;background:#141817;color:#edf0e9;overflow-wrap:anywhere}"
        "img{max-width:100%;height:auto}a{color:#c5e99a}td,th{border:1px solid #63775e;padding:8px;text-align:left}"
        "table{border-collapse:collapse}.gallery{display:grid;grid-template-columns:repeat(auto-fit,minmax(240px,1fr));gap:16px;margin:20px 0}"
        "figure{margin:0}figcaption{font-size:13px;margin:8px 0}section{border-top:1px solid #63775e;padding:20px 0}"
        ".gallery img{max-height:480px;object-fit:contain;cursor:zoom-in}"
        "dialog{max-width:95vw;max-height:95vh;background:#141817;color:#edf0e9;border:1px solid #63775e}"
        "dialog img{max-height:85vh}dialog::backdrop{background:#000c}</style>"
        f"<h1>{html.escape(manifest['profile']['name'])}</h1>"
        f"<p>Assertions: <strong>{manifest['status']}</strong>. This is not visual approval.</p>"
        f"<p>App commit: {html.escape(manifest['appCommit'])}<br>Harness: {html.escape(manifest['harnessCommit'])}</p>"
        "<p>Full-resolution native screenshots, captured while loading screens, dialogs and board states are visible."
        " Click an image to enlarge it. Open after unzipping; no server or internet is needed."
        " No GIFs or videos are generated. Screenshots cannot demonstrate motion; separate native tests check animations.</p>"
        + "".join(sections) + f"<h2>Limits</h2><ul>{limitations}</ul>"
        "<dialog id='viewer'><button onclick='document.getElementById(\"viewer\").close()'>Close</button>"
        "<p id='image-label'></p><img id='full-image' alt=''></dialog>"
        "<script>function openImage(image){const full=document.getElementById('full-image');"
        "full.src=image.src;full.alt=image.alt;document.getElementById('image-label').textContent=image.alt;"
        "document.getElementById('viewer').showModal();}</script>")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=pathlib.Path, required=True)
    parser.add_argument("--profile", type=json.loads, required=True)
    parser.add_argument("--commit", required=True)
    parser.add_argument("--harness", required=True)
    args = parser.parse_args()
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    for folder in ("stills", "logs"):
        (output / folder).mkdir(exist_ok=True)
    if not shutil.which("adb"):
        raise SystemExit("Required capture tool missing: adb")
    profile = args.profile
    width = round(profile["width"] * profile["density"] / 160)
    height = round(profile["height"] * profile["density"] / 160)
    original_font = adb("shell", "settings", "get", "system", "font_scale")
    original_motion = adb("shell", "settings", "get", "global", "animator_duration_scale")
    original_rotation = adb("shell", "settings", "get", "system", "user_rotation")
    original_auto_rotation = adb("shell", "settings", "get", "system", "accelerometer_rotation")
    manifest = {
        "appCommit": args.commit, "harnessCommit": args.harness, "profile": profile,
        "requestedPixels": [width, height], "api": adb("shell", "getprop", "ro.build.version.sdk"),
        "scope": "All primary features on each listed configuration; not exhaustive device or chess-position coverage",
        "limitations": [
            "Disposable Android emulator only; no physical-device, TalkBack, foldable-posture, or multi-window certification",
            "PGN chooser intercepted: no data is sent and receiving apps are not exercised",
            "Storage/engine failures, process death, all engine strengths and every theme RGB are not covered by this tour",
            "Screenshots do not demonstrate motion; separate native tests check reduced motion and animation ordering",
            "Loading screenshots use the real app with background saved-game restoration held by the test",
        ],
        "chapters": [], "status": "failed",
    }
    try:
        for command in display_configuration(profile):
            adb(*command)
        adb("shell", "settings", "put", "system", "font_scale", str(profile["font"]))
        adb("shell", "settings", "put", "global", "animator_duration_scale", "1")
        for application_id in (PACKAGE, f"{PACKAGE}.test"):
            if not adb("shell", "pm", "path", application_id).startswith("package:"):
                raise RuntimeError(f"Gradle did not install {application_id}")
        warmup = adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity")
        for foreground in ("app", "launcher"):
            warmup += "\n" + run("adb", "shell", "uiautomator", "dump",
                                 "/sdcard/Download/midnight-visual-warmup.xml", timeout=30)
            if foreground == "app":
                adb("shell", "am", "force-stop", PACKAGE)
                adb("shell", "input", "keyevent", "KEYCODE_HOME")
        (output / "logs" / "display-warmup.txt").write_text(warmup + "\n")
        for chapter in CHAPTERS:
            entry = {"id": chapter, "status": "failed", "steps": []}
            manifest["chapters"].append(entry)
            start = time.monotonic()
            device_started = round(float(adb("shell", "cat", "/proc/uptime").split()[0]) * 1000)
            try:
                test = subprocess.run(
                    ["adb", "shell", "am", "instrument", "-w", "-e", "class",
                     f"{PACKAGE}.UITourTest", "-e", "tourChapter", chapter,
                     "-e", "tourOrientation", "landscape" if profile["width"] > profile["height"]
                     and profile["name"].startswith("phone-") else "unspecified",
                     "-e", "tourStartMs", str(device_started),
                     f"{PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner"],
                    text=True, capture_output=True, timeout=165)
            except subprocess.TimeoutExpired as failure:
                def text(value):
                    return value.decode(errors="replace") if isinstance(value, bytes) else value or ""
                test = subprocess.CompletedProcess(failure.cmd, 124, text(failure.stdout),
                                                   text(failure.stderr) + "\nInstrumentation timed out.")
                entry["error"] = "Instrumentation exceeded the 165-second chapter limit."
                adb("shell", "am", "force-stop", PACKAGE)
                adb("shell", "am", "force-stop", f"{PACKAGE}.test")
            entry["elapsedSeconds"] = round(time.monotonic() - start, 2)
            (output / "logs" / f"{chapter}.txt").write_text(test.stdout + "\n" + test.stderr)
            remote = f"/sdcard/Android/data/{PACKAGE}/files/visual-review"
            pulled = subprocess.run(["adb", "pull", f"{remote}/{chapter}.json", str(output / f"{chapter}.json")],
                                    text=True, capture_output=True)
            if pulled.returncode:
                entry["error"] = "Chapter report unavailable: " + pulled.stderr.strip()
                chapter_data = {"events": []}
            else:
                chapter_data = json.loads((output / f"{chapter}.json").read_text())
                entry["actualConfiguration"] = {key: chapter_data[key] for key in
                                               ("widthDp", "heightDp", "fontScale", "densityDpi")}
            entry["steps"] = chapter_data["events"]
            for step in entry["steps"]:
                frames = ([step] if "still" in step else []) + step.get("checkpoints", [])
                for frame in frames:
                    adb("pull", f"{remote}/{frame['still']}", str(output / "stills" / frame["still"]))
            success = (
                test.returncode == 0 and "OK (1 test)" in test.stdout and "FAILURES" not in test.stdout
                and entry["steps"] and all(step["status"] == "passed" for step in entry["steps"])
                and all(abs(chapter_data[key] - expected) <= tolerance for key, expected, tolerance in (
                    ("widthDp", profile["width"], 3), ("heightDp", profile["height"], 3),
                    ("densityDpi", profile["density"], 0), ("fontScale", profile["font"], .02)))
            )
            entry["status"] = "passed" if success else "failed"
            if not success and "error" not in entry:
                entry["error"] = "Assertions, instrumentation, or actual screen configuration failed; inspect the log."
        manifest["status"] = "passed" if all(item["status"] == "passed" for item in manifest["chapters"]) else "failed"
    finally:
        cleanup = []
        commands = [("shell", "wm", "size", "reset"), ("shell", "wm", "density", "reset")]
        if original_auto_rotation == "1":
            commands.append(("shell", "wm", "user-rotation", "free"))
        else:
            commands.append(("shell", "wm", "user-rotation", "lock",
                             original_rotation if original_rotation in ("0", "1", "2", "3") else "0"))
        for namespace, name, value in (("system", "font_scale", original_font),
                                       ("global", "animator_duration_scale", original_motion),
                                       ("system", "user_rotation", original_rotation),
                                       ("system", "accelerometer_rotation", original_auto_rotation)):
            commands.append(("shell", "settings", "delete" if value == "null" else "put",
                             namespace, name, *([] if value == "null" else [value])))
        for command in commands:
            result = subprocess.run(["adb", *command], text=True, capture_output=True)
            if result.returncode:
                cleanup.append(result.stdout + result.stderr)
        if cleanup:
            manifest["cleanupErrors"] = cleanup
            manifest["status"] = "failed"
        attempted = {item["id"] for item in manifest["chapters"]}
        for chapter in CHAPTERS:
            if chapter not in attempted:
                manifest["chapters"].append({"id": chapter, "status": "not-run", "steps": [],
                                             "error": "An earlier setup failure prevented this chapter."})
        manifest["files"] = [
            {"path": str(path.relative_to(output)), "bytes": path.stat().st_size,
             "sha256": hashlib.sha256(path.read_bytes()).hexdigest()}
            for path in sorted(output.rglob("*")) if path.is_file() and path.name not in ("manifest.json", "README.html")
        ]
        (output / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")
        write_gallery(output, manifest)
    if manifest["status"] != "passed":
        raise SystemExit("Visual checks failed; inspect manifest.json, logs and screenshots. Nothing was published.")


if __name__ == "__main__":
    main()
