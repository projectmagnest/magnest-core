"""Update scenarios with Compose and the test images of images.py (scripts/update-test/README.md).

Each scenario installs or continues a real Compose project from docker/compose.yaml (images from the test registry,
the GitHub release list from a small local server), starts an update through Magnest's API as an admin would, and
checks afterwards that the expected version runs with its data intact: a known image and its media file, the
database changes, .env, and that no volume was removed.

    python3 -I scripts/update-test/scenarios.py            # all scenarios, about 40 minutes
    python3 -I scripts/update-test/scenarios.py success    # some of them
"""

from __future__ import annotations

import hashlib
import http.cookiejar
import json
import struct
import subprocess
import sys
import time
import urllib.error
import urllib.request
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
WORK = ROOT / "build" / "update-test"
REPOSITORY = "localhost:5000/projectmagnest"
A, B, C, D, E = "0.1.0-alpha.2", "0.1.0-alpha.3", "0.1.0-alpha.4", "0.1.0-alpha.5", "0.1.0-alpha.6"
ADMIN = {"username": "robin", "displayName": "Robin", "password": "a long secret for tests"}


def log(message: str) -> None:
    print(f"{time.strftime('%H:%M:%S')} {message}", flush=True)


def png(seed: int) -> bytes:
    """A small PNG whose pixels depend on [seed], so that every image is another file."""
    width, height = 64, 48
    raw = b"".join(
        b"\x00" + b"".join(bytes(((x + seed) % 256, (y * 5) % 256, (seed * 7) % 256)) for x in range(width))
        for y in range(height)
    )

    def chunk(kind: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))

    header = struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", header) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")


class Install:
    """One Compose project in build/update-test/<name>, as an admin would have it."""

    def __init__(self, name: str, port: int, tiny_backups: bool = False):
        self.name = f"magnest-update-test-{name}"
        self.dir = WORK / name
        self.port = port
        self.tiny_backups = tiny_backups

    def compose(self, *args: str, check: bool = True, capture: bool = False) -> str:
        result = subprocess.run(
            ["docker", "compose", "--project-directory", str(self.dir), *args],
            cwd=self.dir, check=check, capture_output=capture, text=True,
        )
        return result.stdout if capture else ""

    def create(self) -> None:
        if self.dir.exists():
            self.destroy()
        (self.dir / "github").mkdir(parents=True)
        compose = (ROOT / "docker" / "compose.yaml").read_text()
        compose = compose.replace("name: magnest\n", f"name: {self.name}\n", 1)
        compose = compose.replace("ghcr.io/projectmagnest/", f"{REPOSITORY}/")
        # The release list from the local server below instead of GitHub (only for these tests).
        compose = compose.replace(
            "      MAGNEST_UPDATER_URL: http://updater:8081\n",
            "      MAGNEST_UPDATER_URL: http://updater:8081\n"
            "      MAGNEST_UPDATES_RELEASES_URL: http://fake-github:8000/releases.json\n",
            1,
        )
        compose = compose.replace(
            "\nnetworks:\n",
            "\n  fake-github:\n    image: python:3.13-alpine\n"
            "    command: [python, -m, http.server, '8000', --directory, /srv]\n"
            "    volumes: [./github:/srv:ro]\n    networks: [frontend]\n\nnetworks:\n",
            1,
        )
        if self.tiny_backups:
            compose = compose.replace(
                "  magnest-backups: {}\n",
                "  magnest-backups:\n    driver_opts: {type: tmpfs, device: tmpfs, o: 'size=2m,mode=1777'}\n",
            )
        (self.dir / "compose.yaml").write_text(compose)
        (self.dir / ".env").write_text(
            f"# Update test\nMAGNEST_VERSION={A}   # installed by the update test\nMAGNEST_INSTALLATION_TYPE=home\nMAGNEST_PORT={self.port}\n"
        )
        self.releases([])
        self.compose("up", "-d", "--quiet-pull")

    def destroy(self) -> None:
        if (self.dir / "compose.yaml").exists():
            self.compose("down", "--volumes", "--remove-orphans", check=False)
        subprocess.run(["rm", "-rf", str(self.dir)], check=True)

    def releases(self, versions: list[str]) -> None:
        """The public release list as GitHub answers it, newest first."""
        entries = [
            {
                "tag_name": f"v{version}",
                "draft": False,
                "prerelease": True,
                "published_at": f"2027-01-{10 + index:02d}T10:00:00Z",
                "body": f"Magnest {version}, API 1.3.0.\n\n## What admins have to do\n\nNothing beyond the usual update.\n\n"
                f"## What's Changed\n### New\n* Test change of {version} by @robin in https://example.invalid/pull/{index}\n",
            }
            for index, version in enumerate(reversed(versions))
        ]
        (self.dir / "github" / "releases.json").write_text(json.dumps(list(reversed(entries))))

    def env_version(self) -> str:
        for line in (self.dir / ".env").read_text().splitlines():
            if line.startswith("MAGNEST_VERSION="):
                return line.split("=", 1)[1].split(" #", 1)[0].strip()
        return ""

    def sql(self, query: str) -> str:
        return self.compose("exec", "-T", "postgres", "psql", "-U", "magnest", "-d", "magnest", "-tAc", query, capture=True).strip()

    def volumes(self) -> set[str]:
        out = subprocess.run(
            ["docker", "volume", "ls", "--filter", f"label=com.docker.compose.project={self.name}", "--format", "{{.Name}}"],
            capture_output=True, text=True, check=True,
        ).stdout
        return set(out.split())

    def updater_state(self) -> dict:
        out = self.compose("exec", "-T", "updater", "cat", "/var/lib/magnest-updater/state/state.json", check=False, capture=True)
        try:
            return json.loads(out)
        except json.JSONDecodeError:
            return {}

    def image_of(self, service: str) -> str:
        return self.compose("ps", "--format", "{{.Image}}", service, capture=True).strip()


