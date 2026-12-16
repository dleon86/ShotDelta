# Scope mode, stage 2: the Shoot-N-C target

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** A session can use a Shoot-N-C 12" target: the app finds and straightens the sheet, follows it between photos, and marks new halos, with the manual shutter.

**Architecture:** Each target names its look. `visionFor(target)` returns the code that finds that sheet, lines two photos up, and spots new hits. The live camera and photo processing call it instead of BC-27 code. The finder scores guesses against a drawing of the ideal sheet, so it can tell a good fit from a bad one.

**Tech Stack:** Kotlin, OpenCV (template fit, SIFT, DIS optical flow), Compose.

**Spec:** `docs/superpowers/specs/2026-12-15-scope-mode-design.md`, sections 2-4.

## Global Constraints

- BC-27 results and test baselines don't change.
- No database change (that's stage 3). One photo still makes one group, so the overlap "?" mark waits for stage 3's `uncertain` column.
- Halos count only inside the black circle, clear of its edge and the lettering. Anything else is added by hand.
- Halo hits aren't cut off at the planned shot count: dropping a visible halo would be wrong more often than right.
- If two photos can't be lined up, record no hits rather than false ones.
- Never commit the original photos (GPS). Never run `connectedAndroidTest`.

## Review Focus

1. No target in view, or a BC-27: the finder returns nothing.
2. Zoom changed between photos: no new hits.
3. The finder fails on one photo but knew the last one: it starts from the last photo's corners.
4. Photos that can't be lined up: no hits, no crash.
5. An older BC-27 session opened after the update: works as before.

### Task 1: Target data and tilt (`domain`)

- [x] `enum class TargetLook { BLUE_SILHOUETTE, SHOOT_N_C }`, `TargetGeometry.look`, `Targets.SHOOT_N_C_12` (id `shootnc-12`, 304.8 mm square, center 152.4; zones X 70.7, 10 169.7, 9 292.5).
- [x] `tiltDegrees(corners)` and `tiltText(corners)`: "Level" under 1.5°, else "Tilted 4° left".

### Task 2: Finder, aligner, halo detector (`vision`)

- [x] `ShootNcFinder.find(bgr, hint: Quad?): Quad?`. Tests: finds all 12 photos in `shots/003`, nothing in `shots/001` or a scope picture with the target painted out.
- [x] `FeatureAligner.align(reference, moving): Mat?`, null when too little printed detail matches.
- [x] `HaloDetector.detectNew(previous, current): List<HoleCandidate>`. Tests against `shots003_reference.json` (hits marked by Claude, owner to check).
- [x] `TargetVision` and `visionFor(target)`.

### Task 3: Connect it (`app`)

- [x] `ProcessPhoto` and `PaperAnalyzer` use `visionFor`.
- [x] New session: target picker, starting from the last session's target.
- [x] Capture screen for Shoot-N-C: outline and tilt, manual shutter only.
- [x] The lens is remembered per target.
- [x] Corner editor starts from the last photo's corners when nothing was found.
- [x] `ProcessPhotoTest`: a Shoot-N-C baseline and group through the whole pipeline.

### Task 4: Check

- [x] All tests pass; install over the existing app; sessions still there.
- [ ] Owner: check the hits marked in `shots003_reference.json`.
- [ ] Owner: try it on a clean sheet indoors, then a session at the scope.
