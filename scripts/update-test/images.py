"""Builds the test images for the update scenarios into a local registry (scripts/update-test/README.md).

All images come from this working tree; only the version and a few files differ:

  A 0.1.0-alpha.2  the starting version
  B 0.1.0-alpha.3  good, with one more database change
  C 0.1.0-alpha.4  a database change that fails (Flyway rolls it back)
  D 0.1.0-alpha.5  a database change that works, then the server never becomes healthy (so the copy is needed)
  E 0.1.0-alpha.6  published in the release list, but no image exists (the download fails)

Each version also has its updater image, built with the test registry as its only image source.
"""

from __future__ import annotations

import os
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
REGISTRY = "localhost:5000"
REPOSITORY = f"{REGISTRY}/projectmagnest"
VERSIONS = {"A": "0.1.0-alpha.2", "B": "0.1.0-alpha.3", "C": "0.1.0-alpha.4", "D": "0.1.0-alpha.5", "E": "0.1.0-alpha.6"}
MIGRATIONS = "/opt/magnest/BOOT-INF/classes/db/migration/updatetest"


def run(*command: str, cwd: Path = ROOT) -> None:
    print("+", " ".join(command), flush=True)
    subprocess.run(command, cwd=cwd, check=True)


def registry() -> None:
    running = subprocess.run(
        ["docker", "ps", "--filter", "name=^magnest-update-test-registry$", "--format", "{{.Names}}"],
        capture_output=True, text=True, check=True,
    ).stdout.strip()
    if not running:
        subprocess.run(["docker", "rm", "-f", "magnest-update-test-registry"], capture_output=True)
        run("docker", "run", "-d", "--name", "magnest-update-test-registry", "-p", "127.0.0.1:5000:5000", "registry:2")


def base_images(version: str) -> tuple[str, str]:
    """The Magnest and updater images of [version], straight from this tree."""
    gradle = ["./gradlew", "-q", f"-Pmagnest.version={version}", f"-Pmagnest.image-repository={REPOSITORY}"]
    run(*gradle, ":app:bootJar", ":updater:installDist")
    magnest = f"{REPOSITORY}/magnest:{version}"
    updater = f"{REPOSITORY}/magnest-updater:{version}"
    run("docker", "build", "-q", "--build-arg", f"MAGNEST_VERSION={version}", "-f", "docker/Dockerfile", "-t", magnest, ".")
    run("docker", "build", "-q", "--build-arg", f"MAGNEST_VERSION={version}", "-f", "docker/updater.Dockerfile", "-t", updater, ".")
    return magnest, updater


def derived(image: str, migrations: dict[str, str], healthy: bool) -> None:
    """Adds [migrations] (and maybe a health check that never passes) to [image], keeping its name and labels."""
    with tempfile.TemporaryDirectory() as context:
        lines = [f"FROM {image}"]
        for name, sql in migrations.items():
            Path(context, name).write_text(sql)
            lines.append(f"COPY {name} {MIGRATIONS}/")
        if not healthy:
            lines.append('HEALTHCHECK --interval=5s --timeout=3s --retries=1 CMD ["false"]')
        Path(context, "Dockerfile").write_text("\n".join(lines) + "\n")
        run("docker", "build", "-q", "-t", image, context)


# Each version keeps the database changes of the versions before it, as real versions do.
B_CHANGE = {"V209901010000__updatetest_b.sql": "CREATE SCHEMA updatetest; CREATE TABLE updatetest.b (id int);\n"}
C_CHANGE = {"V209901020000__updatetest_c.sql": "CREATE TABLE updatetest.c (id int); SELECT no_such_function();\n"}
D_CHANGE = {"V209901030000__updatetest_d.sql": "CREATE TABLE updatetest.d (id int);\n"}


def main() -> int:
    registry()
    for name, version in VERSIONS.items():
        if name == "E":
            continue
        magnest, updater = base_images(version)
        if name == "B":
            derived(magnest, B_CHANGE, healthy=True)
        if name == "C":
            derived(magnest, B_CHANGE | C_CHANGE, healthy=True)
        if name == "D":
            derived(magnest, B_CHANGE | D_CHANGE, healthy=False)
        run("docker", "push", "-q", magnest)
        run("docker", "push", "-q", updater)
    # The tree's own build again, so that other work does not run with a test version.
    run("./gradlew", "-q", ":app:bootJar", ":updater:installDist")
    return 0


if __name__ == "__main__":
    os.chdir(ROOT)
    sys.exit(main())
