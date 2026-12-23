#!/bin/sh
# Starts one Magnest image with a throwaway PostgreSQL and checks that it becomes healthy and reports the expected
# version (docker/docs/releasing.md). Used by the Release workflow for each platform; works locally too:
#   scripts/release/smoke-test.sh ghcr.io/projectmagnest/magnest:dev linux/arm64 dev
set -eu
image="$1"
platform="$2"
expected_version="$3"
wait_seconds="${SMOKE_TEST_WAIT_SECONDS:-420}"
name="magnest-smoke-$$"

cleanup() {
    docker rm -f "$name-app" "$name-db" > /dev/null 2>&1 || true
    docker network rm "$name" > /dev/null 2>&1 || true
}
trap cleanup EXIT

docker network create "$name" > /dev/null
docker run -d --name "$name-db" --network "$name" \
    -e POSTGRES_DB=magnest -e POSTGRES_USER=magnest -e POSTGRES_PASSWORD=magnest postgres:18-alpine > /dev/null
until docker exec "$name-db" pg_isready -U magnest -d magnest > /dev/null 2>&1; do sleep 1; done

docker run -d --name "$name-app" --network "$name" --platform "$platform" -p 127.0.0.1::8080 \
    -e MAGNEST_INSTALLATION_TYPE=home -e MAGNEST_DB_URL="jdbc:postgresql://$name-db:5432/magnest" \
    "$image" > /dev/null
port=$(docker port "$name-app" 8080/tcp | head -n 1 | sed 's/.*://')

echo "Waiting up to ${wait_seconds}s for $image ($platform) to become healthy"
elapsed=0
until [ "$(docker inspect -f '{{.State.Health.Status}}' "$name-app")" = "healthy" ]; do
    if [ "$(docker inspect -f '{{.State.Running}}' "$name-app")" != "true" ] || [ "$elapsed" -ge "$wait_seconds" ]; then
        echo "::error::$image ($platform) did not become healthy"
        docker logs --tail 100 "$name-app"
        exit 1
    fi
    sleep 5
    elapsed=$((elapsed + 5))
done

arch=$(docker image inspect -f '{{.Architecture}}' "$(docker inspect -f '{{.Image}}' "$name-app")")
info=$(curl -fsS "http://127.0.0.1:$port/api/v1/server/info")
echo "$platform ($arch): $info"
case "$info" in
    *"\"serverVersion\":\"$expected_version\""*) echo "OK: $image runs on $platform as $expected_version" ;;
    *) echo "::error::$image ($platform) reports another version than $expected_version"; exit 1 ;;
esac
