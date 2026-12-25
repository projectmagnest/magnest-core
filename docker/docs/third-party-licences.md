# Third-party licences in the image

[Back to Docker](index.md)

Magnest itself is licensed under AGPL-3.0-only (`LICENSE`). The Docker image also contains software of others:

| Part | Licences | Where the list is |
| --- | --- | --- |
| Alpine Linux base and the Temurin JRE (`eclipse-temurin:25-jre-alpine`) | Various, among them GPL-2.0 (BusyBox), MIT (musl), GPL-2.0 with Classpath Exception (OpenJDK) | `/usr/share/licenses` and `/opt/java/openjdk/legal` in the image |
| Native image libraries: libvips and what it needs (libheif with dav1d for AVIF, libwebp, libjpeg-turbo, libpng, cgif, libimagequant, librsvg, glib, …) | LGPL-2.1-or-later, LGPL-3.0-or-later, GPL-2.0-or-later, GPL-3.0-or-later, MIT, BSD, MPL-2.0 alternatives | `/usr/share/licenses/magnest/native-libraries.txt`, written while the image is built (package, version, licence) |
| PostgreSQL client tools (`postgresql18-client`: `pg_dump`, `pg_restore`, `psql` for the copy before an update) | PostgreSQL Licence (BSD-like) | `native-libraries.txt` |
| Java libraries in the jar (Spring, jOOQ, vips-ffm, …) | Apache-2.0, MIT, BSD, EPL-2.0 | Their jar manifests in `/opt/magnest` |

The updater image (`magnest-updater`, `docker/updater.Dockerfile`) has the same base, no image libraries, and:

| Part | Licences | Where the list is |
| --- | --- | --- |
| Docker CLI and Compose plugin (`docker-cli`, `docker-cli-compose`) | Apache-2.0 (and the MIT, BSD, MPL-2.0 licences of their Go modules) | `/usr/share/licenses/magnest-updater/native-programs.txt` |
| The updater itself | AGPL-3.0-only, the JDK only | — |

All of them may be distributed together with AGPL-3.0-only software: the LGPL and "or later" GPL licences are
compatible, and libraries offered under several licences are used under the compatible one (for example libcap2
under BSD-3-Clause).

## Sources

The native libraries are unchanged Alpine packages. Their sources and build scripts are in Alpine's `aports`
repository (https://gitlab.alpinelinux.org/alpine/aports) for the Alpine release of the base image; the exact
versions are in `native-libraries.txt`. When images are published, the release notes name the Alpine release.

## Left out on purpose

- **HEVC (HEIC images)**: Alpine's libheif always installs its HEVC decoder libde265. HEVC is covered by patents in
  some countries, so the Dockerfile deletes the decoder in the same layer, and the build fails if any `de265` or
  `x265` file is left. HEIC uploads are refused before any library sees them (PRD content model, CORE-IMG-5).

## When the image changes

Adding an `apk` package or a Java dependency: check its licence for compatibility with AGPL-3.0-only before adding
it, and update this page if it brings a new kind of licence.
