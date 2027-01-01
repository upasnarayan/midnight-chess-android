"""Promote an existing, verified internal-test bundle without reuploading or resigning."""

import base64
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time
from urllib.error import HTTPError
from urllib.parse import quote, urlencode
from urllib.request import Request, urlopen

PACKAGE = "io.github.upasnarayan.midnightchess"
API = "https://androidpublisher.googleapis.com/androidpublisher/v3"


def promotion_body(tracks, version_code, name, status):
    internal = next((track for track in tracks if track["track"] == "internal"), {})
    source = next((release for release in internal.get("releases", [])
                   if str(version_code) in release.get("versionCodes", [])
                   and release["status"] == "completed"), None)
    if source is None:
        raise ValueError(f"Version {version_code} is not a completed internal-test release")
    production = next((track for track in tracks if track["track"] == "production"), {})
    current = production.get("releases", [])
    matching = next((release for release in current
                     if str(version_code) in release.get("versionCodes", [])), None)
    if matching is not None:
        if matching["status"] == status or matching["status"] == "completed":
            return None
        if not (matching["status"] == "draft" and status == "completed"):
            raise ValueError("The existing production release cannot be changed by this promotion")
    for release in current:
        if release is matching:
            continue
        if release["status"] in ("draft", "inProgress", "halted"):
            raise ValueError("Another production draft or rollout exists; resolve it in Play Console first")
        if any(int(code) >= version_code for code in release.get("versionCodes", [])):
            raise ValueError("Production already contains this or a newer version")
    release = {"name": name, "versionCodes": [str(version_code)], "status": status}
    if source.get("releaseNotes"):
        release["releaseNotes"] = source["releaseNotes"]
    # Keep the current live release when preparing a draft; a completed promotion replaces it.
    preserved = [item for item in current if item is not matching] if status == "draft" else []
    return {"track": "production", "releases": preserved + [release]}


