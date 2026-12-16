# ShotDelta — Design

Date: 2026-10-31
Status: approved by owner 2026-10-31

## What it is and why

ShotDelta is a native Android app for logging pellet-gun target practice and dialing in a scope. The shooter photographs the target before shooting and again after every few shots. The app lines the photos up, finds the holes that are new since the previous photo, and treats each batch of new holes as a **group**. Every group carries the conditions it was shot under: gun, ammo, distance, shooter, and the scope's elevation and windage settings.

Two reasons it exists:

1. **Calibrate sights.** Seeing where each group lands relative to the bullseye, alongside the knob settings that produced it, shows cause and effect: "4 clicks right moved the group 1.2 inches right." Over time the app learns how far one click moves the shot and can suggest corrections.
2. **Keep a log.** Sessions, photos, groups, and notes are kept so progress is visible over weeks.

A third, personal reason: the owner wants experience with a real native Android app in Kotlin (they recently built a Kotlin app for Meta Quest headsets). That is why this is a native app rather than a web app, and why direct camera control is a feature, not just a means. The owner doesn't have time to write it themselves. They'll learn by **studying the finished code**, so the code should be easy to read and organized the way a typical modern Android app is.

### Who uses it

The owner, who is new to shooting. Currently shoots a **Benjamin Trail NP Mark II** in their backyard against a pallet backstop, usually 5 shots per photo, and occasionally at a range where the target is pulled back to the bench (so shots per photo vary). Phone: **Google Pixel 10 Pro XL**. Friends may occasionally take a turn on the same target.

## Goals

- Fast loop at the backstop: walk up, hold the phone up, photo takes itself, confirm the new holes, walk back.
- Accurate per-group position relative to the aim point, in real units (inches or millimeters), from handheld photos of a paper target that shifts and curls between photos.
- Track scope settings precisely and with little effort.
- Work entirely on the phone, offline.
- **Usable tomorrow**: a first version installed on the owner's phone and usable at the backstop on 2026-11-01. Not weeks of building.
- Be good to learn from by reading: idiomatic modern Android (Kotlin, Jetpack Compose, CameraX, Room), clean structure, tests.

## Non-goals

- No cloud accounts, sync, or server.
- No iOS or web version.
- Not a ballistics calculator, for now. See "Later: firearms and ballistics".
- No real-time detection in normal capture, where analysis happens per photo. Scope mode is the exception: see the [scope mode design](2026-12-15-scope-mode-design.md).

## Anti-goals (failure even if it "works")

- The capture loop becomes fiddly enough that it's easier to skip the photo.
- Wrong hole detection the user can't quickly fix. A missed or phantom hole must be correctable in a tap or two, because the sight math depends on it.
- Losing session data or photos.
- Sight-setting entry that lets the app's idea of the knob position silently drift from the real scope.

## Core concepts and data

Shape of the data, not a schema. The builder chooses the exact tables and fields.

- **Gun**: name, make/model, kind (air rifle for now; firearms later), caliber, sight type, scope description. Keep the model general enough that firearms and other sight types can be added later without reworking existing data. Don't bake "pellet" into names or fields that would also apply to bullets. Each scope knob has: clicks per turn (10 on the owner's scope), approximate total turns (windage ≈ 7, elevation ≈ 4–5), and which turning direction moves impact which way (learned, see below). Also a running shot count for maintenance.
- **Ammo**: name, brand, caliber, weight, notes.
- **Target type**: a data description of a printed target: paper size, aim point, scoring zones and their shapes, and features used for alignment. Adding a target type means adding data, not code.
- **Shooter**: a name. The owner is the default.
- **Session**: one physical target sheet over one sitting (it can be resumed later). Has a gun, target type, distance, start time, notes, weather (if available), and an ordered list of photos.
- **Photo**: the original image file plus the alignment result that maps it onto the target's flat coordinate system.
- **Group**: the holes that are new between one photo and the previous one. Belongs to a session. Records **shooter, ammo, distance, and sight settings for that group** (all can change mid-session), the number of shots fired, notes, and computed stats.
- **Aim point**: where the shooter aimed for a group. Defaults to the target type's aim point (center of the X on the BC-27). The user can tap anywhere on the target to set a different one, and that choice carries forward to the next group until changed. Stored per group, because every offset and sight suggestion is measured from it.
- **Hole**: a position on the target in real units on the target's flat coordinate system, its source (detected or user-added), and flags (e.g. "flyer — my fault", excluded from sight math).
- **Sight zero**: a saved knob position marked "zero" for a gun + ammo + distance combination.