class Api:
    """Magnest's API as the web app uses it: session cookie and CSRF header."""

    def __init__(self, port: int):
        self.base = f"http://127.0.0.1:{port}"
        self.jar = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(urllib.request.HTTPCookieProcessor(self.jar))

    def call(self, method: str, path: str, body: object = None, raw: bytes | None = None, timeout: int = 30):
        headers = {}
        data = None
        if raw is not None:
            data, headers["Content-Type"] = raw, "application/octet-stream"
        elif body is not None:
            data, headers["Content-Type"] = json.dumps(body).encode(), "application/json"
        token = next((cookie.value for cookie in self.jar if cookie.name == "XSRF-TOKEN"), None)
        if method != "GET" and token:
            headers["X-XSRF-TOKEN"] = token
        request = urllib.request.Request(self.base + path, data=data, method=method, headers=headers)
        try:
            with self.opener.open(request, timeout=timeout) as response:
                content = response.read()
                return response.status, content
        except urllib.error.HTTPError as error:
            return error.code, error.read()

    def json(self, method: str, path: str, body: object = None, expect: tuple[int, ...] = (200,)):
        status, content = self.call(method, path, body)
        if status not in expect:
            raise AssertionError(f"{method} {path}: {status} {content[:300]!r}")
        return json.loads(content) if content else None

    def wait_up(self, minutes: float = 5, version: str | None = None) -> dict:
        deadline = time.time() + minutes * 60
        while time.time() < deadline:
            try:
                status, content = self.call("GET", "/api/v1/server/info", timeout=5)
                if status == 200:
                    info = json.loads(content)
                    if version is None or info["serverVersion"] == version:
                        return info
            except OSError:
                pass
            time.sleep(2)
        raise AssertionError(f"Magnest did not answer{f' as {version}' if version else ''} within {minutes} minutes")

    def setup(self) -> None:
        self.call("GET", "/api/v1/setup")
        self.json("POST", "/api/v1/setup", ADMIN, expect=(201,))

    def sign_in(self) -> None:
        self.call("GET", "/api/v1/setup")
        self.json("POST", "/api/v1/auth/sign-in", {"login": ADMIN["username"], "password": ADMIN["password"]}, expect=(200, 204))

    def signed_in(self) -> None:
        if self.call("GET", "/api/v1/auth/session")[0] != 200:
            self.sign_in()

    def save_image(self, seed: int) -> tuple[str, str]:
        content = png(seed)
        self.call("GET", "/api/v1/setup")
        status, answer = self.call("POST", f"/api/v1/images?mode=original&fileName=test-{seed}.png", raw=content)
        if status not in (200, 201):
            raise AssertionError(f"saving an image: {status} {answer[:300]!r}")
        return json.loads(answer)["item"]["id"], hashlib.sha256(content).hexdigest()

    def offer(self, install: Install, versions: list[str], expected: str | None) -> dict:
        install.releases(versions)
        self.signed_in()
        updates = self.json("POST", "/api/v1/admin/updates/checks")
        offered = (updates.get("available") or {}).get("version")
        if offered != expected:
            raise AssertionError(f"offered {offered}, expected {expected}: {updates}")
        return updates

    def update(self, version: str, during=None, minutes: float = 25) -> dict:
        """Clicks "Update now", calls [during] with each updater state seen, and answers the finished run."""
        self.signed_in()
        run = self.json("POST", "/api/v1/admin/updates/runs", {"version": version}, expect=(202,))
        log(f"update to {version} started ({run['id']})")
        deadline = time.time() + minutes * 60
        while time.time() < deadline:
            if during:
                during()
            try:
                status, content = self.call("GET", "/api/v1/admin/updates", timeout=5)
                if status == 401:
                    self.sign_in()
                elif status == 200:
                    current = json.loads(content).get("run") or {}
                    if current.get("id") == run["id"] and current.get("state") in ("succeeded", "failed"):
                        log(f"update finished: {current['state']} {current.get('errorCode', '')}")
                        return current
            except OSError:
                pass
            time.sleep(2)
        raise AssertionError(f"the update to {version} did not finish within {minutes} minutes")


