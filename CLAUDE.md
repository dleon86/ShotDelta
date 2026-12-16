# ShotDelta

Native Android app (Kotlin) for logging air-gun target practice and calibrating a scope. Photograph the target, shoot a few rounds, photograph again. The app lines the photos up, finds the new holes, and records each batch as a group, together with its gun, ammo, distance, shooter, aim point, and scope click settings.

**Where things stand:** `docs/STATUS.md` (what version 1 does, known rough edges, the version 2 plan). Keep it current when a version ships.

**Design spec (source of truth):** `docs/superpowers/specs/2026-10-31-shotdelta-design.md`. Read it before making product decisions. If a change contradicts it, update the spec in the same change.

## Owner and how they work

- New to shooting. Shoots a Benjamin Trail NP Mark II in the backyard. Phone: Pixel 10 Pro XL.
- Wants to learn native Android by **reading the finished code**, not by writing it. Build features end to end. Don't leave TODOs for the owner to fill in. Keep the code idiomatic and easy to follow. Add short comments where Android, CameraX, or OpenCV behavior isn't obvious.
- Wants working software fast: something to try at the backstop, then iterate.
- Develops on Windows 11 (PowerShell plus Git Bash). Installs to the phone from Android Studio over USB or Wi-Fi debugging.

## Build and test

From Git Bash (the system Java is 11; Gradle needs Android Studio's bundled JDK):

```bash
export JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"
./gradlew :domain:test :vision:test :app:testDebugUnitTest   # all tests (vision tests use shots/001)
./gradlew :app:installDebug                                   # install on the connected Pixel
```

- `vision` tests write debug images (straightened photos, detected holes) to `vision/build/debug/`.
- `app` unit tests run under Robolectric with `@Config(application = Application::class)`, because `ShotDeltaApp` loads Android OpenCV natives that don't exist on the JVM. Desktop OpenCV (openpnp) stands in.
- Hole detection's baselines (`HoleDetectorTest`): 21 of 24 holes on `shots/001`, 26 of 30 on `shots/002`, 15 of 20 on its second day. Shoot-N-C (`ShootNcTest`): 14 of 14 halos on `shots/003` and 5 of 5 hits on `shots/004`, no false ones. Raise them when detection improves; never lower them silently.
- Room migrations: bump the version, add an `AutoMigration` (or a manual one), and cover it in `MigrationTest`. The owner's real sessions live on the phone, so never use a destructive fallback.

## Stack

- Kotlin, Jetpack Compose (Material 3), CameraX, OpenCV for Android, Room.
- Everything stays on the device: no backend, no accounts.
- Imperial and metric units: store one internal unit and convert only for display.

## Domain rules that are easy to get wrong

- **Scope knobs** are numbered 0–9, one click per number, and wrap around for several full turns (windage ≈ 7 turns, elevation ≈ 4–5). Track a running click count per knob. Anchor it to the dial reading the user enters at setup and at each zero. Never store only the visible dial number.
- **Shooter, ammo, distance, aim point, and sight settings belong to each group**, not to the session. They can change mid-session.
- **The first photo of a session is the baseline.** Holes already on a used sheet are background, not a group.
- **Manual hole edits always win** over automatic detection, including when detection is re-run.
- **Keep gun and ammo types general.** Firearms and non-scope sights are planned. Don't bake "pellet" into names or fields that would also apply to bullets.

## Test data

`shots/001/` holds 6 real photos of one BC-27 target (12"×18") from one session: a fresh baseline, then 5 shots between each later photo. Use these for image pipeline tests, run off-device where practical. The paper curls and shifts between photos, and the holes are low-contrast on dark blue. Those are the real conditions the pipeline must handle.

`shots/002/` is the first real session from the app (19 yd, 6 groups of 5): the app's own straightened, aligned images, with the owner's hand-checked holes in `vision/src/test/resources/shots002_reference.json`. It tests the hole detector alone. `aligned_7..10` are the same session two days later in warmer light (`shots002_day2_reference.json`), and `photo_N_small.jpg` and `live_frame_warm_light.png` are the matching camera views for `PaperDetectorTest`. To add another session, pull `files/sessions/<id>` and `databases/` from the phone with `adb exec-out run-as com.dleon86.shotdelta tar cf - ...` and export the non-deleted holes per group.

`shots/003/` is the Shoot-N-C 12" target: `scope_1..7` through a spotting scope at 41 yd (1-5 at 75x, then the same sheet at 25x and 50x), plus clean sheets. These are shrunken copies without metadata. The originals hold GPS locations, so they're git-ignored and must stay that way.

`shots/004/` is the first Shoot-N-C session shot with the app through the scope (41 yd, 2026-12-16), at half size without metadata: `yard_1..4` are the same blank sheet (main lens, ultrawide, then telephoto twice, and `yard_3` is shaken), `yard_5` is after 5 shots, one of them on a cover dot. Reference marks for 003 and 004 are in pixels of the original photo, so they don't depend on how photos are lined up.

## Repo

- Public GitHub repo. New photos from a phone hold GPS locations: strip the metadata before the first commit. `PhotoPrivacyTest` fails if any image git has or would add carries any, and `tools/hooks/pre-commit` (copied to `.git/hooks/`) blocks the commit; never bypass it with `--no-verify`. Never commit secrets, keystores, `local.properties`, or personal data beyond the sample target photos.
- `.superpowers/` (brainstorm scratch files) is git-ignored.
