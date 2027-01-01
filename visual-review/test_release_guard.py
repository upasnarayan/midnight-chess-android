import unittest
from release_guard import validate

SHA = "a" * 40
HEAD = "b" * 40
REPO = "example/chess"


class ReleaseGuardTest(unittest.TestCase):
    def setUp(self):
        self.responses = {
            f"repos/{REPO}/commits/{SHA}/pulls": [{
                "number": 2, "merged_at": "2026-01-03T00:00:00Z", "merge_commit_sha": SHA,
                "base": {"ref": "main"}, "head": {"sha": HEAD}}],
            f"repos/{REPO}/compare/{HEAD}...{SHA}": {"files": []},
            f"repos/{REPO}/actions/workflows/visual-review.yml/runs?event=pull_request&head_sha={HEAD}&status=success&per_page=30": {
                "workflow_runs": [{"id": 7, "event": "pull_request", "head_sha": HEAD, "conclusion": "success",
                                   "updated_at": "2026-01-01T00:00:00Z", "pull_requests": [{"number": 2}]}]},
            f"repos/{REPO}/actions/runs/7/jobs?per_page=100": {
                "jobs": [{"name": "Visual review complete", "conclusion": "success"}]},
            f"repos/{REPO}/collaborators/owner/permission": {"permission": "admin"},
            f"repos/{REPO}/pulls/2/reviews?per_page=100": [],
            f"repos/{REPO}/issues/2/comments?per_page=100": [{
                "body": f"Screenshots approved: {HEAD}", "user": {"login": "owner", "type": "User"},
                "created_at": "2026-01-02T00:00:00Z"}],
        }

    def check(self):
        return validate(REPO, SHA, get=self.responses.__getitem__, listing=self.responses.__getitem__)

    def test_owner_comment_after_evidence_allows_merged_pr(self):
        self.assertEqual(self.check()["pullRequest"], 2)

    def test_merged_run_with_cleared_association_uses_persisted_workflow_comment(self):
        run = self.responses[next(key for key in self.responses if "/runs?event=" in key)]["workflow_runs"][0]
        run["pull_requests"] = []
        evidence = {
            "user": {"login": "github-actions[bot]", "type": "Bot"},
            "body": f"<!-- midnight-visual-review -->\n[Checks](https://github.com/{REPO}/actions/runs/7)"
                    f"\n`Screenshots approved: {HEAD}`",
        }
        comments = self.responses[f"repos/{REPO}/issues/2/comments?per_page=100"]
        comments.append(evidence)
        self.assertEqual(7, self.check()["visualRun"])
        for key, replacement in (("user", {"login": "owner", "type": "User"}),
                                 ("body", evidence["body"].replace("/runs/7)", "/runs/8)")),
                                 ("body", evidence["body"].replace(HEAD, "c" * 40))):
            original = evidence[key]
            evidence[key] = replacement
            with self.assertRaisesRegex(RuntimeError, "Exact PR head"):
                self.check()
            evidence[key] = original
        run["pull_requests"] = [{"number": 3}]
        with self.assertRaisesRegex(RuntimeError, "Exact PR head"):
            self.check()

    def test_direct_push_is_rejected(self):
        self.responses[f"repos/{REPO}/commits/{SHA}/pulls"] = []
        with self.assertRaisesRegex(RuntimeError, "direct pushes"):
            self.check()

    def test_other_commit_or_manual_recording_is_rejected(self):
        run = self.responses[next(key for key in self.responses if "/runs?event=" in key)]["workflow_runs"][0]
        for field, value in (("head_sha", "c" * 40), ("event", "workflow_dispatch")):
            original = run[field]
            run[field] = value
            with self.assertRaisesRegex(RuntimeError, "Exact PR head"):
                self.check()
            run[field] = original

    def test_untested_app_changes_from_main_are_rejected(self):
        self.responses[f"repos/{REPO}/compare/{HEAD}...{SHA}"] = {
            "files": [{"filename": "app/src/main/java/UnexpectedChange.kt"}]}
        with self.assertRaisesRegex(RuntimeError, "differ from the recorded PR head"):
            self.check()

    def test_stale_or_unauthorized_approval_is_rejected(self):
        comment = self.responses[f"repos/{REPO}/issues/2/comments?per_page=100"][0]
        comment["created_at"] = "2025-12-31T00:00:00Z"
        with self.assertRaisesRegex(RuntimeError, "Screenshot approval"):
            self.check()
        comment["created_at"] = "2026-01-02T00:00:00Z"
        self.responses[f"repos/{REPO}/collaborators/owner/permission"] = {"permission": "read"}
        with self.assertRaisesRegex(RuntimeError, "Screenshot approval"):
            self.check()


if __name__ == "__main__":
    unittest.main()