Shooter is per group, not per session, so a friend can take a turn on the same sheet without splitting the session.

## Scope settings model

The owner's scope knobs are numbered 0–9, one click per number, and wrap around for multiple full turns. The visible number alone is ambiguous ("3" could be the 3rd, 13th, or 23rd click).

- The app keeps a **running click count** per knob, per gun.
- Between groups the user enters the **change** they made, e.g. "Elevation 3 clicks CW". The app adds it to the total and shows the dial number the scope should now read, as a quick check. If it doesn't match, the user corrects it right there.
- Settings **carry over between sessions**, because the owner leaves the knobs alone.
- **Dial reading is entered alongside every reference point.** When the user sets up a gun or marks a zero, they enter the number each dial actually shows (0–9). The running count starts from that reading, so the app's position is anchored to the real dial and the "you should now see N" check works from the first adjustment. A new gun's starting position is relative 0 at the entered dial reading. *(the "0" part is my call)*
- When the dial number the app expects doesn't match the scope, the user enters what the scope actually reads, and the app moves its count to the nearest matching value.
- The user can mark the current position as a **zero** for the current gun + ammo + distance, entering the dial readings as above. The app then shows the position relative to the relevant zero ("4 clicks right of your 10-yard zero").
- **Direction learning:** the app does not ask which way CW moves impact. It infers it from how groups move after the first adjustments, and lets the user confirm or override.
- **Click value is optional.** The owner doesn't know the scope's click value yet (e.g. "1/4 MOA per click"). The gun setup has an optional field for it. If it's filled in, suggestions work from the first session. If not, suggestions appear once the app has learned from a few adjustments.
- **Clicks-to-movement learning:** from pairs of groups (before and after an adjustment, same distance and ammo), the app estimates how far one click moves the group at a given distance, and scales it with distance.

## Screens

### Home
- **Continue session**: recent sessions with a thumbnail of the latest photo.
- **New session**.
- Sections for **Guns**, **Ammo**, **Targets**, **Gallery** (all session photos), **Achievements**, and **Progress** (charts over time).

### New session
Choose gun, ammo, target type, distance, and shooter. Sight settings default to the last known values for that gun. Choose whether the sheet is **fresh** or **already shot**. Either way the first photo is the baseline, and existing holes on a used sheet are treated as background, not as a group.

### Capture (CameraX)
Custom camera screen, not a stock intent or the ML Kit document scanner:
1. **Line up**: live outline of the paper as detected, a target box showing where the app wants it, and short hints ("step back", "hold flatter", tilt reading).
2. **Hold steady**: when the paper fills the box, is square enough, and the phone is still, the outline turns green, a ring fills, and the photo is taken **automatically**. Faint dots show the previous photo's holes as a guide.
3. **Review**: the straightened photo with new holes circled, old holes dimmed, and the group center marked. **Fix holes** or **Looks right**. Fixing means: **add** a hole the app missed, **remove** a phantom, and **drag** a hole to its true position, with a zoomed loupe under the finger for precision. Stats update live as holes change.

The same hole editing is available later from the active session and from past sessions, not only right after capture. Manual edits are always kept over the app's detection.

Mockup from the brainstorm: the three steps above, shown as three phone screens.

The capture screen should be able to choose a specific lens (main or telephoto). See "Shoot from the bench" below.

### Active session
- The latest photo fills the top of the screen, with a **color-coded box around each group** (one color per group, consistent everywhere that group appears).
- Toggleable **analysis overlay**: group centers, group size, aim point, offset arrows, and suggested correction.
- Under the photo: the settings for the **next** group: ammo, shooter, number of shots, aim point (shown on the photo, tap to move), sight change since the last group. Then one big **Take photo** button.
- **Notes** at session and group level.

### Setup screens
Add, edit, and view guns, ammo, targets, and shooters.

## Image pipeline

The hard part. The owner's sample photos (`shots/001/`) show:
- A BC-27 silhouette target (12"×18", light blue border, dark blue body, orange X zone, white ring lines with scores 7/8/9/X), pinned to rough wood with pushpins.
- Holes are small dark tears on dark blue, so contrast is low and changes with light.
- The paper **curls and ripples** between photos, especially at the bottom edge. Corner alignment alone is not enough.
- Lighting and angle vary between photos.

