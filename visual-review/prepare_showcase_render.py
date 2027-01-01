"""Prepare checksum-pinned editing tools and fonts for a reproducible showcase render."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
from urllib.request import urlopen

DOWNLOADS = {
    "render_showcase_frames.py": (
        "https://github.com/upasnarayan/midnight-chess-android/releases/download/v0.1.0-alpha.17/render_showcase_frames.py",
        "2fc66a69edb2ef3be1416e9eaabf6085658e07f3ee6f55d89b7a9a772fee7e8e"),
    "compose_showcase_video.py": (
        "https://github.com/upasnarayan/midnight-chess-android/releases/download/v0.1.0-alpha.17/compose_showcase_video.py",
        "c681305f0347d5a0eba1872a865c78ca97bc3cd6450576525011e5dc1e58ee96"),
    "repair_showcase_markers.py": (
        "https://github.com/upasnarayan/midnight-chess-android/releases/download/v0.1.0-alpha.17/repair_showcase_markers.py",
        "b6e8a711e4f2d9c452a06e25e5674c0aee618f148c045879c1d4a0df1d2fdb4b"),
    "Roboto-Regular.ttf": (
        "https://raw.githubusercontent.com/googlefonts/roboto-2/main/src/hinted/Roboto-Regular.ttf",
        "56a45233d29f11b4dfb86d248e921939d115778f87325e7ae8cc108383d6664d"),
    "Roboto-Bold.ttf": (
        "https://raw.githubusercontent.com/googlefonts/roboto-2/main/src/hinted/Roboto-Bold.ttf",
        "61f89f8db49261c2f6106e8dccc35df7b2f7ed909020db40a3fc905e95f99334"),
}


def verify_download(content, expected):
    if hashlib.sha256(content).hexdigest() != expected:
        raise ValueError("Showcase dependency checksum mismatch; do not execute or render with it")


def verify_versions(manifest, tag):
    if not manifest or any(item.get("version") != tag.removeprefix("v") for item in manifest):
        raise ValueError("Capture version does not match the selected app release")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--captures", type=Path, required=True)
    parser.add_argument("--branding", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--release-tag", required=True)
    args = parser.parse_args()
    verify_versions(json.loads((args.captures / "manifest.json").read_text()), args.release_tag)
    output = args.output.resolve()
    output.mkdir(parents=True, exist_ok=True)
    shutil.copytree(args.captures, output / "native-showcase-v4-clean-recordings")
    shutil.copyfile(args.branding / "portrait-endcard-1080x1920.png",
                    output / "midnight-chess-logo-portrait-centered.png")
    shutil.copyfile(args.branding / "youtube-thumbnail-1920x1080.png",
                    output / "midnight-chess-youtube-thumbnail.png")
    encoder = shutil.which("ffmpeg")
    if encoder is None:
        raise ValueError("Install ffmpeg before rendering")
    (output / "ffmpeg-render").symlink_to(encoder)
    normalized = output / "native-showcase-cfr-recordings"
    normalized.mkdir()
    for item in args.captures.iterdir():
        if item.suffix in (".json", ".png"):
            shutil.copyfile(item, normalized / item.name)
        elif item.name.endswith("-raw.mp4"):
            subprocess.run([encoder, "-hide_banner", "-loglevel", "error", "-y",
                            "-i", str(item), "-vf", "fps=30:start_time=0", "-an",
                            "-c:v", "libx264", "-crf", "15", "-preset", "veryfast",
                            "-threads", "2", "-pix_fmt", "yuv420p", str(normalized / item.name)], check=True)
    for name, (url, digest) in DOWNLOADS.items():
        with urlopen(url, timeout=60) as response:
            content = response.read()
        verify_download(content, digest)
        (output / name).write_bytes(content)
    subprocess.run([sys.executable, str(output / "repair_showcase_markers.py")], check=True)
    render_environment = dict(os.environ, SHOWCASE_ANNOTATIONS=str(output / "corrected-window-marker-manifest.json"))
    subprocess.run([sys.executable, str(output / "render_showcase_frames.py")], env=render_environment, check=True)
    subprocess.run([sys.executable, str(output / "compose_showcase_video.py")], check=True)
    subprocess.run([encoder, "-hide_banner", "-loglevel", "error", "-i",
                    str(output / "midnight-chess-portrait-v6.mp4"), "-f", "null", "-"], check=True)


if __name__ == "__main__":
    main()
