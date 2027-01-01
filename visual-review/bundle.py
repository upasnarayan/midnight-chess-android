#!/usr/bin/env python3
"""Collect screen artifacts behind one local HTML index; never host them."""
import argparse
import html
import json
import pathlib
import re
import shutil


def build(downloads, output, profiles, commit):
    output.mkdir(parents=True, exist_ok=True)
    found = {}
    for path in downloads.rglob("manifest.json"):
        data = json.loads(path.read_text())
        name = data.get("profile", {}).get("name")
        if name in found:
            raise ValueError(f"Duplicate evidence for {name}")
        if name:
            found[name] = (path.parent, data)
    rows = []
    summary = {"appCommit": commit, "profiles": [], "status": "passed"}
    for profile in profiles:
        name = profile["name"]
        if not re.fullmatch(r"[a-z0-9-]+", name):
            raise ValueError("Invalid screen profile")
        item = {"name": name, "status": "not-run"}
        if name in found:
            source, data = found[name]
            shutil.copytree(source, output / name)
            item["status"] = data["status"] if data["appCommit"] == commit else "wrong-commit"
            item["chapters"] = data["chapters"]
            link = f"<a href='{name}/README.html'>Open {html.escape(name)} gallery</a>"
        else:
            link = html.escape(name) + " — evidence unavailable"
        summary["profiles"].append(item)
        if item["status"] != "passed":
            summary["status"] = "failed"
        rows.append(f"<li>{link}<br>{profile['width']} × {profile['height']}dp · "
                    f"{round(profile['font'] * 100)}% text · <strong>{item['status']}</strong></li>")
    (output / "manifest.json").write_text(json.dumps(summary, indent=2) + "\n")
    (output / "index.html").write_text(
        "<!doctype html><meta charset='utf-8'><title>Midnight Chess visual review</title>"
        "<style>body{font:17px system-ui;max-width:1000px;margin:auto;padding:24px;background:#141817;color:#edf0e9;overflow-wrap:anywhere}"
        "a{color:#c5e99a}ul{display:grid;grid-template-columns:repeat(auto-fit,minmax(280px,1fr));gap:20px;padding:0}"
        "li{list-style:none;padding:20px;border:1px solid #63775e;border-radius:8px;line-height:1.6}</style>"
        f"<h1>Visual review screenshots</h1><p>Assertions: <strong>{summary['status']}</strong>."
        " This is not visual approval.</p>"
        f"<p>App commit: {html.escape(commit)}</p>"
        "<p>Choose a screen size. Each gallery links to full-resolution labeled screenshots, stored once "
        "in the same download. Unzip the whole folder and open this file; no internet is required. No GIFs or videos.</p>"
        "<p>These are real emulator screenshots, not an automatic pixel-diff baseline. "
        "Review the coverage and failures before approving the PR.</p><ul>" + "".join(rows) + "</ul>")
    return summary


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--downloads", type=pathlib.Path, required=True)
    parser.add_argument("--output", type=pathlib.Path, required=True)
    parser.add_argument("--profiles", type=json.loads, required=True)
    parser.add_argument("--commit", required=True)
    args = parser.parse_args()
    build(args.downloads, args.output, args.profiles["include"], args.commit)
