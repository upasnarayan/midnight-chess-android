#!/usr/bin/env python3
"""Verify the bundled upstream Lite model and prepare license assets."""
import hashlib
import pathlib
import shutil

ROOT = pathlib.Path(__file__).resolve().parents[1]
NAME = "nn-61e7af4bb97d.nnue"
DEST = ROOT / "engine" / "networks" / NAME
SHA256 = "61e7af4bb97d51eeeb25d322916f86513b5cd3a827ce189c98c6e31946f99e5b"


def valid(path):
    if not path.is_file():
        return False
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest() == SHA256


if not valid(DEST):
    raise SystemExit(f"The bundled {NAME} is missing or corrupt. Restore the pinned file from this repository.")

licenses = ROOT / "licenses"
print(f"Verified {NAME}: {DEST.stat().st_size} bytes")
licenses.mkdir(exist_ok=True)
shutil.copyfile(ROOT / "engine/stockfish/Copying.txt", licenses / "STOCKFISH-GPL-3.0.txt")
shutil.copyfile(ROOT / "rules/chesslib/LICENSE", licenses / "CHESSLIB-APACHE-2.0.txt")

