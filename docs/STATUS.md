# ShotDelta status

_Last updated 2026-12-16._

## Version 1: done

Phase 1 of the [design spec](superpowers/specs/2026-10-31-shotdelta-design.md) is finished, installed on the owner's Pixel 10 Pro XL, and used at the backstop: six groups of five at 19 yd, with the scope tuned in.

- **Branch:** version 1 is merged into `main` (2026-11-02).
- **Sharing:** version 1.0.0 goes out as a signed release APK with the manual. See "Share with testers" in the README.
- **Tests:** 63, all passing (`domain`, `vision`, `app`). See "Build and test" in `CLAUDE.md`.
- **Database:** version 2. The owner's real sessions are on the phone, so every schema change needs a migration and a `MigrationTest`.

What version 1 does:
- **Setup and sessions:**
  - set up guns, ammo and shooters
  - start a new session or continue one
  - delete a session (with a confirmation)
- **Capture:** camera capture with guides and auto-capture, or import a photo.
- **Image pipeline:** find the paper, straighten the photo, line it up with the previous one, and find the new holes.
- **Review a group:**
  - add, delete and drag holes, with a magnifier
  - pinch zoom, and previous/next through the groups
  - mark flyers
  - edit the shot count (re-runs detection), distance and aim point
  - adjust the paper corners by hand
  - delete a photo or group (later groups are renumbered and re-checked)
- **Scope:**
  - click tracking with dial readings, following each gun's numbering direction
  - "Doesn't match" correction
  - "Mark as zero"
- **Analysis:** group stats (offset, spread in in/mm, MOA and mil), notes, and an analysis overlay with a master switch plus a checklist (group center, group box, hole markers, aim point) that's remembered between sessions.
- **Settings:**
  - imperial and metric units
  - colorblind-friendly colors: an Okabe-Ito palette, a shape per group, dark outlines on marks, and a dashed camera outline while coaching