Required approach (the specific algorithms are the builder's call):
1. **Find the paper**: detect the target sheet's outline (live, for the capture guides, and on the final frame).
2. **Straighten**: perspective-correct to the target type's flat coordinate system using the paper corners.
3. **Refine alignment**: use printed features (ring lines, X, silhouette edge) to correct local warping so photo N lines up with photo N−1 where the holes are.
4. **Find new holes**: compare the aligned current photo with the aligned previous photo, so pre-existing holes (including a used sheet's) are ignored. The expected shot count for the group is a strong hint.
5. **Measure**: hole positions from the aim point in real units. Group center, group size, score per hole.
6. **User correction**: the review step is always available and authoritative.

**Accuracy target** *(my call)*: hole centers within about 0.1" of true position (roughly one .177 pellet diameter's worth of slack), with automatic detection finding most holes in good light. The review step covers the rest. A shot through an existing hole may be invisible to differencing. The expected shot count lets the app flag "found 4 of 5" so the user can add the missing one by hand.

**Reference answers for tests** *(my call)*: the builder hand-marks hole positions on the sample photos and uses those as the reference for automated tests.

OpenCV for Android is the expected toolkit. The `shots/001/` photos (6 photos of one BC-27 sheet over one session: a fresh baseline, then 5 shots between each later photo, about 25 holes total) are the first test set and should be used for automated tests of the pipeline, runnable off-device where practical.

## Analysis

Per group:
- Center offset from the aim point (right/left and high/low, in the chosen units).
- Group size: extreme spread, plus mean radius. In the chosen units, and as an angle (MOA or milliradians) at the recorded distance.
- Scores per the target's zones.
- Flyers marked "my fault" are shown but excluded from center and size math.

Across groups and sessions:
- **Sight suggestion**: "3 clicks up, 2 left" toward the aim point, once click size and direction are known (or estimated from the scope's nominal value until learned).
- **Ammo shootout**: a session mode for alternating pellets that ranks ammo by group size at the same distance. Pellet guns are notoriously picky about ammo.
- **Progress**: group size over time, by gun, ammo, and distance.

## Further features (all wanted; ordering is in "Phasing")

- **Flyer marking**: tap a hole to mark it as a shooter error.
- **Weather**: automatically log wind and temperature for the session from location, when available. Optional and offline-tolerant.
- **Gun maintenance**: shots fired per gun (from group shot counts), with a configurable cleaning or lube reminder.
- **Replay gallery** (owner asked for it after version 1): for each session, its photos with every variable annotated on them (shooter, date and time, gun, ammo, distance, aim point, dial readings, shot count, group stats), and a **replay**: a slide show that steps through the session group by group as the sheet fills up.
- **Sharing**: a shareable summary image of a session.
- **Achievements**: e.g. first X, tightest group, sessions in a row. The builder proposes an initial set.
- **Gallery**: browse all photos by session (the replay gallery above is its first form).
- **Shoot from the bench**: try capturing from the shooting position with the Pixel's 5× telephoto (backyard distances are roughly 10 yards). Needs a feasibility check: can .177/.22 holes be found reliably at that range? If yes, the capture flow should support it.
- **Printable targets** (owner is enthusiastic): the app generates PDF targets with exact ring geometry and **ArUco markers** at the corners for robust alignment and scale, with optional multiple aim points per sheet. They print on the owner's Brother MFC-9970CDW (letter and legal; larger targets tile across pages), and testers need A4 as well as letter, plus a printed check for printers that scale pages. Hand-drawn targets could later follow a standard layout with fiducials.
- **More target types**: data-defined, as above.
- **Scope mode** (owner's uncle, 2026-12-06): 100 yd shooters watch the target through a tripod spotting scope with a phone adapter (the owner tests with an SVBONY SV28 25-75x 100 mm). The phone looks through the eyepiece and records new hits shot by shot or in batches, with a manual trigger first, then live watching and a sound trigger. A group can take many captures, and each hole records its shot number and time. Moving the frame must not lose holes, and holes can be dragged into place by hand.
- **Shoot-N-C 12" target** (Birchwood Casey, the uncle's target): hits show as bright yellow-green rings on black, and the sheet has a fluorescent border. Supporting it needs data-defined targets that say how to find the sheet and how hits look.
- **Newest-first order**: a toggle for the order of groups in a session.
- **Heatmaps**: per group, per session, or across sessions, in a color scale that works for color blindness.
- **Timed drills**: par times, time to first shot, split times and score vs. time, using shot times from scope mode.
- **iPhone build**: later. The owner has an iPad for testing but no iPhone, and building needs a Mac.
- **Export and backup**: export a session or everything (data + photos) to a file the user can save to Drive or elsewhere. Import that file back.

## Later: firearms and ballistics

The owner wants to share the app eventually with family who shoot real firearms at a range. Not in the first release, but the data model should not rule it out:
- **More gun and ammo kinds**: rifles and pistols, bullets with weight and ballistic coefficient, and box/lot details.
- **More sight types**: scopes in MOA or MRAD, iron sights, red dots. Each has its own way of adjusting, and many have no clicks at all. This needs its own design pass later.
- **Ballistics calculator**: given muzzle velocity, the projectile's ballistic coefficient, sight height, and the distance you zeroed at, predict drop and wind drift at other distances. Then "zeroed at 10 yards, shooting at 25" becomes a predicted hold or click change instead of trial and error. Pellets lose speed fast, so this matters even for air guns. Measuring muzzle velocity needs a chronograph.

## Phasing (my call; the owner wants all features eventually)

1. **Core loop, usable 2026-11-01**: guns, ammo, shooters, BC-27 target type; new and continued sessions; CameraX capture with guides and auto-capture; alignment and new-hole detection with review and hole editing; aim point per group; groups with per-group settings; scope click tracking with dial readings and zero; group stats; imperial and metric units; notes; active-session overlay.
2. **Tester fixes (v1.x)**: the auto-capture stutter, a neutral default gun, export and import, and a newest-first toggle for groups.
3. **Version 2: the Shoot-N-C target and scope mode first** (reordered 2026-12-06 after the uncle's feedback): data-defined targets with the Shoot-N-C 12", then scope mode with a manual trigger, then live watch and sound trigger, heatmaps and timed drills. After those: sight profiles shaped by tester answers, the replay gallery, printable ArUco targets (first in the 2026-11-02 order), your own targets (import, plus marker stickers for store-bought targets), and calibration intelligence: direction and click-size learning, sight suggestions, ammo shootout, progress charts. An iPhone build closes version 2.
4. **Extras**: weather, maintenance counter, sharing, achievements, telephoto bench capture.
5. **Firearms and ballistics**, as above.

Version 1 (phase 1, shipped 2026-10-31) also gained, from the owner's first range sessions: deleting photos, groups and sessions; per-group editing of shot count, distance and aim point; pinch zoom and previous/next in review; flyer marking; and each gun's dial numbering direction.

The builder may reorder within phases. Phase 1 must be installed on the owner's phone and usable at the backstop by 2026-11-01. Automatic hole detection will likely be imperfect at first. That is acceptable because hole editing is the safety net, so editing must be solid before detection is polished. If something in phase 1 has to slip, the order of priority is: capture and straightening, hole editing, groups and sight tracking, automatic detection quality, then polish of the capture guides.

## Constraints and decisions

- **Platform**: native Android, Kotlin. Primary device: the owner's Pixel 10 Pro XL, which is available for on-device testing. Camera features (guides, auto-capture, lens choice) are tested on the phone. The image pipeline is also tested off-device against the sample photos.
- **UI**: Jetpack Compose. *(my call)*
- **Camera**: CameraX. *(my call; chosen for lens selection and live frame analysis)*
- **Image processing**: OpenCV for Android. *(my call)*
- **Storage**: on-device. Room for data, app-private files for photos. *(my call)*
- **Units**: imperial (inches, yards) and metric (millimeters, meters), switchable in settings, with imperial as the default *(default is my call)*. Store values in a single internal unit and convert only for display, so switching never changes recorded data. MOA and milliradians are both shown for group size where relevant.
- **Install**: built on the owner's Windows PC and installed to the phone over USB or Wi-Fi debugging from Android Studio. No Play Store.
- **Name**: ShotDelta (app name, application ID, package names, and repo name).
- **Source control**: new **private** GitHub repository, which may be made public later. Keep secrets and personal data out of the repo history so that switching to public stays easy. Project folder: `C:\Users\danny\dev\Projects\ShotDelta`. The existing `shots/` folder holds sample photos and stays as test data.

## Left to the builder

- Module and package layout, architecture pattern, dependency injection.
- Exact database schema.
- The specific CV algorithms, thresholds, and how to test them.
- Visual design, colors, icons (follow Material 3).
- Minimum Android version (the Pixel 10 runs current Android; no need to support old devices).
- The initial achievement list.
- How weather is sourced.
