#!/usr/bin/env python3
"""Check the final release DEX and native exports, not just R8's partial mapping."""
import os
from pathlib import Path
import re
import subprocess
import sys
import zipfile

CLASS = "Lio/github/upasnarayan/midnightchess/NativeStockfish;"
SYMBOL = "Java_io_github_upasnarayan_midnightchess_NativeStockfish_search"
METHOD = re.compile(
    r"name\s*:\s*'search'\s+"
    r"type\s*:\s*'\(Ljava/lang/String;IZIII\)Ljava/lang/String;'\s+"
    r"access\s*:\s*0x[0-9a-fA-F]+\s+\([^)]*\bNATIVE\b"
)


def verify(bundle, sdk):
    output = bundle.parent / "jni-verification"
    output.mkdir(exist_ok=True)
    dexdump = sdk / "build-tools/36.0.0/dexdump"
    nm = sdk / "ndk/28.2.13676358/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-nm"
    found = False
    exports = set()
    with zipfile.ZipFile(bundle) as archive:
        for name in archive.namelist():
            if name.startswith("base/dex/") and name.endswith(".dex"):
                path = output / Path(name).name
                path.write_bytes(archive.read(name))
                dump = subprocess.check_output([dexdump, path], text=True)
                for block in dump.split("Class #")[1:]:
                    if re.search(r"Class descriptor\s*:\s*'" + re.escape(CLASS) + "'", block):
                        if not METHOD.search(block):
                            raise RuntimeError("Release DEX lost the exact native search signature")
                        found = True
            elif name.startswith("base/lib/") and name.endswith("/libmidnight_stockfish.so"):
                abi = name.split("/")[-2]
                path = output / f"{abi}.so"
                path.write_bytes(archive.read(name))
                symbols = subprocess.check_output([nm, "-D", "--defined-only", path], text=True)
                if not any(line.split()[-1:] == [SYMBOL] for line in symbols.splitlines()):
                    raise RuntimeError(f"{abi}: missing exported JNI search symbol")
                exports.add(abi)
    if not found or exports != {"armeabi-v7a", "arm64-v8a", "x86_64"}:
        raise RuntimeError(f"JNI bridge verification incomplete: DEX={found}, ABIs={sorted(exports)}")
    print("Final release DEX preserves native search signature; all three ABIs export the matching JNI symbol.")


if __name__ == "__main__":
    verify(Path(sys.argv[1]), Path(os.environ["ANDROID_HOME"]))
