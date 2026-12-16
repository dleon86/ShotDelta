# ShotDelta

An Android app for logging air-gun target practice and dialing in a scope. Photograph the target, shoot a group, photograph it again: ShotDelta lines the photos up, finds the new holes, and records the group with its gun, ammo, distance, aim point, and scope clicks.

Design: [`docs/superpowers/specs/2026-10-31-shotdelta-design.md`](docs/superpowers/specs/2026-10-31-shotdelta-design.md)

## Build and install

Requires Android Studio (its bundled JDK is used for Gradle) and a phone with USB debugging enabled.

```bash
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :domain:test :vision:test :app:testDebugUnitTest   # tests
./gradlew :app:installDebug                                   # build and install to the connected phone
```

## Photos and privacy

The repo is public, and phone photos carry GPS locations. Install this hook once after cloning; it blocks any commit that contains an image with metadata:

```bash
cp tools/hooks/pre-commit .git/hooks/
```

## Share with testers

Testers get a signed release APK and the manual ([`docs/manual/manual.html`](docs/manual/manual.html)), which covers installing.

```bash
./gradlew :app:assembleRelease
cp app/build/outputs/apk/release/app-release.apk dist/ShotDelta-1.0.0.apk
```

- Signing reads the git-ignored `keystore.properties`, which points to a key kept outside the repo. Without that file the release APK comes out unsigned.
- Back up the key and `keystore.properties` together. Updates must be signed with the same key, or testers have to uninstall, which deletes their data.
- Raise `versionCode` and `versionName` in `app/build.gradle.kts` for every APK you send out.
- The owner's phone runs the debug build, signed with a different key. Installing the release APK on it means uninstalling first, which wipes its sessions.

## Layout

- `domain/`: pure Kotlin. Units, scope click math, group stats, target geometry, auto-capture rules.
- `vision/`: OpenCV image pipeline (paper detection, straightening, alignment, hole detection). Tests run on the PC against `shots/001`.
- `app/`: the Android app (Compose UI, CameraX, Room).
- `shots/001/`: real photos of one target session, used as test data.
