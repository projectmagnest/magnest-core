#!/usr/bin/env python3
"""Checks that every relative link in the repository's Markdown files points to an existing file.

Also checks the copies reached through the docs/ symlinks, because glob follows them: a link must work both
from the real file and from docs/<...>. Run from anywhere: python3 scripts/check-doc-links.py
Exit code 1 when a link is broken. See the docs skill (.claude/skills/docs/SKILL.md).
"""
import glob
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SKIP = ("node_modules", "/build/", "/.gradle/", "test-results", "playwright-report")
LINK = re.compile(r"\]\(([^)#\s]+)(#[^)]*)?\)")

os.chdir(ROOT)
files = [
    f
    for f in glob.glob("**/*.md", recursive=True)
    if not any(s in f"/{f}" for s in SKIP) and not f.startswith(".claude/local-no-commit")
]
broken = []
for f in files:
    with open(f, encoding="utf-8") as handle:
        for match in LINK.finditer(handle.read()):
            target = match.group(1)
            if target.startswith(("http://", "https://", "mailto:")):
                continue
            if not os.path.exists(os.path.normpath(os.path.join(os.path.dirname(f), target))):
                broken.append(f"{f}: {target}")

print(f"{len(files)} Markdown files checked")
if broken:
    print("Broken links:")
    print("\n".join(f"  {b}" for b in broken))
    sys.exit(1)
print("All relative links resolve")
