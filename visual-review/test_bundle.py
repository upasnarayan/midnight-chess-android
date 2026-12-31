import json
import pathlib
import tempfile
import unittest
from bundle import build


class BundleTest(unittest.TestCase):
    def test_gallery_index_preserves_missing_and_wrong_commit_evidence(self):
        profiles = [{"name": "phone", "width": 320, "height": 568, "font": 1},
                    {"name": "tablet", "width": 600, "height": 960, "font": 1}]
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            source = root / "downloads" / "phone"
            source.mkdir(parents=True)
            (source / "manifest.json").write_text(json.dumps({
                "profile": {"name": "phone"}, "appCommit": "old", "status": "passed", "chapters": []}))
            (source / "README.html").write_text("<h1>Phone gallery</h1>")
            result = build(root / "downloads", root / "bundle", profiles, "new")
            self.assertEqual("failed", result["status"])
            self.assertEqual(["wrong-commit", "not-run"], [profile["status"] for profile in result["profiles"]])
            self.assertIn("phone/README.html", (root / "bundle/index.html").read_text())

    def test_complete_matching_evidence_is_passed(self):
        profiles = [{"name": "phone", "width": 320, "height": 568, "font": 1}]
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            source = root / "downloads" / "phone"
            source.mkdir(parents=True)
            (source / "manifest.json").write_text(json.dumps({
                "profile": {"name": "phone"}, "appCommit": "same", "status": "passed", "chapters": []}))
            (source / "README.html").write_text("<h1>Phone gallery</h1>")
            self.assertEqual("passed", build(root / "downloads", root / "bundle", profiles, "same")["status"])
