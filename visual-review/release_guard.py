#!/usr/bin/env python3
"""Fail closed unless a merged app PR has exact-commit screenshot evidence and approval."""
import datetime
import json
import os
import re
import subprocess


def api(path):
    return json.loads(subprocess.check_output(["gh", "api", "--hostname", "github.com", path], text=True))


def list_api(path):
    pages = json.loads(subprocess.check_output(
        ["gh", "api", "--hostname", "github.com", "--paginate", "--slurp", path], text=True))
    return [item for page in pages for item in page]


def timestamp(value):
    return datetime.datetime.fromisoformat(value.replace("Z", "+00:00"))


def validate(repo, commit, get=api, listing=list_api):
    if not re.fullmatch(r"[A-Za-z0-9._-]+/[A-Za-z0-9._-]+", repo) or not re.fullmatch(r"[0-9a-f]{40,64}", commit):
        raise ValueError("Invalid repository or commit")
    merged = [pr for pr in get(f"repos/{repo}/commits/{commit}/pulls")
              if pr.get("merged_at") and pr["base"]["ref"] == "main" and pr["merge_commit_sha"] == commit]
    if len(merged) != 1:
        raise RuntimeError("Release requires an identifiable PR merged into main; direct pushes are not released.")
    pr = merged[0]
    head = pr["head"]["sha"]
    comparison = get(f"repos/{repo}/compare/{head}...{commit}")
    changed = comparison.get("files", [])
    if len(changed) >= 300 or any(
        entry["filename"].startswith(("app/src/main/", "engine/", "rules/"))
        or entry["filename"].endswith(".gradle.kts")
        or entry["filename"] == "gradle.properties" for entry in changed
    ):
        raise RuntimeError("Merged app/build sources differ from the recorded PR head. Update and retest the PR before release.")
    runs = get(f"repos/{repo}/actions/workflows/visual-review.yml/runs"
               f"?event=pull_request&head_sha={head}&status=success&per_page=30")["workflow_runs"]
    comments = listing(f"repos/{repo}/issues/{pr['number']}/comments?per_page=100")
    verified = None
    for run in runs:
        if run["event"] != "pull_request" or run["head_sha"] != head or run["conclusion"] != "success":
            continue
        associated = any(item["number"] == pr["number"] for item in run["pull_requests"])
        # GitHub can clear run associations after merging; the workflow's PR comment persists.
        if not associated and not run["pull_requests"]:
            associated = any(
                comment["user"]["login"] == "github-actions[bot]" and comment["user"]["type"] == "Bot"
                and comment["body"].startswith("<!-- midnight-visual-review -->")
                and f"https://github.com/{repo}/actions/runs/{run['id']})" in comment["body"]
                and f"`Screenshots approved: {head}`" in comment["body"] for comment in comments)
        if not associated:
            continue
        jobs = get(f"repos/{repo}/actions/runs/{run['id']}/jobs?per_page=100")["jobs"]
        if any(job["name"] == "Visual review complete" and job["conclusion"] == "success" for job in jobs):
            verified = run
            break
    if verified is None:
        raise RuntimeError("Exact PR head lacks a successful full Visual review complete check.")
    ready = timestamp(verified["updated_at"])

    def authorized(login):
        if not re.fullmatch(r"[A-Za-z0-9-]+", login):
            return False
        return get(f"repos/{repo}/collaborators/{login}/permission")["permission"] in ("admin", "maintain", "write")

    reviews = listing(f"repos/{repo}/pulls/{pr['number']}/reviews?per_page=100")
    latest = {}
    for review in reviews:
        if review["state"] in ("APPROVED", "CHANGES_REQUESTED", "DISMISSED"):
            latest[review["user"]["login"]] = review
    approvals = [review for review in latest.values()
                 if review["state"] == "APPROVED" and review["commit_id"] == head
                 and timestamp(review["submitted_at"]) >= ready and authorized(review["user"]["login"])]
    owner_approval = any(
        comment["body"].strip() == f"Screenshots approved: {head}"
        and comment["user"]["type"] == "User" and timestamp(comment["created_at"]) >= ready
        and authorized(comment["user"]["login"]) for comment in comments)
    if not approvals and not owner_approval:
        raise RuntimeError(f"Screenshot approval is missing. After reviewing evidence, approve the PR or comment: Screenshots approved: {head}")
    return {"pullRequest": pr["number"], "head": head, "visualRun": verified["id"]}


if __name__ == "__main__":
    print(json.dumps(validate(os.environ["GITHUB_REPOSITORY"],
                              os.environ.get("RELEASE_COMMIT") or os.environ["GITHUB_SHA"])))
