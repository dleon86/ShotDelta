# Scope mode, stage 1: lens picker and locks

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** The capture screen uses one physical lens, chosen by the user and remembered, and can hold focus and exposure.

**Architecture:** `domain` turns the phone's raw lens list into a short menu. `app` reads that list from Android, binds CameraX to the chosen physical lens, and draws the controls. Detection is untouched.

**Tech Stack:** Kotlin, Compose, CameraX 1.6.2, DataStore.

**Spec:** `docs/superpowers/specs/2026-12-15-scope-mode-design.md`, section 1 and build order stage 1. Stages 2-4 get their own plans, because what this stage shows on the phone can change them.

## Global Constraints

- The lens never changes unless the user changes it. Default: Main.
- No separate lenses on the phone: hide the picker, use the normal camera, say lens locking isn't available.
- Changing lens unlocks focus and exposure.
- No database change. Never run `connectedAndroidTest`: it uninstalls the app and the owner's sessions with it.
- One remembered lens for now. Stage 2 splits it into scope and normal capture, once a session knows which it is.

## Review Focus

1. A phone with one rear camera: no picker, capture still works.
2. The remembered lens doesn't exist on this phone: fall back to Main.
3. The same lens listed twice (full and cropped sensor): shown once, full sensor wins.
4. Binding to a physical lens fails: use the normal camera and say so; never a black screen.
5. The saved photo came from another lens: warn the user.

### Task 1: Lens menu (`domain`)

**Files:** create `domain/.../CameraLens.kt`, test `CameraLensTest.kt`

**Produces:** `PhysicalLens(id: String, focalMm: Double, sensorWidthMm: Double)`, `enum LensKind { ULTRAWIDE, MAIN, TELEPHOTO }`, `CameraLens(id, kind, zoom: Double, focalMm)` with `label`, `lensMenu(all: List<PhysicalLens>, mainFocalMm: Double): List<CameraLens>`, `List<CameraLens>.choose(kind: LensKind): CameraLens?`

- [x] Tests, using the Pixel 10 Pro XL's real values: ids 3, 2, 4 in that order with labels "Ultrawide 0.5x", "Main 1x", "Telephoto 5x"; one lens or none gives an empty menu; `choose` falls back to Main.
- [x] Implement; `./gradlew :domain:test` passes.

### Task 2: Bind, lock and remember (`app`)

**Files:** create `ui/capture/BackLenses.kt` (reads lenses, checks a saved photo's focal length) and `ui/capture/CameraControls.kt` (lens chips, lock button); modify `CaptureScreen.kt`, `SettingsStore.kt`

- [x] `SettingsStore.lensKind: Flow<LensKind>` and `setLensKind`, default MAIN.
- [x] Capture screen rebinds preview, analysis and photo to the chosen lens. Planned through `CameraSelector.Builder.setPhysicalCameraId`, but CameraX ignores that for a single camera, so `LensUseCases` sets the lens on each stream instead. It also limits each lens to the photo sizes it supports.
- [x] Tapping the picture focuses and meters there and holds focus. Lock also holds exposure and white balance. Unlock returns to automatic.
- [x] After each photo, compare the saved focal length with the lens and warn on a mismatch.
- [x] All tests pass and the debug build succeeds.

### Task 3: On the phone

- [x] Install over the existing app (sessions kept). Open the capture screen on an existing session, without taking a photo.
- [x] For each lens, `dumpsys media.camera` shows all three streams on that physical camera id.
- [x] Take one photo on each lens (2026-12-15): the saved focal length matched the picked lens each time. Main saved 4080x3072, Ultrawide and Telephoto 4032x3024.
- [ ] Owner, at the scope: cover and uncover the eyepiece on each lens; the view never jumps, and no lens warning appears.
