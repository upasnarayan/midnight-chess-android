#!/usr/bin/env python3
"""Fetch build-time Stockfish data; the installed application never downloads it."""
import hashlib
import pathlib
import shutil
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parents[1]
NAME = "nn-61e7af4bb97d.nnue"
DEST = ROOT / "engine" / "networks" / NAME


def valid(path):
    if not path.is_file():
        return False
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest().startswith("61e7af4bb97d")


if not valid(DEST):
    DEST.parent.mkdir(parents=True, exist_ok=True)
    temporary = DEST.with_suffix(".tmp")
    errors = []
    for url in [
        f"https://tests.stockfishchess.org/api/nn/{NAME}",
        f"https://github.com/official-stockfish/networks/raw/master/{NAME}",
    ]:
        try:
            with urllib.request.urlopen(url, timeout=180) as source, temporary.open("wb") as target:
                shutil.copyfileobj(source, target)
            if not valid(temporary):
                raise ValueError("Stockfish network SHA-256 prefix does not match the pinned filename")
            temporary.replace(DEST)
            break
        except (OSError, ValueError) as error:
            errors.append(f"{url}: {error}")
            temporary.unlink(missing_ok=True)
    else:
        raise SystemExit("\n".join(errors))

licenses = ROOT / "licenses"
print(f"Verified {NAME}: {DEST.stat().st_size} bytes")
licenses.mkdir(exist_ok=True)
shutil.copyfile(ROOT / "engine/stockfish/Copying.txt", licenses / "STOCKFISH-GPL-3.0.txt")
shutil.copyfile(ROOT / "rules/chesslib/LICENSE", licenses / "CHESSLIB-APACHE-2.0.txt")

