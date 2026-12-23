#!/usr/bin/env python3
"""Works out the next Magnest version from the existing release tags (docker/docs/releasing.md, PRD architecture/releases.md).

    git tag --list 'v*' | scripts/release/next_version.py --change minor --alpha true

Prints key=value lines for GitHub Actions ($GITHUB_OUTPUT): version, tag, stable (true/false) and previous_tag (the
newest existing release, empty for the first one). Exits with 1 and a message on stderr when the choice is not allowed.

Rules:
- The change (patch, minor, major) is applied to the newest stable release, or to 0.0.0 before the first one.
- An alpha of that version gets the next free number: 0.2.0-alpha.1, then 0.2.0-alpha.2.
- The result must be newer than every existing release (so it never exists yet).
Tags that are not release versions (vMAJOR.MINOR.PATCH or vMAJOR.MINOR.PATCH-alpha.N) are ignored.
"""

import argparse
import re
import sys

TAG = re.compile(r"^v(\d+)\.(\d+)\.(\d+)(?:-alpha\.([1-9]\d*))?$")


class ReleaseError(Exception):
    pass


def parse(tag):
    """(major, minor, patch, alpha or None) for a release tag, None for any other tag."""
    match = TAG.match(tag.strip())
    if not match:
        return None
    major, minor, patch, alpha = match.groups()
    return int(major), int(minor), int(patch), int(alpha) if alpha else None


def order(version):
    """Sort key: an alpha comes before the version it names (0.1.0-alpha.3 < 0.1.0)."""
    major, minor, patch, alpha = version
    return major, minor, patch, 0 if alpha is not None else 1, alpha or 0


def text(version):
    major, minor, patch, alpha = version
    return f"{major}.{minor}.{patch}" + (f"-alpha.{alpha}" if alpha is not None else "")


def next_version(tags, change, alpha):
    releases = sorted({v for v in map(parse, tags) if v}, key=order)
    stable = [v for v in releases if v[3] is None]
    major, minor, patch = stable[-1][:3] if stable else (0, 0, 0)
    if change == "major":
        target = (major + 1, 0, 0)
    elif change == "minor":
        target = (major, minor + 1, 0)
    elif change == "patch":
        target = (major, minor, patch + 1)
    else:
        raise ReleaseError(f"Unknown change '{change}': use patch, minor or major.")

    if alpha:
        numbers = [v[3] for v in releases if v[:3] == target and v[3] is not None]
        result = target + ((max(numbers) if numbers else 0) + 1,)
    else:
        result = target + (None,)

    newest = releases[-1] if releases else None
    if newest and order(result) <= order(newest):
        raise ReleaseError(
            f"A {change}{' alpha' if alpha else ''} release would be {text(result)}, which is not newer than "
            f"{text(newest)}. Choose a larger change."
        )
    return {
        "version": text(result),
        "tag": "v" + text(result),
        "stable": "false" if alpha else "true",
        "previous_tag": "v" + text(newest) if newest else "",
    }


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--change", required=True, choices=["patch", "minor", "major"])
    parser.add_argument("--alpha", required=True, choices=["true", "false"])
    args = parser.parse_args(argv)
    try:
        result = next_version(sys.stdin.read().split(), args.change, args.alpha == "true")
    except ReleaseError as error:
        print(f"::error::{error}", file=sys.stderr)
        return 1
    for key, value in result.items():
        print(f"{key}={value}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
