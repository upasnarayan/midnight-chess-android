import hashlib
import unittest
from prepare_showcase_render import verify_download, verify_versions


class ShowcasePreparationTest(unittest.TestCase):
    def test_changed_remote_tool_is_rejected(self):
        expected = hashlib.sha256(b"reviewed renderer").hexdigest()
        verify_download(b"reviewed renderer", expected)
        with self.assertRaisesRegex(ValueError, "checksum"):
            verify_download(b"changed renderer", expected)

    def test_wrong_or_missing_capture_version_is_rejected(self):
        for manifest in ([], [{"version": "0.1.0-alpha.17"}], [{}]):
            with self.subTest(manifest=manifest), self.assertRaisesRegex(ValueError, "version"):
                verify_versions(manifest, "v1.0.0")

    def test_mixed_release_captures_are_rejected(self):
        verify_versions([{"version": "1.0.0"}, {"version": "1.0.0"}], "v1.0.0")
        with self.assertRaisesRegex(ValueError, "version"):
            verify_versions([{"version": "1.0.0"}, {"version": "0.1.0-alpha.17"}], "v1.0.0")


if __name__ == "__main__":
    unittest.main()
