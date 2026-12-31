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
        libraries = [info for info in archive.infolist()
                     if info.filename.startswith(prefix) and info.filename.endswith(".so")]
        if len({info.filename for info in libraries}) != len(libraries):
            raise RuntimeError(f"{path.name}: duplicate native library entries")
        engines = {info.filename.split("/")[-2]: info.filename for info in libraries
                   if info.filename.endswith("/libmidnight_stockfish.so")}
        if set(engines) != set(EXPECTED):
            raise RuntimeError(f"{path.name}: ABI coverage is {sorted(engines)}, expected {sorted(EXPECTED)}")
        if any(name.endswith(".nnue") for name in names):
            raise RuntimeError(f"{path.name}: model must be embedded, not copied into assets")
        for info in libraries:
            name = info.filename
            abi = name.split("/")[-2]
            if abi not in EXPECTED:
                raise RuntimeError(f"{path.name}: unsupported native ABI in {name}")
            label = f"{path.name}: {name}"
            data = archive.read(info)
            elf_class, machine = EXPECTED[abi]
            if (len(data) < (52 if elf_class == 1 else 64)
                    or data[:6] != b"\x7fELF" + bytes((elf_class, 1))
                    or struct.unpack_from("<H", data, 18)[0] != machine):
                raise RuntimeError(f"{label} does not contain the expected ELF architecture")
            engine = name == engines[abi]
            if engine and data.count(model) != 1:
                raise RuntimeError(f"{label} must contain exactly one complete Lite model")
            if elf_class == 1:
                offset = struct.unpack_from("<I", data, 28)[0]
                size, count = struct.unpack_from("<HH", data, 42)
                program_header = "<IIIIIIII"
            else:
                offset = struct.unpack_from("<Q", data, 32)[0]
                size, count = struct.unpack_from("<HH", data, 54)
                program_header = "<IIQQQQQQ"
            if size < struct.calcsize(program_header) or offset + size * count > len(data):
                raise RuntimeError(f"{label} has an invalid ELF program-header table")
            loads = []
            for index in range(count):
                header = struct.unpack_from(program_header, data, offset + index * size)
                if header[0] == 1:
                    file_offset, address = header[1:3] if elf_class == 1 else header[2:4]
                    alignment = header[-1]
                    loads.append(alignment)
                    if (alignment < 16384 or alignment & (alignment - 1)
                            or file_offset % alignment != address % alignment):
                        raise RuntimeError(f"{label} has invalid ELF load-segment alignment")
            if not loads:
                raise RuntimeError(f"{label} has no ELF load segments")
            if not bundle:
                stream.seek(info.header_offset + 26)
                filename_size, extra_size = struct.unpack("<HH", stream.read(4))
                file_offset = info.header_offset + 30 + filename_size + extra_size
                if info.compress_type != zipfile.ZIP_STORED or file_offset % 16384:
                    raise RuntimeError(f"{label} cannot be loaded directly with 16KB ZIP alignment")
            model_note = ", one embedded model" if engine else ""
            print(f"{label}, ELF{32 if elf_class == 1 else 64}{model_note}, valid alignment")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        raise SystemExit("Usage: verify_native_package.py <APK or AAB> [...]")
    for argument in sys.argv[1:]:
        verify(pathlib.Path(argument))
