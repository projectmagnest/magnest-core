#!/bin/sh
# Starts one updater image in a throwaway Compose project and checks that it runs: it finds its project, makes its
# key, answers only with the key, carries the official labels and has the Docker and Compose programs
# (updater/docs/index.md, docker/docs/releasing.md). Used by the Release workflow for each platform; works locally:
#   scripts/release/smoke-test-updater.sh ghcr.io/projectmagnest/magnest-updater:dev linux/arm64 dev
set -eu
image="$1"
platform="$2"
expected_version="$3"
wait_seconds="${SMOKE_TEST_WAIT_SECONDS:-180}"
project="magnest-updater-smoke-$$"
dir=$(mktemp -d)

cleanup() {
    docker compose --project-name "$project" --project-directory "$dir" down --volumes > /dev/null 2>&1 || true
    rm -rf "$dir"
}
trap cleanup EXIT

# Same narrowing of a multi-platform digest as smoke-test.sh.
case "$image" in
    *@sha256:*)
        platform_digest=$(docker buildx imagetools inspect --raw "$image" | python3 -c '
import json, sys
os_name, arch = sys.argv[1].split("/")[:2]
index = json.load(sys.stdin)
found = [m["digest"] for m in index.get("manifests", [])
         if m.get("platform", {}).get("os") == os_name and m.get("platform", {}).get("architecture") == arch]
if not found:
    sys.exit(f"no {sys.argv[1]} image in the list")
print(found[0])
' "$platform")
        image="${image%@*}@$platform_digest"
        ;;
esac
echo "Testing $image ($platform)"

docker pull --quiet --platform "$platform" "$image" > /dev/null 2>&1 || true
labels=$(docker image inspect -f '{{index .Config.Labels "org.opencontainers.image.source"}} {{index .Config.Labels "org.opencontainers.image.version"}}' "$image")
if [ "$labels" != "https://github.com/projectmagnest/magnest-core $expected_version" ]; then
    echo "::error::$image has the labels '$labels'"
    exit 1
fi

printf 'MAGNEST_VERSION=%s\n' "$expected_version" > "$dir/.env"
# The updater's own service as in docker/compose.yaml, without Magnest.
cat > "$dir/compose.yaml" <<YAML
services:
  updater:
    image: "$image"
    platform: "$platform"
    volumes:
      - /var/run/docker.sock:/var/run/docker.sock
      - .:/install
      - key:/var/lib/magnest-updater/key
      - state:/var/lib/magnest-updater/state
    read_only: true
    tmpfs: [/tmp]
    cap_drop: [ALL]
    cap_add: [CHOWN, DAC_OVERRIDE]
    security_opt: ["no-new-privileges:true"]
volumes:
  key: {}
  state: {}
YAML
docker compose --project-name "$project" --project-directory "$dir" up -d --quiet-pull > /dev/null 2>&1

elapsed=0
until [ "$(docker compose --project-name "$project" --project-directory "$dir" ps --format '{{.Health}}' updater)" = "healthy" ]; do
    if [ "$elapsed" -ge "$wait_seconds" ]; then
        echo "::error::$image ($platform) did not become healthy"
        docker compose --project-name "$project" --project-directory "$dir" logs --tail 100 updater
        exit 1
    fi
    sleep 3
    elapsed=$((elapsed + 3))
done

run() { docker compose --project-name "$project" --project-directory "$dir" exec -T updater "$@"; }
key=$(run cat /var/lib/magnest-updater/key/key)
case "$key" in
    *[!0-9a-f]* | "") echo "::error::No key was made"; exit 1 ;;
esac
[ "${#key}" -eq 64 ] || { echo "::error::The key has ${#key} characters"; exit 1; }
run sh -c 'wget -q -O - http://127.0.0.1:8081/v1/status 2>&1 | grep -q 401' \
    || { echo "::error::The updater answers without the key"; exit 1; }
status=$(run wget -q -O - --header "Authorization: Bearer $key" http://127.0.0.1:8081/v1/status)
case "$status" in
    *'"phase":"idle"'*) ;;
    *) echo "::error::Unexpected status: $status"; exit 1 ;;
esac
run docker compose version > /dev/null
docker compose --project-name "$project" --project-directory "$dir" logs updater | tail -n 1
echo "OK: $image runs on $platform as $expected_version"