Hole detection finds 21 of 24 holes on `shots/001`, 26 of 30 on `shots/002` (the owner's first real session), and 15 of 20 on that session's second day, whose saved images still carry the old smear. Replaying that day's originals through today's pipeline found about 17 of 20, with nothing near the top edge. Hand editing covers the rest.

The app icon is the punched delta: an adaptive icon (`res/mipmap-anydpi-v26/ic_launcher.xml`) with a single-color layer for themed home screens.

### Paper detection in changing light (2026-11-02)

The pale margin's blue-minus-red value moves with the light, and in warm daylight it sat right on the old fixed cutoff of 80. The outline then shrank to the silhouette (the trapezoid across the head) or trimmed the sheet's top strip. A trimmed photo makes alignment stretch its edge pixels to fill the gap, which is where the top-edge smear and false holes came from. `PaperDetector` now tries several cutoffs, and a looser one wins only if its outline is sheet-shaped and at least 3% bigger. Older photos gain at most 2.4%, so they keep their old corners. `HoleDetector` also ignores the outer 20 mm of the sheet.

Photos already in a session keep their saved corners and images unless they're re-processed.


## Known rough edges (deferred)

- **Detection:** it still misses about 1 hole per group of 5.
- **Auto-capture stutter (look into later):** better since the paper fix, but on the first attempt of a range test (reported 2026-11-02 or later) the progress wheel reached about 4 or 5 o'clock roughly a dozen times and restarted before the photo finally took. That's about 300-400 ms of the 800 ms hold. Not diagnosed. First suspect: the outline flipping between paper cutoffs, or normal jitter, moving a corner past the steady tolerance (1.5% of the frame diagonal), which restarts the timer. To check: log the chosen cutoff and corner movement per frame during a live capture.
- **Alignment fill:** alignment still fills gaps by stretching edge pixels, so hand-placed corners that trim the sheet can still smear. The 20 mm margin hides most of that.
- **Dial dialogs:** they assume 10 clicks per turn. When the dial is off by exactly half a turn, the app guesses a direction instead of asking.
- **Camera permission:** if it's permanently denied, the app doesn't link to Settings.
- **Corner editor:** it accepts crossed corners, which mirrors the image.
- **Gun edit screen:** changing one knob's dial reading resets both knobs' starting points.
- **Click counts:** a group's counts are read from the gun when its photo is processed, so re-processing after turning the knobs records the new counts.
- **Saving:** notes are saved on every keystroke.
- **Shoot-N-C hits:** two touching new halos count as one. Hits off the black are found only when the light and lens haven't changed since the last photo, and only to fill in for planned shots still missing. The small-hole case on the yellow-green border has no real photo to test it yet.
- **Changing lens after the blank photo:** a Shoot-N-C photo may not line up with one from another lens, and then no hits are found. The app only logs this; it should say so on screen.
- **Focus and light lock:** it's released when the capture screen closes, so it has to be set again for each photo until scope mode keeps the camera open.
- **Previous/Next:** in the first on-device check, two taps of Next once ended on the home screen. It couldn't be reproduced in three later tries.

## Next: planned

Reordered again on 2026-12-06, after the owner's uncle tried the app (see "Phasing" in the spec). He shoots at 100 yd, uses a tripod spotting scope with a phone adapter like his friends, and uses the Birchwood Casey Shoot-N-C 12" target. The owner bought an SVBONY SV28 (25-75x, 100 mm) and a stack of those targets to test with. Scope mode and that target now come first. The earlier reorder (2026-11-02) moved printable targets up, because they replace finding the paper by its color.

**Before the next share** (agreed 2026-12-16, not started; do it when the next version is nearly ready to send, wherever the numbered items below stand):

- **Two apps:** today the debug and release builds share one app ID but have different signing keys, so a phone can't hold both, and switching means uninstalling, which deletes the sessions.
  - *ShotDelta*: the signed release build, from `main`. It keeps the app ID `com.dleon86.shotdelta` and the key, so testers on 1.0.0 can update without losing data.
  - *ShotDelta Dev*: the debug build, from any branch, with its own ID (`.dev` suffix), name and icon color, so it installs beside the real one.
- **Debug screen, Dev only:** detected lens, blur score, line-up result, why a possible hit was rejected, and a button to export a session as test data.
- **Backup and restore, in both apps:** covers "data export" in item 1. Do this before splitting the apps. The owner's sessions are in the debug build under the ID the real app keeps, so back them up, restore them and check them before uninstalling anything.
- **Say when a photo can't be lined up**, instead of just finding no hits.
- **Test:** the owner's other Android phones (lens choices depend on the phone), and another scope session with the fixes from the first one.
- **Release:** update the manual for scope mode and the Shoot-N-C target, merge `scope-mode` to `main`, and raise `versionCode` and `versionName`.

1. **Tester fixes (v1.x):**
   - the auto-capture stutter (see "Known rough edges")
   - a neutral default gun in place of the owner's rifle
   - data export, since uninstalling currently loses everything (now part of "Before the next share")
   - a newest-first toggle for the groups in a session (now the oldest group is at the bottom)
2. **Target definitions, then the Shoot-N-C 12":**
   - each target describes its size, how to find the sheet (color, the black circle, or printed markers), how hits look (dark holes on light paper, or bright yellow-green rings on black), its aim point and its scoring rings
   - this removes what assumes BC-27: the capture screen, blue-based paper detection and the built-in target list (moved here from printable targets)
   - Shoot-N-C: find the sheet by its fluorescent border, confirm with the black circle, and find hits as bright spots appearing on black
   - measure the rings from a flat photo of a blank sheet next to a ruler; don't guess them
   - pellets at 10 m can test it at home before a range trip (check the SV28's minimum focus distance)
3. **Scope mode** (approved design: [scope mode](superpowers/specs/2026-12-15-scope-mode-design.md), which also covers item 2 and moves live watch here from item 4; where they differ, the design wins):
   - separate captures from groups: a group (for example 5 shots) can take any number of captures, and each adds the new hits it finds. Shot by shot means capturing after every round; batched means capturing once at the end. Both use the same data and screens and can be mixed in one session, replacing today's workaround of setting the group size to 1. Today one photo closes one group (`Photo` and `ShotGroup` in `Entities.kt`)
   - each hole gets a shot number and a time
   - done on the `scope-mode` branch, first tried at the scope on 2026-12-16 (41 yd):
     - a lens picker (ultrawide, main, telephoto) that stays on one lens, remembered per target, and a focus and light lock
     - the Shoot-N-C 12" target: pick it for a new session; the sheet is found and straightened, and new halos are marked, with the shutter pressed by hand. On `shots/003` it finds all 12 sheets and 14 of 14 visible new hits with no false ones, but it was tuned on those photos
     - fixes from that first session (`shots/004`): saved photos are never bent, so rings stay round; marks sit on the pellet's gray smear when there's no clean hole; hits on cover dots are found; the shutter waits 3 seconds and a shaken photo offers a retake; the baseline can be retaken, or a later blank photo made the baseline
   - through the eyepiece: ignore the dark area around the round picture, and lock focus and exposure once the target is found
   - a hit counts only if it stays put over several frames (heat shimmer at 100 yd)
   - the frame moving is already handled: the sheet is found in every capture and holes are stored in target millimeters
   - fixes: drag a hole to where it really is, and a quick "that wasn't a shot" undo on the live screen
   - triggers: a tap or a Bluetooth shutter button
   - needs real footage first: video and photos of a Shoot-N-C through the SV28 before and after a few shots, at 25x and 75x, turned into test fixtures
4. **Live watch and sound trigger:**
   - live watch: check the image about twice a second and flag hits that persist
   - a dim "watching" screen instead of turning the screen off (Android stops the camera when the screen is off)
   - sound trigger: hear the shot, then check the image a second later; count it only when a new hit appears, since other shooters are loud too. This also gives exact shot times
5. **Heatmaps:** per group, per session, and across sessions with the same gun, ammo and target. Use a color scale designed for color blindness.
6. **Timed drills:** par times (a beep, then N shots before time runs out), time to first shot, split times, and a score-vs-time chart. Needs shot times (tap or sound) and, for scoring, the target's rings.
7. **Then the earlier v2 items:**
   - **Sight profiles**, shaped by tester answers: clicks per turn and click value per scope (MOA or MRAD), click math that knows the distance (1 MOA is about 1.05" at 100 yd), and sights with no numbered dial or no clicks, such as iron sights. Move this up if 100 yd shooters need it sooner.
   - **Replay gallery**: each session's photos annotated with every variable (shooter, date and time, gun, ammo, distance, aim point, dial readings, shot count and group stats), and a replay that steps through the session group by group. With shot numbers it can step shot by shot.
   - **Printable targets**: generated sheets with ArUco markers for exact corners and scale, in Letter and A4, on light paper, with a printed check to catch printers scaling with "fit to page"
   - **Your own targets**: import (photograph a blank target, place its corners, enter its size, tap the aim point), and marker stickers to stick around a store-bought target
   - **Calibration intelligence** (needs real data across guns and sights): learn which way and how far a click moves the group, suggest scope adjustments, ammo shootout, progress charts
8. **iPhone:** the `:domain` module is plain Kotlin and can be shared, and OpenCV runs on iOS. Building needs a Mac (Xcode) or a cloud Mac, and sharing with testers through TestFlight needs a paid Apple developer account. The owner's iPad can test everything except the scope mount. Last, once scope mode settles.

After that come the extras. Ballistics tables are not a goal: competing apps (Shot Insights and others) are ballistics calculators, while ShotDelta's strength is where shots actually landed and the clicks to fix it.

**Waiting on testers:** the sights they use and whether they have printers. Few printers would move "your own targets" ahead of printable targets, and iron sights would change the design of sight profiles.

## Getting test data off the phone

The app is debuggable, so its private files can be copied off with `run-as`:

```bash
adb exec-out run-as com.dleon86.shotdelta tar cf - files/sessions/<id> databases > data.tar
```

`shots/002` and `vision/src/test/resources/shots002_reference.json` were made this way from session 3. The reference holes are each group's non-deleted holes after the owner's review.