class Scenario:
    def __init__(self, name: str):
        self.name = name
        self.failures: list[str] = []

    def check(self, what: str, ok: bool, detail: object = "") -> None:
        log(f"  {'ok  ' if ok else 'FAIL'} {what}{'' if ok else f' ({detail})'}")
        if not ok:
            self.failures.append(f"{what}: {detail}")


def data_intact(scenario: Scenario, api: Api, install: Install, version: str, images: dict[str, str], volumes: set[str]) -> None:
    """The version runs, every saved image and its file are there, .env names the version, no volume is gone."""
    info = api.wait_up(minutes=3)
    scenario.check(f"Magnest runs {version}", info["serverVersion"] == version, info["serverVersion"])
    scenario.check(f".env says {version}", install.env_version() == version, install.env_version())
    api.signed_in()
    for item, sha in images.items():
        status, _ = api.call("GET", f"/api/v1/items/{item}")
        file_status, content = api.call("GET", f"/api/v1/items/{item}/file")
        scenario.check(
            f"image {item[:8]} and its file are unchanged",
            status == 200 and file_status == 200 and hashlib.sha256(content).hexdigest() == sha,
            f"{status} {file_status}",
        )
    scenario.check("no volume was removed", volumes <= install.volumes(), volumes - install.volumes())


def migrations(install: Install) -> list[str]:
    rows = install.sql("SELECT version FROM flyway_schema_history WHERE version LIKE '2099%' ORDER BY version")
    return rows.split() if rows else []


def wait_for_updater_phase(install: Install, phases: set[str], minutes: float = 15) -> None:
    deadline = time.time() + minutes * 60
    while time.time() < deadline:
        if install.updater_state().get("phase") in phases:
            return
        time.sleep(1)
    raise AssertionError(f"the updater never reached {phases}")


