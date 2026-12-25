# The Android app's flow, end to end

[Back to app](index.md)

`scripts/android-flow/android_flow.py` acts as the Magnest Android app against a real server, then checks that the
browser extension still works (CORE-AUTH-13, CORE-AUTH-7). It needs only Python 3 (standard library) and, with
`--image`, Docker. It complements `AndroidAppIntegrationTest`, which checks the same journey and more inside the build.

```bash
./gradlew :app:dockerImage
python3 -I scripts/android-flow/android_flow.py --image ghcr.io/projectmagnest/magnest:dev
# or against a running server; on one whose setup is open, the first admin is created with these credentials
python3 -I scripts/android-flow/android_flow.py --url http://localhost:8080 --login robin --password secret
```

With `--image` it starts PostgreSQL and the image on a private Docker network (as `scripts/release/smoke-test.sh`),
and removes both at the end. It prints every step and exits with 1 at the first one that does not behave as expected.

| Part | Steps |
| --- | --- |
| Android app | Server info (API ≥ 1.4.0, identity), identity proof; the signed-in browser checks and confirms `magnest-android` with PKCE; the app exchanges the code without cookies; saves a screenshot from "Instagram" and a photo; lists the library; loads a preview (private, WebP) and the file; opens the item view (`screenshotApp`, position); edits title and description; moves to the trash and restores; Devices, the admin users list and the profile answer `403 auth.scope-missing`; Devices lists "Magnest for Android"; the app signs itself out and its token answers `401 auth.token-invalid` |
| Browser extension | Asking for `library:read` is refused (`auth.scope-invalid`); connecting with its two permissions; collection names, save options and saving an image work; the library answers 403; it signs itself out |

What it does not cover: the hand-off from the browser to the app at `io.projectmagnest.android:/connected` (a Custom
Tab on a phone), and checking the identity proof's signature (stdlib has no Ed25519; the integration tests verify it).
