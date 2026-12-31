import contextlib
import io
import pathlib
import struct
import unittest
import warnings
import zipfile
from unittest import mock

import verify_native_package as checker


MODEL = b"fixture embedded Lite model"
ENGINE = "libmidnight_stockfish.so"


def elf(abi, *, model=MODEL, alignment=16384, address=0, loads=1):
    elf_class, machine = checker.EXPECTED[abi]
    data = bytearray(128)
    data[:6] = b"\x7fELF" + bytes((elf_class, 1))
    struct.pack_into("<H", data, 18, machine)
    if elf_class == 1:
        struct.pack_into("<I", data, 28, 64)
        struct.pack_into("<HH", data, 42, 32, loads)
        struct.pack_into("<IIIIIIII", data, 64, 1, 0, address, 0, 0, 0, 5, alignment)
    else:
        struct.pack_into("<Q", data, 32, 64)
        struct.pack_into("<HH", data, 54, 56, loads)
        struct.pack_into("<IIQQQQQQ", data, 64, 1, 5, 0, address, 0, 0, 0, alignment)
    return bytes(data) + model


class NativePackageTest(unittest.TestCase):
    def setUp(self):
        self.libraries = {f"{abi}/{ENGINE}": elf(abi) for abi in checker.EXPECTED}

    def verify(self, *, bundle=False, aligned=True, compressed=False, extras=(), duplicate=False):
        buffer = io.BytesIO()
        prefix = "base/lib/" if bundle else "lib/"
        entries = [(prefix + name, data) for name, data in self.libraries.items()]
        entries.extend(extras)
        if duplicate:
            entries.append(entries[0])
        with zipfile.ZipFile(buffer, "w") as archive, warnings.catch_warnings():
            warnings.simplefilter("ignore", UserWarning)
            for name, data in entries:
                info = zipfile.ZipInfo(name)
                info.compress_type = zipfile.ZIP_DEFLATED if compressed else zipfile.ZIP_STORED
                if aligned:
                    padding = -(buffer.tell() + 30 + len(name.encode())) % 16384
                    if 0 < padding < 4:
                        padding += 16384
                    if padding:
                        info.extra = struct.pack("<HH", 0xCAFE, padding - 4) + bytes(padding - 4)
                archive.writestr(info, data)
        payload = buffer.getvalue()
        archive = zipfile.ZipFile(io.BytesIO(payload))
        with (mock.patch.object(checker, "MODEL", mock.Mock(read_bytes=lambda: MODEL)),
              mock.patch.object(checker.zipfile, "ZipFile", return_value=archive),
              mock.patch.object(pathlib.Path, "open", return_value=io.BytesIO(payload)),
              contextlib.redirect_stdout(io.StringIO())):
            checker.verify(pathlib.Path("fixture.aab" if bundle else "fixture.apk"))

    def test_valid_apk_and_compressed_bundle_with_dependency(self):
        for abi in checker.EXPECTED:
            self.libraries[f"{abi}/libdependency.so"] = elf(abi, model=b"")
        self.verify()
        self.verify(bundle=True, aligned=False, compressed=True)

    def test_missing_abi(self):
        del self.libraries[f"armeabi-v7a/{ENGINE}"]
        with self.assertRaisesRegex(RuntimeError, "ABI coverage"):
            self.verify()

    def test_wrong_elf_architecture_for_each_abi(self):
        for abi in checker.EXPECTED:
            with self.subTest(abi=abi):
                original = self.libraries[f"{abi}/{ENGINE}"]
                data = bytearray(original)
                data[18:20] = b"\0\0"
                self.libraries[f"{abi}/{ENGINE}"] = bytes(data)
                with self.assertRaisesRegex(RuntimeError, "ELF architecture"):
                    self.verify()
                self.libraries[f"{abi}/{ENGINE}"] = original

    def test_wrong_elf_class_and_truncated_header(self):
        for data in (elf("arm64-v8a"), b"\x7fELF"):
            with self.subTest(data=data[:6]):
                self.libraries[f"armeabi-v7a/{ENGINE}"] = data
                with self.assertRaisesRegex(RuntimeError, "ELF architecture"):
                    self.verify()

    def test_missing_and_duplicate_embedded_model(self):
        for model in (b"", MODEL * 2):
            with self.subTest(copies=len(model) // len(MODEL)):
                self.libraries[f"armeabi-v7a/{ENGINE}"] = elf("armeabi-v7a", model=model)
                with self.assertRaisesRegex(RuntimeError, "exactly one complete Lite model"):
                    self.verify()

    def test_external_model_is_rejected(self):
        with self.assertRaisesRegex(RuntimeError, "model must be embedded"):
            self.verify(extras=(("assets/model.nnue", MODEL),))

    def test_invalid_load_alignment_for_both_elf_classes(self):
        for abi in ("armeabi-v7a", "arm64-v8a"):
            for alignment, address in ((4096, 0), (24576, 0), (16384, 4096)):
                with self.subTest(abi=abi, alignment=alignment, address=address):
                    self.libraries[f"{abi}/{ENGINE}"] = elf(
                        abi, alignment=alignment, address=address)
                    with self.assertRaisesRegex(RuntimeError, "load-segment alignment"):
                        self.verify()
            self.libraries[f"{abi}/{ENGINE}"] = elf(abi)

    def test_missing_load_segments(self):
        self.libraries[f"armeabi-v7a/{ENGINE}"] = elf("armeabi-v7a", loads=0)
        with self.assertRaisesRegex(RuntimeError, "no ELF load segments"):
            self.verify()

    def test_invalid_program_header_table_for_both_elf_classes(self):
        for abi, size_offset in (("armeabi-v7a", 42), ("arm64-v8a", 54)):
            for size, count in ((0, 1), (64, 65535)):
                with self.subTest(abi=abi, size=size, count=count):
                    data = bytearray(elf(abi))
                    struct.pack_into("<HH", data, size_offset, size, count)
                    self.libraries[f"{abi}/{ENGINE}"] = bytes(data)
                    with self.assertRaisesRegex(RuntimeError, "program-header table"):
                        self.verify()
            self.libraries[f"{abi}/{ENGINE}"] = elf(abi)

    def test_apk_requires_uncompressed_aligned_entries(self):
        for options in ({"aligned": False}, {"compressed": True}):
            with self.subTest(options=options):
                with self.assertRaisesRegex(RuntimeError, "16KB ZIP alignment"):
                    self.verify(**options)

    def test_dependency_architecture_and_alignment_are_checked(self):
        for data, error in ((elf("arm64-v8a"), "ELF architecture"),
                            (elf("armeabi-v7a", alignment=4096), "load-segment alignment")):
            with self.subTest(error=error):
                self.libraries["armeabi-v7a/libdependency.so"] = data
                with self.assertRaisesRegex(RuntimeError, error):
                    self.verify()

    def test_duplicate_native_entries(self):
        with self.assertRaisesRegex(RuntimeError, "duplicate native library"):
            self.verify(duplicate=True)

    def test_unexpected_engine_abi(self):
        self.libraries[f"x86/{ENGINE}"] = elf("armeabi-v7a")
        with self.assertRaisesRegex(RuntimeError, "ABI coverage"):
            self.verify()

    def test_unexpected_dependency_abi(self):
        self.libraries["x86/libdependency.so"] = elf("armeabi-v7a")
        with self.assertRaisesRegex(RuntimeError, "unsupported native ABI"):
            self.verify()


if __name__ == "__main__":
    unittest.main()
