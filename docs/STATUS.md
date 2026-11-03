# ShotDelta status

_Last updated 2026-11-02._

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
- **Capture screen:** it assumes the BC-27 target.
- **Previous/Next:** in the first on-device check, two taps of Next once ended on the home screen. It couldn't be reproduced in three later tries.

## Next: planned

Reordered on 2026-11-02, once testers were in view (see "Phasing" in the spec). Printable targets moved up because they replace guessing where the paper is from its color, the cause of the warm-light bugs.

1. **Tester fixes (v1.x):**
   - the auto-capture stutter (see "Known rough edges")
   - a neutral default gun in place of the owner's rifle
   - data export, since uninstalling currently loses everything
2. **Printable targets (the center of v2):**
   - generated sheets with ArUco markers for exact corners and scale, in Letter and A4
   - light paper colors, so holes darken clearly
   - a printed check, such as a square to measure, to catch printers scaling with "fit to page"
   - removing what assumes BC-27: the capture screen, blue-based paper detection, and the built-in target list
3. **Sight profiles**, shaped by tester answers:
   - clicks per turn and click value per scope, in place of the assumed 10 clicks per turn
   - sights with no numbered dial or no clicks, such as iron sights
4. **Replay gallery** (the owner asked for this; it doesn't depend on the others, so it can move up):
   - a gallery of each session's photos, annotated with every variable: shooter, date and time, gun, ammo, distance, aim point, dial readings, shot count and group stats
   - a **replay**: a slide show that steps through the session group by group as the sheet fills up
5. **Your own targets:**
   - import: photograph a blank target, place its corners, enter its size, and tap the aim point (scoring rings can wait, since spread and offset don't need them)
   - marker stickers: print markers to stick around a store-bought target, giving it the same reliable corners as long as they don't move between photos
6. **Calibration intelligence** (last, because it needs real data across guns and sights):
   - learn which way and how far a click moves the group, for each gun and distance
   - suggest scope adjustments
   - ammo shootout
   - progress charts

After that come the extras, then firearms and ballistics.

**Waiting on testers:** the sights they use and whether they have printers. Few printers would move item 5 ahead of item 2's later polish, and iron sights would change the design of item 3.

## Getting test data off the phone

The app is debuggable, so its private files can be copied off with `run-as`:

```bash
adb exec-out run-as com.dleon86.shotdelta tar cf - files/sessions/<id> databases > data.tar
```

`shots/002` and `vision/src/test/resources/shots002_reference.json` were made this way from session 3. The reference holes are each group's non-deleted holes after the owner's review.
