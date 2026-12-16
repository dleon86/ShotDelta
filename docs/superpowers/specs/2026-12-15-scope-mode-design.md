# Scope mode: design

Date: 2026-12-15
Status: approved by owner 2026-12-15

Extends the [main design](2026-10-31-shotdelta-design.md). Covers steps 2 and 3 of the plan in [STATUS](../../STATUS.md), plus the live-watch half of step 4, which the owner asked to bring forward.

## What it is and why

The owner watches a Shoot-N-C target through a spotting scope (SVBONY SV28, 25-75x) with the phone clamped to the eyepiece. The first trip, at about 41 yards, showed what gets in the way:

- The phone changes lenses on its own, which moves and refocuses the picture.
- The picture isn't square with the target.
- ShotDelta only knows the BC-27 target, and only records hits when told a group is finished.

When this is done, the owner clamps the phone on, picks the lens once, and shoots. Each new hit the camera can see is photographed and logged without touching the phone. The owner's uncle and friends, who shoot at 100 yards with the same kind of setup, are the next users.

## Goals

- The chosen lens never changes until the user changes it.
- The target comes out square however the phone sits in the holder.
- New halos are found and placed in real units on the Shoot-N-C 12".
- **Auto-record**, an option: a new hit takes the picture by itself.
- Sessions already on the phone keep working, with nothing lost.

## Non-goals

- Sound trigger, the dim "watching" screen, heatmaps and timed drills. They come later and build on this.
- Other reactive targets, other Shoot-N-C sizes, and targets made by the user.
- Finding shots that missed the sheet or left no visible mark.
- Changing how BC-27 sessions work.

## Anti-goals

- Logging hits that aren't there. A false hit is worse than a missed one, because it quietly corrupts the group.
- Implying every shot was seen. The app says "10 fired, 4 found", and never invents the rest.
- Needing attention at the scope while shooting.

## What the first photos showed

Seven scope photos from 2026-12-15 and two photos of the same sheet, unshot, from 2026-12-06. Tests were throwaway scripts on a PC, not the app.

| Finding | Evidence | Effect on the design |
|---|---|---|
| The phone switched between two lenses | Photo data: ultrawide (2.02 mm) for photos 1, 4 and 7, main (6.9 mm) for the rest | Choose the physical lens |
| An app can see each lens | The phone lists main, ultrawide and 5x separately, and CameraX 1.6.2 can fix each stream to one (`Camera2Interop.Extender.setPhysicalCameraId`; the `CameraSelector` setting of the same name is ignored for a single camera) | No need to replace CameraX |
| The target sits 2-7 degrees off level | Measured from hand-placed corners | Straighten in software |
| Matching printed detail lines photos up well | Consecutive photos matched across lenses and zooms | Place the sheet once, then follow it |
| New halos can be found | All 9 new hits on clear black in the last three comparisons. It missed an overlapping hit and flagged lettering, a torn edge and the border | Good basis; needs the filters below |
| No new hits are seen where there are none | 25x compared with the last 75x photo, and 50x with 25x: 0 both times | Comparing photos is sound |
| Finding the sheet from nothing works on the photos so far | Color alone found 3 of 9. Scoring guesses against a drawing of the ideal sheet finds all 12 in `shots/003`, and nothing in photos without one (stage 2) | Hand-placed corners stay as the fallback |
| Live video needs enough detail | Photos shrunk to 1920 or 1440 px gave the same results as full size; 640 px added false hits | Ask for about 1920x1440 |
| The border's color depends on light and lens | On the same new sheet indoors, it ranged from yellow-green to mint (OpenCV hue 46 to 67), and the telephoto photo was washed out by glare | No single color cutoff: check the shape and rings too |
| Many shots can't be seen | About 4-5 new hits visible per 10-shot group | Record fired and found separately |

### Target measurements

From four photos of a new, flat sheet taken with all three lenses (three of them in `shots/003`, 2026-12-15), taking the sheet as exactly 12 in (304.8 mm) square. The four agree within about 2 mm. These replace the first measurements, which came from a creased sheet.

