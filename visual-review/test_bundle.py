import json
import pathlib
import tempfile
import unittest
from bundle import build
from record import write_gallery


class BundleTest(unittest.TestCase):
    def test_gallery_preserves_original_and_additional_frames_without_embedded_duplicates(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = pathlib.Path(temporary)
            (root / "stills").mkdir()
            for name in ("dialog.png", "board.png"):
                (root / "stills" / name).write_bytes(b"unchanged original PNG bytes")
            write_gallery(root, {
                "profile": {"name": "phone"}, "appCommit": "app", "harnessCommit": "harness",
                "status": "passed", "limitations": [], "chapters": [{
                    "id": "01-play", "status": "passed", "steps": [{
                        "id": "new-game", "description": "Board after setup", "status": "passed",
                        "still": "board.png", "endMs": 1000, "checkpoints": [{
                            "id": "dialog-open", "description": "Setup dialog still open", "still": "dialog.png"
                        }]
                    }]
                }]
            })
            gallery = (root / "README.html").read_text()
            for name in ("dialog.png", "board.png"):
                self.assertEqual(1, gallery.count(f"src='stills/{name}'"))
                self.assertEqual(b"unchanged original PNG bytes", (root / "stills" / name).read_bytes())
            self.assertNotIn("data:image", gallery)
            self.assertNotIn("<video", gallery)
            self.assertIn("Setup dialog still open", gallery)
            self.assertIn("Board after setup", gallery)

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
