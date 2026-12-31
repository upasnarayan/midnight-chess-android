#!/usr/bin/env python3
"""Verify supported ABI coverage, model copies, and native loading alignment."""
import pathlib
import struct
import sys
import zipfile

EXPECTED = {"armeabi-v7a": (1, 40), "arm64-v8a": (2, 183), "x86_64": (2, 62)}
ROOT = pathlib.Path(__file__).resolve().parents[1]
MODEL = ROOT / "engine/networks/nn-61e7af4bb97d.nnue"


def verify(path):
    model = MODEL.read_bytes()
    bundle = path.suffix == ".aab"
    prefix = "base/lib/" if bundle else "lib/"
    with zipfile.ZipFile(path) as archive, path.open("rb") as stream:
        names = archive.namelist()
        engines = {name.split("/")[-2]: name for name in names
                   if name.startswith(prefix) and name.endswith("/libmidnight_stockfish.so")}
        if set(engines) != set(EXPECTED):
            raise RuntimeError(f"{path.name}: ABI coverage is {sorted(engines)}, expected {sorted(EXPECTED)}")
        if any(name.endswith(".nnue") for name in names):
            raise RuntimeError(f"{path.name}: model must be embedded, not copied into assets")
        for abi, name in engines.items():
            data = archive.read(name)
            elf_class, machine = EXPECTED[abi]
            if data[:6] != b"\x7fELF" + bytes((elf_class, 1)) or struct.unpack_from("<H", data, 18)[0] != machine:
                raise RuntimeError(f"{path.name}: {abi} does not contain the expected ELF architecture")
            if data.count(model) != 1:
                raise RuntimeError(f"{path.name}: {abi} must contain exactly one complete Lite model")
            if elf_class == 1:
                offset = struct.unpack_from("<I", data, 28)[0]
                size, count = struct.unpack_from("<HH", data, 42)
                program_header = "<IIIIIIII"
            else:
                offset = struct.unpack_from("<Q", data, 32)[0]
                size, count = struct.unpack_from("<HH", data, 54)
                program_header = "<IIQQQQQQ"
            loads = []
            for index in range(count):
                header = struct.unpack_from(program_header, data, offset + index * size)
                if header[0] == 1:
                    loads.append(header[-1])
            if not loads or any(alignment < 16384 for alignment in loads):
                raise RuntimeError(f"{path.name}: {abi} has insufficient ELF load-segment alignment")
            if not bundle:
                info = archive.getinfo(name)
                stream.seek(info.header_offset + 26)
                filename_size, extra_size = struct.unpack("<HH", stream.read(4))
                file_offset = info.header_offset + 30 + filename_size + extra_size
                if info.compress_type != zipfile.ZIP_STORED or file_offset % 16384:
                    raise RuntimeError(f"{path.name}: {abi} cannot be loaded directly with 16KB ZIP alignment")
            print(f"{path.name}: {abi}, ELF{32 if elf_class == 1 else 64}, one embedded model, valid alignment")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        raise SystemExit("Usage: verify_native_package.py <APK or AAB> [...]")
    for argument in sys.argv[1:]:
        verify(pathlib.Path(argument))
