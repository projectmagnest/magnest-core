#!/usr/bin/env python3
"""Acts as the Magnest Android app against a real server, then checks that the browser extension still works.

CORE-AUTH-13 end to end over HTTP (app/docs/android-app-flow.md):

1. Server info and identity proof, as the app does before it opens the connect page.
2. A signed-in browser checks and confirms the connect request of `magnest-android`; the app exchanges the code
   with its PKCE verifier, without cookies.
3. With the token: save a screenshot from "Instagram" and a photo, list the library, load a preview and the file,
   edit an item, move it to the trash, restore it, then sign the app out (the token answers 401 afterwards).
4. The browser extension: asking for the Android app's permissions is refused; its normal connection saves an image
   and cannot open the library.

Standard library only. Run with `python3 -I`. Either against a running server:

    python3 -I scripts/android-flow/android_flow.py --url http://localhost:8080 --login robin --password secret

(on a server whose setup is still open, the script creates the first admin with these credentials), or let it start
an image with a throwaway database, as scripts/release/smoke-test.sh does:

    python3 -I scripts/android-flow/android_flow.py --image ghcr.io/projectmagnest/magnest:dev

Exits with 1 on the first step that does not behave as expected.
"""

import argparse
import base64
import hashlib
import http.cookiejar
import json
import os
import random
import secrets
import struct
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
import zlib

ANDROID = {
    "clientId": "magnest-android",
    "redirectUri": "io.projectmagnest.android:/connected",
    "scope": "images:write library:read library:write",
    "platform": "android",
}
EXTENSION = {
    "clientId": "magnest-browser-extension",
    "redirectUri": "https://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/connected",
    "scope": "collections:read images:write",
    "platform": "chrome",
}


class StepFailed(Exception):
    pass


class Reply:
    def __init__(self, status, headers, body):
        self.status = status
        self.headers = headers
        self.body = body

    def json(self):
        return json.loads(self.body) if self.body else None


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


class Client:
    """A browser (keeps cookies, sends the CSRF header) or an app (no cookies, a bearer token)."""

    def __init__(self, base, browser):
        self.base = base.rstrip("/")
        self.jar = http.cookiejar.CookieJar() if browser else None
        handlers = [NoRedirect()]
        if self.jar is not None:
            handlers.append(urllib.request.HTTPCookieProcessor(self.jar))
        self.opener = urllib.request.build_opener(*handlers)
        self.token = None

    def xsrf(self):
        for cookie in self.jar or []:
            if cookie.name == "XSRF-TOKEN":
                return cookie.value
        return None

    def send(self, method, path, body=None, raw=None, headers=None):
        if self.jar is not None and method != "GET" and self.xsrf() is None:
            self.send("GET", "/api/v1/setup")
        all_headers = dict(headers or {})
        data = None
        if body is not None:
            data = json.dumps(body).encode()
            all_headers["Content-Type"] = "application/json"
        if raw is not None:
            data = raw
            all_headers["Content-Type"] = "application/octet-stream"
        if self.jar is not None and self.xsrf():
            all_headers["X-XSRF-TOKEN"] = self.xsrf()
        if self.token:
            all_headers["Authorization"] = "Bearer " + self.token
        request = urllib.request.Request(self.base + path, data=data, method=method, headers=all_headers)
        try:
            with self.opener.open(request, timeout=60) as response:
                reply = Reply(response.status, response.headers, response.read())
        except urllib.error.HTTPError as error:
            reply = Reply(error.code, error.headers, error.read())
        if self.jar is None and reply.headers.get_all("Set-Cookie"):
            raise StepFailed(f"{method} {path}: an app got a cookie")
        return reply


def expect(reply, status, what):
    if reply.status != status:
        raise StepFailed(f"{what}: expected {status}, got {reply.status} {reply.body[:300]!r}")
    print(f"  ok  {what} ({status})")
    return reply


def png(width, height, noisy, seed):
    """A small PNG: plain or noise (a noisy one is a "photo" that compressing makes smaller)."""
    rng = random.Random(seed)
    rows = b"".join(
        b"\x00" + (bytes(rng.randrange(256) for _ in range(width * 3)) if noisy else bytes([seed % 256, 80, 160]) * width)
        for _ in range(height)
    )

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)

    header = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")


