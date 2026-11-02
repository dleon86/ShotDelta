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

## Layout

- `domain/`: pure Kotlin. Units, scope click math, group stats, target geometry, auto-capture rules.
- `vision/`: OpenCV image pipeline (paper detection, straightening, alignment, hole detection). Tests run on the PC against `shots/001`.
- `app/`: the Android app (Compose UI, CameraX, Room).
- `shots/001/`: real photos of one target session, used as test data.