| Feature | Value |
|---|---|
| Center (aim point) | 152.4, 152.4 mm: the middle of the sheet (measured 152.9, 152.4) |
| Red center dot | 24 mm across |
| Inner red ring, middle of the line | 70.7 mm |
| Outer red ring, middle of the line | 169.7 mm |
| Black circle | 292.5 mm |

The sheet prints "9" on the black outside the outer ring, and "10" between the two rings. So each number is taken to score the area it sits in: 9 outside the outer ring, 10 between the rings, and 10 inside the inner ring, labelled X. *(my call; the owner should check this against the packaging)*

## Approaches

### Locking the lens

| Option | Trade-off |
|---|---|
| **Choose the physical lens in CameraX (picked)** | Keeps today's camera code. Must be proven on the phone with preview, video analysis and photos running together |
| Hold the zoom level fixed | Simplest, but Android can still swap lenses behind a fixed zoom |
| Rewrite the camera with Camera2 | Full control, much more code to read and maintain. Only if the first option fails on the phone |

### Finding the target

| Option | Trade-off |
|---|---|
| Find it from scratch in every frame | No setup, but the least reliable part so far, and a jump looks like new hits |
| **Find it once, then follow its printed detail (picked)** | One setup step; steady afterwards, and hand-placed corners work just as well as automatic ones |
| Stick markers around the sheet | Most exact, but means walking to the target, and markers get shot |

### Recording hits by themselves

| Option | Trade-off |
|---|---|
| Take a full photo on a timer and compare | Simple, but slow, hot and fills storage |
| **Watch the live video, then take a full photo to confirm (picked)** | Quick, and only saves photos that matter. Needs the steadiness rules below |
| Trigger on sound | Gives exact shot times, but neighbors' shots count too. Later, on top of this |

## How it works

### 1. Lens, focus and exposure

- The capture screen gets a lens button: **Main 1x**, **Ultrawide 0.5x**, **Telephoto 5x**, listing only what the phone reports. It starts on Main.
- The choice is remembered on the phone, separately for scope and normal capture.
- Every stream (preview, analysis, photo) is bound to that one physical lens. The app checks the focal length saved in each photo and warns if it doesn't match.
- If a phone doesn't offer separate lenses, the picker is hidden and the normal camera is used, with a short note that lens locking isn't available.
- **Lock** holds focus and exposure. The user taps the target to set them first, so the dark surround doesn't brighten the picture. Auto-record locks them when it starts. Changing lens unlocks them.

### 2. Targets described as data

`TargetGeometry` gains how to find the sheet and how hits look; `Stadium` already covers round rings, because a stadium of equal width and height is a circle.

- New session gets a target picker: BC-27, or Shoot-N-C 12".
- The session's target, not a fixed BC-27, drives the capture screen, straightening and detection.
- BC-27 detection and its test baselines don't change.

### 3. Squaring up the target

1. The app looks for the yellow-green border and checks it against the black circle and red rings. It shows an outline and the tilt, for example "Tilted 4° left".
2. If it's wrong or finds nothing, the user drags the corners, with the existing editor. Corners may sit outside the visible circle, since 75x can cut them off.
3. From then on the app follows the printed detail. A bump or a small turn of the phone is followed, not logged as hits.
4. Saved images are always straightened. The tilt reading is only a help for lining up the holder; nothing depends on it being zero.

If it can't follow the target (blocked, bumped hard, zoom changed), it says **"Lost the target"**, records nothing, and tries to find it again. If that fails for 10 seconds, it asks for the corners.

### 4. Finding halos

Compare the straightened picture with the last accepted one and look for new yellow-green on black.

- **Where:** inside the black circle, clear of its edge, the lettering and the red dot's edge.
- **Shape:** about halo-sized and roughly round, with sizes tuned on the test photos. The mark's position is the dark hole in the middle when visible. A small splatter with no clean hole is marked at its gray middle, otherwise the center of the halo is used.
- **Off the black:** a cover dot that lost its dark face, or a new small dark hole in the border. These count only in steady light, and only for planned shots still missing.
- **Overlaps:** a halo that grows out of an old one counts as a possible hit, shown with a "?" for the user to keep or remove.

### 5. Auto-record

A switch on the capture screen for Shoot-N-C sessions, off by default.

