# Magnest updater image (CORE-UPD-4 to 6), for linux/amd64 and linux/arm64: the only container with access to Docker.
# Built from :updater:installDist (./gradlew :updater:dockerImage locally, the Release workflow for published versions).
# See updater/docs/index.md and updater/docs/security.md.
FROM eclipse-temurin:25-jre-alpine
# The Docker and Compose command-line programs; they talk to the host's Docker through the mounted socket.
RUN apk add --no-cache docker-cli docker-cli-compose \
    && mkdir -p /usr/share/licenses/magnest-updater \
    && apk list -I 2>/dev/null | grep -E '^docker-cli' \
       | sed -E 's/^([^ ]+) [^ ]+ \{[^}]*\} \(([^)]*)\).*/\1: \2/' \
       > /usr/share/licenses/magnest-updater/native-programs.txt \
    && mkdir -p /var/lib/magnest-updater/state /var/lib/magnest-updater/key
# No /var/lib/magnest/backups here: Docker fills an empty volume from the first image that has the folder, owner
# included, and magnest-backups must belong to Magnest's user (compose.yaml starts Magnest first).
# After the packages, so that their layer is the same for every version.
ARG MAGNEST_VERSION=dev
ARG MAGNEST_REVISION=unknown
LABEL org.opencontainers.image.title="Magnest updater" \
      org.opencontainers.image.description="Updates Magnest when an admin asks for it in the web app" \
      org.opencontainers.image.source="https://github.com/projectmagnest/magnest-core" \
      org.opencontainers.image.licenses="AGPL-3.0-only" \
      org.opencontainers.image.version="${MAGNEST_VERSION}" \
      org.opencontainers.image.revision="${MAGNEST_REVISION}"
WORKDIR /opt/magnest-updater
COPY updater/build/install/magnest-updater/lib/ ./lib/
# Root, because the Docker socket belongs to root; compose.yaml drops every capability but the two it needs to write
# .env and the restore request in folders that belong to other users (updater/docs/security.md).
VOLUME ["/var/lib/magnest-updater/state", "/var/lib/magnest-updater/key"]
EXPOSE 8081
# Alive when it answers; without the key every answer is 401.
HEALTHCHECK --interval=30s --timeout=3s --start-period=20s --retries=3 \
    CMD wget -q -O /dev/null http://127.0.0.1:8081/v1/status 2>&1 | grep -q 401
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-XX:+UseSerialGC", "-cp", "/opt/magnest-updater/lib/*", "io.projectmagnest.updater.MainKt"]
