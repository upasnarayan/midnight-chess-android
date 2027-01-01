import unittest
from unittest.mock import patch

from promote_play_release import promotion_body
import promote_play_release


class PromotionTest(unittest.TestCase):
    def source(self, *production):
        return [{"track": "internal", "releases": [
            {"status": "completed", "versionCodes": ["17", "16"],
             "releaseNotes": [{"language": "en-US", "text": "Tested chess release"}]}]},
            {"track": "production", "releases": list(production)}]

    def test_draft_selects_only_requested_tested_code_and_preserves_live_release(self):
        live = {"status": "completed", "versionCodes": ["15"]}
        body = promotion_body(self.source(live), 17, "0.1.0-alpha.17", "draft")
        self.assertEqual([live, {"name": "0.1.0-alpha.17", "versionCodes": ["17"],
                                "status": "draft", "releaseNotes": [
                                    {"language": "en-US", "text": "Tested chess release"}]}],
                         body["releases"])

    def test_completed_promotes_existing_draft_without_old_version_codes(self):
        draft = {"status": "draft", "versionCodes": ["17"]}
        body = promotion_body(self.source(draft), 17, "0.1.0-alpha.17", "completed")
        self.assertEqual(["17"], body["releases"][0]["versionCodes"])
        self.assertEqual("completed", body["releases"][0]["status"])
        self.assertEqual(1, len(body["releases"]))

    def test_missing_internal_version_is_rejected(self):
        with self.assertRaisesRegex(ValueError, "completed internal"):
            promotion_body(self.source(), 18, "0.1.0-alpha.18", "draft")

    def test_incomplete_internal_release_is_rejected(self):
        tracks = self.source()
        tracks[0]["releases"][0]["status"] = "draft"
        with self.assertRaisesRegex(ValueError, "completed internal"):
            promotion_body(tracks, 17, "0.1.0-alpha.17", "draft")

    def test_existing_draft_or_rollout_is_not_overwritten(self):
        for status in ("draft", "inProgress", "halted"):
            with self.subTest(status=status), self.assertRaisesRegex(ValueError, "Another production"):
                promotion_body(self.source({"status": status, "versionCodes": ["16"]}),
                               17, "0.1.0-alpha.17", "draft")

    def test_newer_production_version_is_not_replaced(self):
        with self.assertRaisesRegex(ValueError, "newer version"):
            promotion_body(self.source({"status": "completed", "versionCodes": ["18"]}),
                           17, "0.1.0-alpha.17", "completed")

    def test_requested_or_completed_release_is_idempotent(self):
        for status in ("draft", "completed"):
            self.assertIsNone(promotion_body(
                self.source({"status": status, "versionCodes": ["17"]}), 17,
                "0.1.0-alpha.17", "draft"))

    def test_dry_run_validates_then_deletes_edit_without_committing(self):
        calls = []

        def request(url, method="GET", data=None, token=None):
            calls.append((url, method, data))
            if url.endswith("/edits"):
                return {"id": "edit-1"}
            if url.endswith("/tracks"):
                return {"tracks": self.source()}
            return {}

        env = {"GITHUB_REF": "refs/heads/main", "DRY_RUN": "true",
               "RELEASE_STATUS": "draft", "RELEASE_TAG": "v0.1.0-alpha.17",
               "GITHUB_REPOSITORY": "owner/repo", "PLAY_SERVICE_ACCOUNT_JSON": "{}"}
        with patch.dict("os.environ", env), \
                patch.object(promote_play_release, "verified_release", return_value=("a" * 40, 17, "0.1.0-alpha.17")), \
                patch.object(promote_play_release, "access_token", return_value="test-token"), \
                patch.object(promote_play_release, "request_json", side_effect=request):
            promote_play_release.main()
        self.assertTrue(any(url.endswith(":validate") for url, _, _ in calls))
        self.assertFalse(any(":commit" in url for url, _, _ in calls))
        self.assertEqual("DELETE", calls[-1][1])

    def test_draft_commit_does_not_submit_changes_for_review(self):
        calls = []

        def request(url, method="GET", data=None, token=None):
            calls.append((url, method, data))
            if url.endswith("/edits"):
                return {"id": "edit-1"}
            if url.endswith("/tracks"):
                return {"tracks": self.source()}
            return {}

        env = {"GITHUB_REF": "refs/heads/main", "DRY_RUN": "false",
               "RELEASE_STATUS": "draft", "RELEASE_TAG": "v0.1.0-alpha.17",
               "GITHUB_REPOSITORY": "owner/repo", "PLAY_SERVICE_ACCOUNT_JSON": "{}"}
        with patch.dict("os.environ", env), \
                patch.object(promote_play_release, "verified_release", return_value=("a" * 40, 17, "0.1.0-alpha.17")), \
                patch.object(promote_play_release, "access_token", return_value="test-token"), \
                patch.object(promote_play_release, "request_json", side_effect=request):
            promote_play_release.main()
        self.assertTrue(any(":commit?changesNotSentForReview=true" in url for url, _, _ in calls))
        self.assertFalse(any(method == "DELETE" for _, method, _ in calls))


if __name__ == "__main__":
    unittest.main()