1. The user frames the target, takes the starting photo, and turns on **Auto-record**.
2. The app checks the live picture about twice a second.
3. A new mark must stay in the same place for 3 checks in a row, about 1.5 seconds. Insects, shimmer and glare rarely do.
4. The app takes a full photo, confirms the mark in it, adds the hit, vibrates briefly, and keeps watching. If the photo doesn't confirm it, the photo is deleted and nothing is logged.
5. The live screen shows the target with numbered hits, "Group 2: 4 found", **Undo last**, and **Next group**.

Rules that keep it honest:

- More than 3 new marks at once is treated as movement or a light change, not hits. The app re-checks its alignment, then asks "Add 5 new hits?" if they're still there.
- Marks found together get the same time, and their order is marked as unknown.
- Undo leaves a tombstone, so the same mark isn't added again.
- The screen stays on and the app must stay open, because Android stops the camera otherwise. Coming back re-finds the target, and anything new since then is offered as "Found while away".

**Groups.** The user never has to announce a group to get a photo. Hits join the open group until **Next group** is tapped. The app can't count shots by itself, because misses are invisible, so Next group asks "How many did you fire?", starting from the planned number. Closing the session without tapping it leaves the group open to continue later.

**Without auto-record**, the shutter button does the same thing by hand: each photo adds new hits to the open group. It waits 3 seconds after the tap so the scope stops shaking, and a photo that's still blurry offers a retake.

### 6. Data changes

Today one photo closes one group. Now a group can have many photos.

| Table | Change |
|---|---|
| `Photo` | adds `groupId` (empty for the starting photo) and `takenAt` (empty for old photos) |
| `Hole` | adds `photoId`, `foundAt`, `hitNumber` and `uncertain`; the first three are empty when unknown |
| `ShotGroup` | `photoId` is dropped, since photos now point to the group; adds `open` |

- Called `hitNumber`, not shot number: it's the order hits were seen, and misses aren't counted.
- Database version 3. The migration gives each existing group its one photo, marks it closed, and ties its holes to that photo. `MigrationTest` covers it with a version 2 database holding several groups, manual holes and tombstones. No destructive fallback.
- A group's number no longer equals its photo's number, so code relying on that (deleting, renumbering, review, reprocessing) changes with it.
- BC-27 sessions behave as before: one photo, one closed group.

## Testing

- The originals in `shots/shotdelta-scope-pics-1` hold GPS coordinates, so they are never committed.
- The nine photos, plus three of a new sheet, become `shots/003`, shrunk and stripped of location data and the embedded motion clips, with hits marked by Claude and checked by the owner.
- Off the phone: lens switching doesn't create hits; 25x and 50x give no new hits; clear new halos are found; lettering, tears and border are not. Baselines are recorded like the existing ones.
- The steadiness rules are plain Kotlin in `domain`, tested without a camera.
- On the phone: cover and uncover the eyepiece for each lens and check that the saved focal length never changes.

**Done when:** on a fresh sheet, a 10-shot group runs without touching the phone; at least 9 in 10 clearly visible hits on black are logged; no more than 1 false hit in the session; and the lens never changes. *(numbers are my call)*

## Build order

Each stage is installed and usable before the next starts.

1. **Lens picker and locks.** First thing, because a failure here changes the camera approach.
2. **Shoot-N-C target:** picker, squaring up, following, halo detection, with the manual shutter.
3. **Many photos per group:** the database change and the screens that rely on it.
4. **Auto-record.**

## Risks

- **All streams on one lens** works on the Pixel 10 Pro XL with 640x480 analysis (checked 2026-12-15). It may not be allowed at the larger analysis size. Fallback: a smaller analysis size, no lower than 1440 px on the long side, then Camera2.
- **Finding the sheet automatically** may stay unreliable on worn sheets. Hand-placed corners keep everything else working.
- **Following the target live** may be too slow twice a second. Fallback: check once a second.
- **Heat and battery** over a long session are unknown. Measure in stage 4.
- The live-video evidence comes from shrunken photos, not real video, which may be noisier.

## Left to the builder

Matching method, thresholds, screen layout details and names, within the rules above.
