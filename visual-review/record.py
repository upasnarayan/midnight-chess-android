#!/usr/bin/env python3
"""Record bounded native UI tours; preserve failed chapters and original video."""
import argparse
import base64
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


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=pathlib.Path, required=True)
    parser.add_argument("--profile", type=json.loads, required=True)
    parser.add_argument("--commit", required=True)
    parser.add_argument("--harness", required=True)
    args = parser.parse_args()
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    for folder in ("gifs", "video", "stills", "contact-sheets", "logs"):
        (output / folder).mkdir(exist_ok=True)
    for tool in ("adb", "ffmpeg", "ffprobe"):
        if not shutil.which(tool):
            raise SystemExit(f"Required recording tool missing: {tool}")
    profile = args.profile
    width = round(profile["width"] * profile["density"] / 160)
    height = round(profile["height"] * profile["density"] / 160)
    original_font = adb("shell", "settings", "get", "system", "font_scale")
    original_motion = adb("shell", "settings", "get", "global", "animator_duration_scale")
    manifest = {
        "appCommit": args.commit, "harnessCommit": args.harness, "profile": profile,
        "requestedPixels": [width, height], "api": adb("shell", "getprop", "ro.build.version.sdk"),
        "scope": "All primary features on each listed configuration; not exhaustive device or chess-position coverage",
        "limitations": [
            "Disposable Android emulator only; no physical-device, TalkBack, foldable-posture, or multi-window certification",
            "PGN chooser intercepted: no data is sent and receiving apps are not exercised",
            "Storage/engine failures, process death, all engine strengths and every theme RGB are not covered by this tour",
            "Reduced motion, exact animation ordering, repetition/fifty-move draws, and other rule edge cases use separate tests",
        ],
        "chapters": [], "status": "failed",
    }
    try:
        adb("shell", "wm", "size", f"{width}x{height}")
        adb("shell", "wm", "density", str(profile["density"]))
        adb("shell", "settings", "put", "system", "font_scale", str(profile["font"]))
        adb("shell", "settings", "put", "global", "animator_duration_scale", "1")
        for application_id in (PACKAGE, f"{PACKAGE}.test"):
            if not adb("shell", "pm", "path", application_id).startswith("package:"):
                raise RuntimeError(f"Gradle did not install {application_id}")
        adb("shell", "mkdir", "-p", "/sdcard/Download/visual-review")
        scale = min(1, 1920 / max(width, height))
        record_width = max(2, round(width * scale / 2) * 2)
        record_height = max(2, round(height * scale / 2) * 2)
        for chapter in CHAPTERS:
            entry = {"id": chapter, "status": "failed", "steps": []}
            manifest["chapters"].append(entry)
            device_video = f"/sdcard/Download/visual-review/{chapter}.mp4"
            command = (
                f"screenrecord --time-limit 180 --bit-rate 4000000 --size {record_width}x{record_height} "
                f"{device_video} & recorder=$!; echo $recorder; wait $recorder"
            )
            recorder = subprocess.Popen(
                ["adb", "shell", command], stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
            assert recorder.stdout is not None
            pid = recorder.stdout.readline().strip()
            if not pid.isdigit():
                recorder.terminate()
                recorder.wait(timeout=10)
                raise RuntimeError("Could not obtain the owned screen recorder's PID")
            start = time.monotonic()
            device_started = round(float(adb("shell", "cat", "/proc/uptime").split()[0]) * 1000)
            test = None
            recording_expired = False
            try:
                time.sleep(.5)
                try:
                    test = subprocess.run(
                        ["adb", "shell", "am", "instrument", "-w", "-e", "class",
                         f"{PACKAGE}.UITourTest", "-e", "tourChapter", chapter,
                         "-e", "tourRecordingStartMs", str(device_started),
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
            finally:
                recording_expired = recorder.poll() is not None
                if not recording_expired:
                    adb("shell", "kill", "-2", pid)
                stdout, stderr = recorder.communicate(timeout=20)
                (output / "logs" / f"{chapter}-recorder.txt").write_text(stdout + "\n" + stderr)
                entry["recordingExpired"] = recording_expired
            video = output / "video" / f"{chapter}.mp4"
            adb("pull", device_video, str(video))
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
                test is not None and test.returncode == 0 and "OK (1 test)" in test.stdout
                and "FAILURES" not in test.stdout and not recording_expired
                and entry["steps"] and all(step["status"] == "passed" for step in entry["steps"])
                and all(abs(chapter_data[key] - expected) <= tolerance for key, expected, tolerance in (
                    ("widthDp", profile["width"], 3), ("heightDp", profile["height"], 3),
                    ("densityDpi", profile["density"], 0), ("fontScale", profile["font"], .02)))
            )
            entry["status"] = "passed" if success else "failed"
            media = json.loads(run("ffprobe", "-v", "error", "-show_format", "-show_streams", "-of", "json", str(video)))
            entry["videoSeconds"] = float(media["format"]["duration"])
            starts = [step["startMs"] / 1000 for step in entry["steps"] if "startMs" in step]
            gif_start = max(0, min(starts, default=0) - .25)
            entry["gifStartSeconds"] = gif_start
            gif_width = min(480 if width < height else 800, record_width)
            filters = (
                f"fps=8,scale={gif_width}:-2:flags=lanczos,split[a][b];"
                "[a]palettegen=max_colors=96:stats_mode=diff[p];[b][p]paletteuse=dither=bayer:bayer_scale=3"
            )
            run("ffmpeg", "-v", "error", "-threads", "2", "-ss", str(gif_start), "-i", str(video),
                "-filter_complex", filters, "-loop", "0", "-y", str(output / "gifs" / f"{chapter}.gif"))
            interval = max((entry["videoSeconds"] - gif_start) / 12, .5)
            run("ffmpeg", "-v", "error", "-ss", str(gif_start), "-i", str(video), "-vf",
                f"fps=1/{interval},scale=240:-2,tile=4x3", "-frames:v", "1", "-y",
                str(output / "contact-sheets" / f"{chapter}.png"))
        manifest["status"] = "passed" if all(item["status"] == "passed" for item in manifest["chapters"]) else "failed"
    finally:
        cleanup = []
        commands = [("shell", "wm", "size", "reset"), ("shell", "wm", "density", "reset")]
        for namespace, name, value in (("system", "font_scale", original_font),
                                       ("global", "animator_duration_scale", original_motion)):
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
                                             "error": "An earlier recording/setup failure prevented this chapter."})
        manifest["files"] = [
            {"path": str(path.relative_to(output)), "bytes": path.stat().st_size,
             "sha256": hashlib.sha256(path.read_bytes()).hexdigest()}
            for path in sorted(output.rglob("*")) if path.is_file() and path.name not in ("manifest.json", "README.html")
        ]
        (output / "manifest.json").write_text(json.dumps(manifest, indent=2) + "\n")
        sections = []
        def embedded(relative, mime):
            path = output / relative
            return f"data:{mime};base64," + base64.b64encode(path.read_bytes()).decode() if path.is_file() else ""

        chapter_titles = {
            "01-play": "Play: moves, special moves, promotion, and the computer",
            "02-menus-settings": "Menus and settings: actions, difficulty, colors, privacy, and saves",
            "03-training-endings": "Training and endings: suggestions, rewinds, results, and maximum captures",
        }
        for entry in manifest["chapters"]:
            chapter = entry["id"]
            rows = "".join(
                f"<tr><td>{html.escape(step['id'])}</td><td>{html.escape(step['description'])}</td>"
                f"<td>{html.escape(step['status'])}</td></tr>" for step in entry["steps"])
            frames = []
            for step in entry["steps"]:
                if step.get("checkpoints"):
                    frames += [dict(frame, status=step["status"], startMs=frame["timeMs"], endMs=frame["timeMs"])
                               for frame in step["checkpoints"]]
                elif "still" in step:
                    frames.append(step)
            gallery = "".join(
                f"<figure><figcaption><strong>{html.escape(step['id'])}</strong> · {html.escape(step['status'])}<br>"
                f"{html.escape(step['description'])}<br>{step.get('startMs', 0) / 1000:.1f}–"
                f"{step.get('endMs', 0) / 1000:.1f}s</figcaption>"
                f"<img loading='lazy' src='{embedded('stills/' + step['still'], 'image/png')}' "
                f"alt='{html.escape(step['description'])}' onclick='openImage(this)'></figure>"
                for step in frames)
            sections.append(
                f"<section><h2>{html.escape(chapter_titles[chapter])}</h2><p>Status: {entry['status']}</p>"
                f"<figure><figcaption>GIF skips the first {entry.get('gifStartSeconds', 0):.1f}s of setup."
                " Checkpoint times refer to the untrimmed original video.</figcaption>"
                f"<img loading='lazy' src='{embedded('gifs/' + chapter + '.gif', 'image/gif')}' alt='{chapter} recording'></figure>"
                f"<p>{html.escape(entry.get('error', ''))}</p>"
                f"<p><a href='video/{chapter}.mp4'>Original MP4</a> · "
                "MP4 is a separate file in the downloaded artifact.</p>"
                f"<details><summary>Play/pause or seek in the original video</summary>"
                f"<video controls preload='none' src='video/{chapter}.mp4'></video></details>"
                f"<details><summary>Overview contact sheet</summary><img loading='lazy' "
                f"src='{embedded('contact-sheets/' + chapter + '.png', 'image/png')}' alt='{chapter} overview'></details>"
                f"<table><tr><th>Step</th><th>Coverage</th><th>Status</th></tr>{rows}</table>"
                f"<h3>Labeled checkpoint images</h3><div class='gallery'>{gallery}</div></section>")
        limitations = "".join(f"<li>{html.escape(value)}</li>" for value in manifest["limitations"])
        (output / "README.html").write_text(
            "<!doctype html><meta charset='utf-8'><title>Midnight Chess visual review</title>"
            "<style>body{font:16px system-ui;max-width:1000px;margin:auto;padding:20px;background:#141817;color:#edf0e9;overflow-wrap:anywhere}"
            "img,video{max-width:100%;height:auto}a{color:#c5e99a}td,th{border:1px solid #63775e;padding:8px;text-align:left}"
            "table{border-collapse:collapse}.gallery{display:grid;grid-template-columns:repeat(auto-fit,minmax(220px,1fr));gap:16px}"
            "figure{margin:0}figcaption{font-size:13px;margin:8px 0}details{margin:12px 0}summary{cursor:pointer}"
            "section{border-top:1px solid #63775e;padding:20px 0}.gallery img{max-height:420px;object-fit:contain;cursor:zoom-in}"
            "dialog{max-width:95vw;max-height:95vh;background:#141817;color:#edf0e9;border:1px solid #63775e}"
            "dialog img{max-height:85vh}dialog::backdrop{background:#000c}</style>"
            f"<h1>{html.escape(profile['name'])}</h1><p>Recorded assertions: <strong>{manifest['status']}</strong>."
            " Visual approval still requires human review.</p>"
            f"<p>App commit: {html.escape(args.commit)}<br>Harness: {html.escape(args.harness)}</p>"
            "<p>Open this self-contained HTML file in your browser. GIFs and images are embedded; no internet is required."
            " These are native emulator recordings, not mockups."
            " Review every GIF and any failed coverage before approving a release.</p>"
            + "".join(sections) + f"<h2>Limits</h2><ul>{limitations}</ul>"
            "<dialog id='viewer'><button onclick='document.getElementById(\"viewer\").close()'>Close</button>"
            "<p id='image-label'></p><img id='full-image' alt=''></dialog>"
            "<script>function openImage(image){const full=document.getElementById('full-image');"
            "full.src=image.src;full.alt=image.alt;document.getElementById('image-label').textContent=image.alt;"
            "document.getElementById('viewer').showModal();}</script>")
    if manifest["status"] != "passed":
        raise SystemExit("Visual tour failed; inspect manifest.json, logs, MP4s, and stills. Nothing was published.")


if __name__ == "__main__":
    main()