def request_json(url, method="GET", data=None, token=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    request = Request(url, data=None if data is None else json.dumps(data).encode(),
                      headers=headers, method=method)
    try:
        with urlopen(request, timeout=60) as response:
            payload = response.read()
            return json.loads(payload) if payload else {}
    except HTTPError as error:
        payload = json.loads(error.read())
        detail = payload.get("error", payload)
        message = detail.get("message", detail) if isinstance(detail, dict) else detail
        raise RuntimeError(f"Google API HTTP {error.code}: {message}") from None


def access_token(account):
    if account.get("type") != "service_account":
        raise ValueError("PLAY_SERVICE_ACCOUNT_JSON must contain a service-account key")
    now = int(time.time())
    header = {"alg": "RS256", "typ": "JWT"}
    claims = {"iss": account["client_email"], "iat": now, "exp": now + 3600,
              "scope": "https://www.googleapis.com/auth/androidpublisher",
              "aud": "https://oauth2.googleapis.com/token"}

    def encoded(value):
        return base64.urlsafe_b64encode(json.dumps(value, separators=(",", ":")).encode()).rstrip(b"=")

    unsigned = encoded(header) + b"." + encoded(claims)
    with tempfile.TemporaryDirectory(prefix="play-production-auth-") as directory:
        key = Path(directory) / "key.pem"
        key.touch(mode=0o600)
        key.write_text(account["private_key"])
        signature = subprocess.check_output(
            ["openssl", "dgst", "-sha256", "-sign", str(key)], input=unsigned)
    assertion = unsigned + b"." + base64.urlsafe_b64encode(signature).rstrip(b"=")
    data = urlencode({"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer",
                      "assertion": assertion.decode()}).encode()
    request = Request("https://oauth2.googleapis.com/token", data=data,
                      headers={"Content-Type": "application/x-www-form-urlencoded"})
    with urlopen(request, timeout=60) as response:
        return json.load(response)["access_token"]


def verified_release(tag, repo):
    if not re.fullmatch(r"v[0-9]+\.[0-9]+\.[0-9]+(?:-[A-Za-z0-9.]+)?", tag):
        raise ValueError("Use an existing versioned app release tag")

    def gh(path):
        return json.loads(subprocess.check_output(["gh", "api", path], text=True))

    release = gh(f"repos/{repo}/releases/tags/{tag}")
    if release["draft"]:
        raise ValueError("A draft GitHub release cannot be promoted")
    commit = gh(f"repos/{repo}/commits/{tag}")["sha"]
    subprocess.run(["git", "merge-base", "--is-ancestor", commit, "origin/main"], check=True)
    gradle = subprocess.check_output(["git", "show", f"{commit}:app/build.gradle.kts"], text=True)
    name = re.search(r'^\s*versionName\s*=\s*"([^"]+)"', gradle, re.MULTILINE)
    code = re.search(r"^\s*}\s*\?:\s*([1-9][0-9]*)\s*$", gradle, re.MULTILINE)
    if not name or not code or "v" + name[1] != tag:
        raise ValueError("Release tag and app version metadata do not match")
    version_code = int(code[1])
    source = gh(f"repos/{repo}/releases/tags/play-internal-{version_code}")
    if source["draft"] or source["target_commitish"] != commit:
        raise ValueError("Matching published internal-test source release is required")
    asset = next((item for item in source["assets"] if item["name"] == "release.json"), None)
    if asset is None:
        raise ValueError("Internal-test release metadata is missing")
    with urlopen(asset["browser_download_url"], timeout=60) as response:
        contents = response.read()
    if asset.get("digest") and asset["digest"] != "sha256:" + hashlib.sha256(contents).hexdigest():
        raise ValueError("Internal-test release metadata digest does not match")
    metadata = json.loads(contents)
    if metadata.get("commit") != commit or metadata.get("versionCode") != version_code or metadata.get("track") != "internal":
        raise ValueError("Internal-test source metadata does not match the requested release")
    return commit, version_code, name[1]


def main():
    if os.environ["GITHUB_REF"] != "refs/heads/main":
        raise ValueError("Production promotion is allowed only from main")
    secret = os.environ.get("PLAY_SERVICE_ACCOUNT_JSON")
    if not secret:
        raise ValueError("Configure PLAY_SERVICE_ACCOUNT_JSON in the protected play-production environment")
    dry_run = os.environ["DRY_RUN"]
    if dry_run not in ("true", "false"):
        raise ValueError("dry_run must be true or false")
    status = os.environ["RELEASE_STATUS"]
    if status not in ("draft", "completed"):
        raise ValueError("release_status must be draft or completed")
    commit, code, name = verified_release(os.environ["RELEASE_TAG"], os.environ["GITHUB_REPOSITORY"])
    token = access_token(json.loads(secret))
    base = API + "/applications/" + PACKAGE + "/edits"
    edit = request_json(base, "POST", {}, token)["id"]
    url = base + "/" + quote(edit, safe="")
    committed = False
    try:
        tracks = request_json(url + "/tracks", token=token).get("tracks", [])
        body = promotion_body(tracks, code, name, status)
        if body is None:
            print(f"Version {code} is already in production at the requested or completed status. No change.")
            return
        request_json(url + "/tracks/production", "PUT", body, token)
        request_json(url + ":validate", "POST", {}, token)
        if dry_run == "true":
            print(f"Dry run validated version {code} from {commit} as {status}; no edit committed.")
            return
        request_json(url + ":commit", "POST", {}, token)
        committed = True
        print(f"Committed production {status} for version {code}, source {commit}.")
        print("Google may automatically send eligible changes for review; review deferral is not requested.")
        if status == "draft":
            print("No public rollout requested. Complete listing requirements and review the draft in Play Console.")
        else:
            print("Google review, managed publishing and account eligibility still determine public availability.")
    finally:
        if not committed:
            request_json(url, "DELETE", token=token)


if __name__ == "__main__":
    main()