def main_flow(selected: set[str]) -> list[Scenario]:
    """success, download, migration, not-healthy and interrupted on one installation, one after the other."""
    results: list[Scenario] = []
    install = Install("main", 18090)
    api = Api(install.port)
    log(f"installing {A} in {install.dir}")
    install.create()
    api.wait_up(version=A)
    api.setup()
    images = dict([api.save_image(1), api.save_image(2)])
    volumes = install.volumes()

    scenario = Scenario("success")
    log(f"scenario {scenario.name}: {A} -> {B}")
    api.offer(install, [B, A], B)
    run = api.update(B)
    scenario.check("the update succeeded", run["state"] == "succeeded", run)
    data_intact(scenario, api, install, B, images, volumes)
    scenario.check("the new version's database change is there", migrations(install) == ["209901010000"], migrations(install))
    deadline = time.time() + 90
    while time.time() < deadline and install.image_of("updater") != f"{REPOSITORY}/magnest-updater:{B}":
        time.sleep(3)
    scenario.check("the updater updated itself", install.image_of("updater") == f"{REPOSITORY}/magnest-updater:{B}", install.image_of("updater"))
    copies = install.compose("exec", "-T", "magnest", "ls", "/var/lib/magnest/backups/before-update", capture=True).split()
    scenario.check("a copy of the old version was made", any(copy.endswith(f"_{A}") for copy in copies), copies)
    results.append(scenario)
    api.wait_up(version=B)
    images.update([api.save_image(3)])

    if "download" in selected:
        scenario = Scenario("download")
        log(f"scenario {scenario.name}: {B} -> {E}, which has no image")
        api.offer(install, [E, B], E)
        run = api.update(E)
        scenario.check("the update failed at the download", run.get("errorCode") == "updates.download-failed", run)
        data_intact(scenario, api, install, B, images, volumes)
        results.append(scenario)

    if "migration" in selected:
        scenario = Scenario("migration")
        log(f"scenario {scenario.name}: {B} -> {C}, whose database change fails")
        api.offer(install, [C, B], C)
        run = api.update(C)
        scenario.check("the update failed: the new version did not start", run.get("errorCode") == "updates.not-started", run)
        scenario.check("the details show the new version's log", any("no_such_function" in line or "ERROR" in line for line in run.get("details", [])), run.get("details"))
        data_intact(scenario, api, install, B, images, volumes)
        scenario.check("the database is as before", migrations(install) == ["209901010000"], migrations(install))
        results.append(scenario)

    if "not-healthy" in selected:
        scenario = Scenario("not-healthy")
        log(f"scenario {scenario.name}: {B} -> {D}, which changes the database and then never becomes healthy")
        api.offer(install, [D, B], D)
        run = api.update(D)
        scenario.check("the update failed: the new version did not start", run.get("errorCode") == "updates.not-started", run)
        data_intact(scenario, api, install, B, images, volumes)
        scenario.check("the copy was put back: D's database change is gone", migrations(install) == ["209901010000"], migrations(install))
        scenario.check("no restore request is left", install.compose("exec", "-T", "magnest", "ls", "/var/lib/magnest/backups", capture=True).find("restore-request") < 0)
        results.append(scenario)

    if "interrupted" in selected:
        scenario = Scenario("interrupted")
        log(f"scenario {scenario.name}: {B} -> {D}; the updater is killed while waiting, then everything while going back")
        api.offer(install, [D, B], D)
        killed = {"waiting": False, "rolling-back": False}

        def interrupt() -> None:
            phase = install.updater_state().get("phase")
            if phase == "waiting" and not killed["waiting"]:
                killed["waiting"] = True
                log("  killing the updater while it waits for the new version")
                install.compose("kill", "updater")
                time.sleep(3)
                install.compose("start", "updater")
            elif phase == "rolling-back" and not killed["rolling-back"]:
                killed["rolling-back"] = True
                log("  killing every container while the updater goes back (as a power cut would)")
                install.compose("kill")
                time.sleep(3)
                install.compose("start")

        run = api.update(D, during=interrupt, minutes=30)
        scenario.check("both interruptions happened", all(killed.values()), killed)
        scenario.check("the update counts as failed", run["state"] == "failed", run)
        data_intact(scenario, api, install, B, images, volumes)
        scenario.check("the copy was put back: D's database change is gone", migrations(install) == ["209901010000"], migrations(install))
        copies = install.compose("exec", "-T", "magnest", "ls", "/var/lib/magnest/backups/before-update", capture=True).split()
        scenario.check("at most 3 copies are kept", len(copies) <= 3, copies)
        results.append(scenario)
    return results


def copy_flow() -> list[Scenario]:
    """The copy before the update cannot be made: the backups volume is far too small."""
    scenario = Scenario("copy")
    install = Install("copy", 18091, tiny_backups=True)
    api = Api(install.port)
    log(f"scenario {scenario.name}: {A} -> {B} with a 2 MB backups volume")
    install.create()
    api.wait_up(version=A)
    api.setup()
    images = dict([api.save_image(4)])
    volumes = install.volumes()
    api.offer(install, [B, A], B)
    run = api.update(B)
    scenario.check("the update did not start: not enough space", run.get("errorCode") == "backup.not-enough-space", run)
    data_intact(scenario, api, install, A, images, volumes)
    status, _ = api.call("PUT", "/api/v1/admin/updates/settings", None)
    changed = api.json("PUT", "/api/v1/admin/updates/settings", {"checkEnabled": True})
    scenario.check("changes are allowed again", changed is not None and status != 503, status)
    install.destroy()
    return [scenario]


def main(argv: list[str]) -> int:
    everything = {"success", "copy", "download", "migration", "not-healthy", "interrupted"}
    selected = set(argv) or everything
    results: list[Scenario] = []
    try:
        if selected - {"copy"}:
            results += main_flow(selected)
        if "copy" in selected:
            results += copy_flow()
    finally:
        log("summary")
        for scenario in results:
            log(f"  {scenario.name}: {'PASS' if not scenario.failures else 'FAIL ' + '; '.join(scenario.failures)}")
    return 0 if results and all(not s.failures for s in results) else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
