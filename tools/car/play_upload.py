#!/usr/bin/env python3
"""Upload the car AAB to Google Play's Android Automotive OS internal track.

Standard library only, plus the `openssl` command to sign the service account's token, so the
build gains no dependency (AGENTS.md: no new dependencies without the owner). Ask the owner before
publishing; he allowed the agents to upload car builds to the internal track on 2026-12-18.

    PLAY_SERVICE_ACCOUNT=/path/to/play-service-account.json tools/car/play_upload.py [AAB] [--notes TEXT]

AAB defaults to the freeBundleCarRelease bundle. The service account key is never printed and must
never be committed. The track is `automotive:internal`; Play refuses an automotive-only bundle on
the phone tracks (2026-12-18). Each upload uses up its version code, even a refused one: raise
`carBuild` in lemuroid-app/build.gradle.kts first.
"""

import argparse
import base64
import json
import os
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request

PACKAGE = "wasidremin.lemuroid.car"
TRACK = "automotive:internal"
API = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/" + PACKAGE
UPLOAD_API = "https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/" + PACKAGE
SCOPE = "https://www.googleapis.com/auth/androidpublisher"
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
DEFAULT_AAB = os.path.join(
    ROOT, "lemuroid-app/build/outputs/bundle/freeBundleCarRelease/lemuroid-app-free-bundle-car-release.aab"
)


def b64url(data: bytes) -> str:
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def access_token(account: dict) -> str:
    now = int(time.time())
    header = b64url(json.dumps({"alg": "RS256", "typ": "JWT"}).encode())
    claims = b64url(
        json.dumps(
            {"iss": account["client_email"], "scope": SCOPE, "aud": account["token_uri"], "iat": now, "exp": now + 3600}
        ).encode()
    )
    signing_input = (header + "." + claims).encode()
    with tempfile.NamedTemporaryFile("w", suffix=".pem", delete=True) as key:
        os.chmod(key.name, 0o600)
        key.write(account["private_key"])
        key.flush()
        signature = subprocess.run(
            ["openssl", "dgst", "-sha256", "-sign", key.name], input=signing_input, capture_output=True, check=True
        ).stdout
    assertion = header + "." + claims + "." + b64url(signature)
    body = urllib.parse.urlencode(
        {"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer", "assertion": assertion}
    ).encode()
    return call("POST", account["token_uri"], body, "application/x-www-form-urlencoded")["access_token"]


def call(method: str, url: str, body: bytes = None, content_type: str = "application/json", token: str = None):
    request = urllib.request.Request(url, data=body, method=method)
    request.add_header("Content-Type", content_type)
    if token:
        request.add_header("Authorization", "Bearer " + token)
    try:
        with urllib.request.urlopen(request, timeout=600) as response:
            text = response.read().decode()
            return json.loads(text) if text else {}
    except urllib.error.HTTPError as error:
        raise SystemExit(method + " " + url.split("?")[0] + " -> HTTP " + str(error.code) + ": " + error.read().decode())


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("aab", nargs="?", default=DEFAULT_AAB)
    parser.add_argument("--notes", default="", help="release notes (en-US)")
    args = parser.parse_args()

    account_path = os.environ.get("PLAY_SERVICE_ACCOUNT", os.path.join(ROOT, "secrets/play-service-account.json"))
    with open(account_path) as f:
        account = json.load(f)
    with open(args.aab, "rb") as f:
        bundle = f.read()

    token = access_token(account)
    edit = call("POST", API + "/edits", b"{}", token=token)["id"]
    print("edit opened")
    uploaded = call(
        "POST", UPLOAD_API + "/edits/" + edit + "/bundles?uploadType=media", bundle, "application/octet-stream", token
    )
    code = int(uploaded["versionCode"])
    print("bundle uploaded: versionCode", code, "sha256", uploaded.get("sha256", "?"))
    release = {"versionCodes": [str(code)], "status": "completed"}
    if args.notes:
        release["releaseNotes"] = [{"language": "en-US", "text": args.notes}]
    track = json.dumps({"track": TRACK, "releases": [release]}).encode()
    call("PUT", API + "/edits/" + edit + "/tracks/" + urllib.parse.quote(TRACK, safe=""), track, token=token)
    print("track", TRACK, "set to", code)
    call("POST", API + "/edits/" + edit + ":commit", b"", token=token)
    print("committed: versionCode", code, "is live on", TRACK)
    return 0


if __name__ == "__main__":
    sys.exit(main())