def b64url(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def sign_in(base, login, password):
    browser = Client(base, browser=True)
    info = expect(browser.send("GET", "/api/v1/server/info"), 200, "server info").json()
    if info.get("setupOpen"):
        form = {"username": login, "displayName": login.title(), "password": password, "email": f"{login}@example.com"}
        expect(browser.send("POST", "/api/v1/setup", form), 201, "setup creates the first admin")
    else:
        expect(browser.send("POST", "/api/v1/auth/sign-in", {"login": login, "password": password}), 200, "sign in")
    return browser, info


def connect(base, browser, client):
    """The connect page (check, confirm) in the browser, then the app's code exchange. Answers the token reply."""
    verifier = b64url(secrets.token_bytes(32))
    request = dict(client)
    request.update(
        codeChallenge=b64url(hashlib.sha256(verifier.encode()).digest()),
        codeChallengeMethod="S256",
        state=b64url(secrets.token_bytes(12)),
    )
    checked = expect(browser.send("POST", "/api/v1/auth/connect/check", request), 200, f"connect check {client['clientId']}")
    print(f"      page shows {checked.json()['appName']!r} asking for {checked.json()['scopes']}")
    approved = expect(browser.send("POST", "/api/v1/auth/connect", request), 200, "the user confirms")
    redirect = approved.json()["redirectUrl"]
    if not redirect.startswith(client["redirectUri"] + "?code="):
        raise StepFailed(f"redirect goes elsewhere: {redirect}")
    query = urllib.parse.parse_qs(urllib.parse.urlsplit(redirect).query)
    if query["state"] != [request["state"]]:
        raise StepFailed("state was not passed back")
    app = Client(base, browser=False)
    grant = {
        "grantType": "authorization_code",
        "code": query["code"][0],
        "redirectUri": client["redirectUri"],
        "clientId": client["clientId"],
        "codeVerifier": verifier,
    }
    reply = expect(app.send("POST", "/api/v1/auth/token", grant), 201, "the app exchanges the code")
    if reply.headers.get("Cache-Control") != "no-store":
        raise StepFailed("the token answer may be cached")
    app.token = reply.json()["accessToken"]
    return app, reply.json()


def save(app, query, image):
    reply = app.send("POST", "/api/v1/images?" + query, raw=image, headers={"Idempotency-Key": str(uuid.uuid4())})
    return expect(reply, 201, f"save image ({query})").json()["item"]["id"]


def android_flow(base, browser, info):
    print("Android app")
    if tuple(int(p) for p in info["apiVersion"].split(".")[:2]) < (1, 4):
        raise StepFailed(f"server API {info['apiVersion']} is older than 1.4.0")
    nonce = b64url(secrets.token_bytes(32))
    proof = expect(Client(base, False).send("POST", "/api/v1/server/identity-proof", {"nonce": nonce}), 200, "identity proof")
    if not proof.json().get("signature"):
        raise StepFailed("no signature in the identity proof")
    app, grant = connect(base, browser, ANDROID)
    if grant["scopes"] != ["images:write", "library:read", "library:write"]:
        raise StepFailed(f"unexpected permissions {grant['scopes']}")
    if grant["serverIdentity"]["publicKey"] != info["identity"]["publicKey"]:
        raise StepFailed("the token answer names another server identity")
    me = expect(app.send("GET", "/api/v1/auth/token"), 200, "who am I").json()
    print(f"      connected as {me['user']['username']} with {me['appName']!r}")

    shot = save(app, "mode=original&screenshot=true&screenshotApp=Instagram", png(90, 160, False, seed=7))
    photo = save(app, "mode=original", png(320, 240, True, seed=int(time.time())))

    library = expect(app.send("GET", "/api/v1/library/items?limit=20"), 200, "list the library").json()
    ids = [entry["id"] for entry in library["items"]]
    if photo not in ids or shot not in ids:
        raise StepFailed("the saved images are not in the library")
    preview = expect(app.send("GET", f"/api/v1/items/{photo}/preview/small"), 200, "load a preview")
    if preview.headers.get("Content-Type") != "image/webp" or "private" not in preview.headers.get("Cache-Control", ""):
        raise StepFailed("the preview is not a privately cached WebP")
    expect(app.send("GET", f"/api/v1/items/{photo}/file"), 200, "load the file")
    item = expect(app.send("GET", f"/api/v1/items/{shot}?in=library"), 200, "open the item view").json()
    print(f"      screenshotApp={item.get('screenshotApp')!r}, position {item.get('position')} of {item.get('count')}")
    if item.get("screenshotApp") != "Instagram":
        raise StepFailed("the screenshot's app was not kept")

    edited = expect(
        app.send("PUT", f"/api/v1/items/{photo}/details", {"title": "From the phone", "description": "Edited"}),
        200,
        "edit title and description",
    ).json()
    if edited["image"].get("title") != "From the phone":
        raise StepFailed("the title was not saved")
    expect(app.send("POST", "/api/v1/items/trash", {"itemIds": [photo]}), 204, "move to the trash")
    expect(app.send("GET", f"/api/v1/items/{photo}"), 404, "the trashed image is gone from the library")
    trash = expect(app.send("GET", "/api/v1/trash/items"), 200, "list the trash").json()
    if photo not in [entry["image"]["id"] for entry in trash["items"]]:
        raise StepFailed("the image is not in the trash")
    expect(app.send("POST", "/api/v1/items/restore", {"itemIds": [photo]}), 204, "restore")
    expect(app.send("GET", f"/api/v1/items/{photo}"), 200, "the image is back")

    for method, path in [("GET", "/api/v1/auth/devices"), ("GET", "/api/v1/admin/users"), ("GET", "/api/v1/users/me/profile")]:
        reply = expect(app.send(method, path), 403, f"closed to the app: {method} {path}")
        if reply.json().get("code") != "auth.scope-missing":
            raise StepFailed(f"{path}: unexpected code {reply.json()}")

    devices = expect(browser.send("GET", "/api/v1/auth/devices"), 200, "Devices in the web app").json()
    if "Magnest for Android" not in [d.get("appName") for d in devices]:
        raise StepFailed("Devices does not list Magnest for Android")
    expect(app.send("DELETE", "/api/v1/auth/token"), 204, "the app signs itself out")
    gone = expect(app.send("GET", "/api/v1/library/items"), 401, "the token no longer works")
    if gone.json().get("code") != "auth.token-invalid":
        raise StepFailed(f"unexpected code {gone.json()}")


def extension_flow(base, browser):
    print("Browser extension")
    wider = dict(EXTENSION, scope="collections:read library:read")
    wider.update(codeChallenge=b64url(hashlib.sha256(b"x" * 43).digest()), codeChallengeMethod="S256", state="s")
    refused = expect(browser.send("POST", "/api/v1/auth/connect/check", wider), 400, "asking for library:read is refused")
    if refused.json().get("code") != "auth.scope-invalid":
        raise StepFailed(f"unexpected code {refused.json()}")
    extension, grant = connect(base, browser, EXTENSION)
    if grant["scopes"] != ["collections:read", "images:write"]:
        raise StepFailed(f"unexpected permissions {grant['scopes']}")
    expect(extension.send("GET", "/api/v1/collection-names"), 200, "collection names")
    expect(extension.send("GET", "/api/v1/images/save-options"), 200, "save options")
    save(extension, "mode=original&sourceUrl=https://example.org/page", png(64, 64, False, seed=99))
    expect(extension.send("GET", "/api/v1/library/items"), 403, "the library stays closed to the extension")
    expect(extension.send("DELETE", "/api/v1/auth/token"), 204, "the extension signs itself out")


def start_image(image):
    """Starts PostgreSQL and the image on a private network, like scripts/release/smoke-test.sh."""
    name = f"magnest-android-flow-{os.getpid()}"

    def docker(*args, check=True):
        return subprocess.run(["docker", *args], check=check, capture_output=True, text=True).stdout.strip()

    def cleanup():
        docker("rm", "-f", f"{name}-app", f"{name}-db", check=False)
        docker("network", "rm", name, check=False)

    docker("network", "create", name)
    try:
        docker("run", "-d", "--name", f"{name}-db", "--network", name, "-e", "POSTGRES_DB=magnest",
               "-e", "POSTGRES_USER=magnest", "-e", "POSTGRES_PASSWORD=magnest", "postgres:18-alpine")
        while subprocess.run(["docker", "exec", f"{name}-db", "pg_isready", "-U", "magnest", "-d", "magnest"],
                             capture_output=True).returncode != 0:
            time.sleep(1)
        docker("run", "-d", "--name", f"{name}-app", "--network", name, "-p", "127.0.0.1::8080",
               "-e", "MAGNEST_INSTALLATION_TYPE=home",
               "-e", f"MAGNEST_DB_URL=jdbc:postgresql://{name}-db:5432/magnest", image)
        port = docker("port", f"{name}-app", "8080/tcp").splitlines()[0].rsplit(":", 1)[1]
        print(f"Waiting for {image} to become healthy")
        for _ in range(120):
            if docker("inspect", "-f", "{{.State.Health.Status}}", f"{name}-app") == "healthy":
                return f"http://127.0.0.1:{port}", cleanup
            if docker("inspect", "-f", "{{.State.Running}}", f"{name}-app") != "true":
                break
            time.sleep(5)
        print(docker("logs", "--tail", "60", f"{name}-app", check=False))
        raise StepFailed(f"{image} did not become healthy")
    except BaseException:
        cleanup()
        raise


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    target = parser.add_mutually_exclusive_group(required=True)
    target.add_argument("--url", help="a running server, e.g. http://localhost:8080")
    target.add_argument("--image", help="an image to start with a throwaway database")
    parser.add_argument("--login", default="robin")
    parser.add_argument("--password", default="secret")
    args = parser.parse_args()

    cleanup = None
    try:
        base = args.url
        if args.image:
            base, cleanup = start_image(args.image)
        browser, info = sign_in(base, args.login, args.password)
        print(f"Server {info.get('serverVersion')}, API {info.get('apiVersion')} at {base}")
        android_flow(base, browser, info)
        extension_flow(base, browser)
    except StepFailed as failure:
        print(f"FAILED: {failure}")
        return 1
    finally:
        if cleanup:
            cleanup()
    print("PASSED: the Android app's flow and the extension's flow work")
    return 0


if __name__ == "__main__":
    sys.exit(main())
