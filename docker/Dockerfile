# Magnest server image, for linux/amd64 and linux/arm64. Built from the boot jar: ./gradlew :app:dockerImage locally,
# the Release workflow for published versions (docker/docs/index.md, docker/docs/releasing.md). The jar already contains the
# web app and does not depend on the processor, so it is built once and only this file runs per platform.
# The extract stage runs on the build machine's own platform (no emulation), its output is the same everywhere.
FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jre-alpine AS extract
WORKDIR /work
COPY app/build/libs/magnest.jar magnest.jar
RUN java -Djarmode=tools -jar magnest.jar extract --layers --launcher --destination extracted

FROM eclipse-temurin:25-jre-alpine
# Image library libvips with AVIF (libheif + dav1d) for saving images (CORE-IMG; docker/docs/third-party-licences.md).
# HEIC is not supported (patents, PRD content model): libheif's HEVC decoder (libde265) is removed in the same layer,
# so it is never part of the image, and the build fails if it is still there. The list of native packages and their
# licences is written into the image.
# PostgreSQL 18's client tools (pg_dump, pg_restore, psql) for the copy before an update (CORE-UPD-8); keep the major
# version equal to the postgres image in compose.yaml.
RUN apk info | sort > /tmp/base-packages \
    && apk add --no-cache vips vips-heif postgresql18-client \
    && rm -f /usr/lib/libheif/libheif-libde265.so /usr/lib/libde265.so* \
    && ! find / -xdev -name '*de265*' -o -xdev -name '*x265*' | grep . \
    && mkdir -p /usr/share/licenses/magnest \
    && apk info | sort | comm -13 /tmp/base-packages - > /tmp/added-packages \
    && apk list -I 2>/dev/null | grep -F -f /tmp/added-packages \
       | sed -E 's/^([^ ]+) [^ ]+ \{[^}]*\} \(([^)]*)\).*/\1: \2/' \
       > /usr/share/licenses/magnest/native-libraries.txt \
    && rm /tmp/base-packages /tmp/added-packages
RUN addgroup -S magnest && adduser -S -G magnest magnest \
    && mkdir -p /var/lib/magnest/data /var/lib/magnest/media /var/lib/magnest/backups \
    && chown -R magnest:magnest /var/lib/magnest
# Set by the build: the release version (dev locally) and the commit it was built from. After the packages, so
# that their layer is the same for every version.
ARG MAGNEST_VERSION=dev
ARG MAGNEST_REVISION=unknown
LABEL org.opencontainers.image.title="Magnest" \
      org.opencontainers.image.description="Self-hosted system for collecting, organizing and sharing media" \
      org.opencontainers.image.source="https://github.com/projectmagnest/magnest-core" \
      org.opencontainers.image.licenses="AGPL-3.0-only" \
      org.opencontainers.image.version="${MAGNEST_VERSION}" \
      org.opencontainers.image.revision="${MAGNEST_REVISION}"
WORKDIR /opt/magnest
# Layers from least to most often changed, so updates download little.
COPY --from=extract /work/extracted/dependencies/ ./
COPY --from=extract /work/extracted/spring-boot-loader/ ./
COPY --from=extract /work/extracted/snapshot-dependencies/ ./
COPY --from=extract /work/extracted/application/ ./
# Server commands for admins: docker compose exec magnest magnest-admin ... (CORE-AUTH-12, CORE-UPD-8).
COPY --chmod=755 docker/magnest-admin /usr/local/bin/magnest-admin
USER magnest
EXPOSE 8080
VOLUME ["/var/lib/magnest/data", "/var/lib/magnest/media", "/var/lib/magnest/backups"]
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=3 \
    CMD wget -qO- http://localhost:8080/actuator/health/liveness > /dev/null || exit 1
# --enable-native-access: libvips is called through Java FFM (storage).
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "--enable-native-access=ALL-UNNAMED", "org.springframework.boot.loader.launch.JarLauncher"]
