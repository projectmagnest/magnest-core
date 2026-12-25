#!/bin/sh
# Writes the release notes (CORE-REL-4) to stdout: the version, the API version, the alpha warning, what admins have to
# do and how to install, then the generated list of merged pull requests (grouped by .github/release.yml).
#   scripts/release/release-notes.sh <version> <stable: true|false> <magnest-api.yaml> <admin notes> <generated.md>
set -eu
version="$1"
stable="$2"
api_file="$3"
admin_notes="$4"
generated="$5"

api_version=$(sed -n 's/^  version: *//p' "$api_file" | head -n 1)
[ -n "$api_version" ] || { echo "No info.version in $api_file" >&2; exit 1; }

echo "Magnest $version, API $api_version."
echo
if [ "$stable" != "true" ]; then
    cat << 'TEXT'
> [!WARNING]
> This is an alpha, an early version for trying Magnest out. Images could be lost: use it only with images you can
> afford to lose.

TEXT
fi
echo "## What admins have to do"
echo
if [ -n "$admin_notes" ]; then
    printf '%s\n' "$admin_notes"
else
    echo "Nothing beyond the usual update."
fi
cat << TEXT

**Update by hand:** in the folder with \`compose.yaml\`, first make a copy of the database and settings to go back to
(from 0.1.0-alpha.2 on): \`docker compose exec magnest magnest-admin copy-before-update\`. Then set
\`MAGNEST_VERSION=$version\` in \`.env\` and run \`docker compose pull\` and \`docker compose up -d\`. Magnest updates
its database on the first start. Versions can be skipped. With the updater, Admin › Updates does all this with one click.

**Install:** download \`compose.yaml\` and \`default.env.example\` below into an empty folder, rename
\`default.env.example\` to \`.env\`, set \`MAGNEST_INSTALLATION_TYPE\` (home or public) and run \`docker compose up -d\`.
The images \`ghcr.io/projectmagnest/magnest:$version\` and \`ghcr.io/projectmagnest/magnest-updater:$version\` run on
Intel and AMD (64-bit) and on 64-bit ARM.

TEXT
cat "$generated"
