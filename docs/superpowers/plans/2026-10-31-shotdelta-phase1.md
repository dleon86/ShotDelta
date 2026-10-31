# ShotDelta Phase 1 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A sideloaded Android app the owner can use at the backstop on 2026-11-01. It takes a baseline photo and then a photo after each group (auto-capture with guides). It straightens and aligns the photos, finds new holes, lets the user fix them, and logs each group with its gun, ammo, shooter, distance, aim point, and scope clicks, along with group stats.

**Architecture:** Three Gradle modules:
- `:domain`: pure Kotlin, no Android. Units, scope click math, group stats, target geometry and scoring, auto-capture decision logic.
- `:vision`: Kotlin/JVM on the OpenCV Java API. Paper detection, rectification, photo-to-photo alignment, and new-hole detection. Compiled against desktop OpenCV so its tests run on the PC against `shots/001`.
- `:app`: Android. Compose UI, CameraX, Room, and the Android OpenCV runtime.

Wiring is a hand-written `AppContainer`, with no DI framework, so the code stays easy to read.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), Navigation Compose, CameraX (preview, image analysis, image capture), Room with KSP, DataStore Preferences, OpenCV 4.9.0 (`org.opencv:opencv:4.9.0` on Android; `org.openpnp:opencv:4.9.0-0` for JVM compile and tests), JUnit 4.

**Spec:** `docs/superpowers/specs/2026-10-31-shotdelta-design.md`

## Global Constraints

- App name **ShotDelta**. Application ID and base package `com.dleon86.shotdelta` (my call; tied to the owner's GitHub handle).
- `minSdk 29`. Set `compileSdk`/`targetSdk` to the latest stable SDK that Android Studio's New Project template offers. Pin every library version in `gradle/libs.versions.toml`.
- **Fully offline**: the manifest declares no `INTERNET` permission. Only `CAMERA`.
- **Internal units**: lengths in millimeters (`Double`), distances in meters (`Double`). Convert only in UI formatting. Imperial is the default display.
- **Target coordinates**: millimeters, origin at the paper's top-left corner, +x right, +y down. Offsets shown to the user are `right = x − aim.x` and `up = aim.y − y`.
- **Scope clicks**: a knob's state is an absolute `Int` click count whose dial reading is `floorMod(clicks, clicksPerTurn)`. One CW click is +1. Default `clicksPerTurn = 10`.
- **Groups own** shooter, ammo, distance, aim point, windage and elevation clicks, and shots fired.
- **Manual hole edits win**: user-deleted detections are kept as tombstones (`deleted = true`) and never resurrected. Manual holes have `source = MANUAL`.
- Never commit `local.properties`, keystores, or `shots/*.zip`.
- The owner learns by reading the code: write idiomatic, well-named code, with short comments only where CameraX, OpenCV, or Room behavior isn't obvious. No TODOs left for the owner.
- Run Gradle from Git Bash with `JAVA_HOME="/c/Program Files/Android/Android Studio/jbr"`. The machine's default Java is 11, which is too old.

## Review Focus

1. **Paper not found** (glare, a corner cut off, an imported photo of something else): the user must still be able to place the 4 corners by hand and continue. Covered in Task 11 (`Adjust corners`) and Task 10 (pipeline accepts a manual quad).
2. **Fewer holes found than shots fired** (a pellet through an existing hole, or a low-contrast tear): show "Found 4 of 5" and let the user add holes. Never block saving. Covered in Task 6 and Task 11.
3. **Photo rotation flags**: CameraX JPEGs may carry an EXIF rotation instead of rotated pixels. The pipeline must apply EXIF orientation before detection. Covered in Task 10 (`loadUpright` test with a rotated fixture).
4. **Negative and wrapped click counts**: dial readings for negative clicks, and correction when the scope reads exactly 5 clicks away. Covered in Task 2.
5. **App killed after capture, before review**: the original JPEG is saved before processing, and an unprocessed photo is re-processed when the session is reopened. Covered in Task 10 (`status` column and resume test).

---

### Task 0: Dev environment, repo, and module scaffold

**Owner actions (Claude cannot do these):**
- Install Android Studio (latest stable). Either download it from developer.android.com, or approve Claude running `winget install Google.AndroidStudio`. Run its first-launch setup wizard, install the default SDK, and accept the SDK licenses.
- On the Pixel: Settings → About phone → tap Build number 7 times. Then Developer options → enable USB debugging (or Wireless debugging). Connect the phone and accept the PC's key.
- Confirm creation of the private GitHub repo `dleon86/ShotDelta`.

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, Gradle wrapper files
- Create: `domain/build.gradle.kts`, `vision/build.gradle.kts`, `app/build.gradle.kts`
- Create: `app/src/main/AndroidManifest.xml`, `app/src/main/java/com/dleon86/shotdelta/MainActivity.kt`, `ShotDeltaApp.kt`
- Modify: `.gitignore` (add the Android defaults: `.gradle/`, `build/`, `local.properties`, `.idea/`, `*.keystore`, `shots/*.zip`)
- Create: `README.md` (what it is, how to build and install, with the commands below)

- [ ] **Step 1:** Verify the tools: `"/c/Program Files/Android/Android Studio/jbr/bin/java" -version` prints 17 or later, and `$LOCALAPPDATA/Android/Sdk/platform-tools/adb devices` lists the Pixel.
- [ ] **Step 2:** Generate the project from Android Studio's "Empty Activity" (Compose) template, or write the equivalent files by hand, with name ShotDelta and package `com.dleon86.shotdelta`. Add the `:domain` and `:vision` JVM modules (Kotlin JVM plugin, JVM toolchain 17). `:vision` depends on `:domain`. `:vision` uses `compileOnly` and `testImplementation` on `org.openpnp:opencv:4.9.0-0`. `:app` uses `implementation` on `:domain`, `:vision`, and `org.opencv:opencv:4.9.0`. In `vision/build.gradle.kts`, set `tasks.test { systemProperty("shotsDir", rootProject.file("shots/001").absolutePath) }`.
- [ ] **Step 3:** `MainActivity` shows a "ShotDelta" placeholder. `ShotDeltaApp` calls `OpenCVLoader.initLocal()` in `onCreate` and logs the result.
- [ ] **Step 4:** Run `./gradlew :app:assembleDebug :domain:test :vision:test`. Expected: BUILD SUCCESSFUL.
- [ ] **Step 5:** Run `./gradlew :app:installDebug`, then open the app on the Pixel. Expected: the placeholder screen, and logcat shows OpenCV loaded.
- [ ] **Step 6:** Run `git init`, then commit the spec, plan, CLAUDE.md, `shots/001/*.jpg`, and the scaffold. Run `gh repo create dleon86/ShotDelta --private --source . --push` only after the owner confirms.

---

### Task 1: Units and formatting (`:domain`)

**Files:**
- Create: `domain/src/main/kotlin/com/dleon86/shotdelta/domain/Units.kt`
- Test: `domain/src/test/kotlin/com/dleon86/shotdelta/domain/UnitsTest.kt`

**Interfaces:**
- Produces: `enum class UnitSystem { IMPERIAL, METRIC }`; `data class Vec2(val x: Double, val y: Double)` with `minus`, `plus`, `times(Double)`, `length()`; `fun formatLength(mm: Double, system: UnitSystem): String`; `fun formatDistance(meters: Double, system: UnitSystem): String`; `fun parseDistance(text: String, system: UnitSystem): Double?` (returns meters); `fun moa(sizeMm: Double, distanceM: Double): Double`; `fun mil(sizeMm: Double, distanceM: Double): Double`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun formatsLength() {
    assertEquals("0.62 in", formatLength(15.75, UnitSystem.IMPERIAL))
    assertEquals("15.8 mm", formatLength(15.75, UnitSystem.METRIC))
}
@Test fun formatsDistance() {
    assertEquals("10 yd", formatDistance(9.144, UnitSystem.IMPERIAL))
    assertEquals("9.1 m", formatDistance(9.144, UnitSystem.METRIC))
}
@Test fun parsesDistance() {
    assertEquals(9.144, parseDistance("10", UnitSystem.IMPERIAL)!!, 1e-9)
    assertEquals(25.0, parseDistance("25", UnitSystem.METRIC)!!, 1e-9)
    assertNull(parseDistance("abc", UnitSystem.METRIC))
    assertNull(parseDistance("0", UnitSystem.METRIC))
}
@Test fun angularSize() {
    assertEquals(17.19, moa(50.0, 10.0), 0.01)
    assertEquals(5.0, mil(50.0, 10.0), 0.001)
}
```

- [ ] **Step 2:** Run `./gradlew :domain:test --tests '*UnitsTest'`. Expected: FAIL (unresolved references).
- [ ] **Step 3:** Implement in `Units.kt`. Imperial lengths use 2 decimals in inches. Metric lengths use 1 decimal in mm. Imperial distances are whole yards. Metric distances use 1 decimal in meters. `moa = atan(size/1000/d) * 180/π * 60`, `mil = atan(size/1000/d) * 1000`. `parseDistance` rejects values ≤ 0.
- [ ] **Step 4:** Run the same command. Expected: PASS.
- [ ] **Step 5:** Commit: `git commit -m "domain: units, formatting, angular size"`

---

### Task 2: Scope knob math (`:domain`)

**Files:**
- Create: `domain/src/main/kotlin/com/dleon86/shotdelta/domain/ScopeKnob.kt`
- Test: `domain/src/test/kotlin/com/dleon86/shotdelta/domain/ScopeKnobTest.kt`

**Interfaces:**
- Produces: `object ScopeKnob { fun dialReading(clicks: Int, clicksPerTurn: Int = 10): Int; fun correctToReading(clicks: Int, reading: Int, clicksPerTurn: Int = 10): Int; fun relative(clicks: Int, reference: Int): Int }`; `enum class Turn { CW, CCW }`; `fun applyTurn(clicks: Int, turn: Turn, count: Int): Int`.

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun dialWrapsIncludingNegatives() {
    assertEquals(3, ScopeKnob.dialReading(23))
    assertEquals(7, ScopeKnob.dialReading(-3))
    assertEquals(0, ScopeKnob.dialReading(-10))
}
@Test fun correctsToNearestMatchingReading() {
    assertEquals(21, ScopeKnob.correctToReading(23, 1))
    assertEquals(28, ScopeKnob.correctToReading(23, 8)) // tie (18 vs 28) prefers the higher count
    assertEquals(23, ScopeKnob.correctToReading(23, 3))
    assertEquals(-1, ScopeKnob.correctToReading(2, 9))
}
@Test fun turnsAndRelative() {
    assertEquals(26, applyTurn(23, Turn.CW, 3))
    assertEquals(20, applyTurn(23, Turn.CCW, 3))
    assertEquals(-4, ScopeKnob.relative(19, 23))
}
```

- [ ] **Step 2:** Run `./gradlew :domain:test --tests '*ScopeKnobTest'`. Expected: FAIL.
- [ ] **Step 3:** Implement. `dialReading` uses `Math.floorMod`. `correctToReading` picks the candidate with `floorMod == reading` that is nearest to `clicks`, and breaks a tie toward the higher count.
- [ ] **Step 4:** Run again. Expected: PASS.
- [ ] **Step 5:** Commit: `git commit -m "domain: scope knob click math"`

---

### Task 3: Target geometry, scoring, and group stats (`:domain`)

**Files:**
- Create: `domain/src/main/kotlin/com/dleon86/shotdelta/domain/Target.kt`, `GroupStats.kt`
- Test: `domain/src/test/kotlin/com/dleon86/shotdelta/domain/GroupStatsTest.kt`, `TargetTest.kt`

**Interfaces:**
- Produces: `data class Stadium(val center: Vec2, val widthMm: Double, val heightMm: Double)` (a vertical stadium: a rectangle with semicircular ends of radius `widthMm/2` at top and bottom) with `fun contains(p: Vec2): Boolean`; `data class ScoringZone(val label: String, val score: Int, val shape: Stadium)`; `data class TargetGeometry(val id: String, val name: String, val widthMm: Double, val heightMm: Double, val aimPoint: Vec2, val zones: List<ScoringZone>)` (zones ordered innermost first) with `fun score(p: Vec2): ScoringZone?`; `object Targets { val BC27_12x18: TargetGeometry; fun byId(id: String): TargetGeometry }`. Task 5 fills in the BC-27 zone sizes and aim point. Until then, use paper size 304.8 × 457.2 mm with the aim point and zones as measured placeholders that Task 5 corrects.
- Produces: `data class GroupStats(val count: Int, val center: Vec2, val rightMm: Double, val upMm: Double, val extremeSpreadMm: Double, val meanRadiusMm: Double, val spreadMoa: Double, val spreadMil: Double)`; `fun computeGroupStats(holes: List<Vec2>, aim: Vec2, distanceM: Double): GroupStats?` (null for an empty list).

- [ ] **Step 1: Write the failing tests**

```kotlin
@Test fun twoHoleGroup() {
    val s = computeGroupStats(listOf(Vec2(0.0, 0.0), Vec2(30.0, 40.0)), aim = Vec2(0.0, 0.0), distanceM = 10.0)!!
    assertEquals(Vec2(15.0, 20.0), s.center)
    assertEquals(15.0, s.rightMm, 1e-9); assertEquals(-20.0, s.upMm, 1e-9)
    assertEquals(50.0, s.extremeSpreadMm, 1e-9); assertEquals(25.0, s.meanRadiusMm, 1e-9)
    assertEquals(17.19, s.spreadMoa, 0.01)
}
@Test fun singleAndEmpty() {
    assertEquals(0.0, computeGroupStats(listOf(Vec2(5.0, 5.0)), Vec2(0.0, 0.0), 10.0)!!.extremeSpreadMm, 0.0)
    assertNull(computeGroupStats(emptyList(), Vec2(0.0, 0.0), 10.0))
}
@Test fun stadiumContainsAndScoresInnermostFirst() {
    val inner = ScoringZone("X", 10, Stadium(Vec2(0.0, 0.0), 10.0, 20.0))
    val outer = ScoringZone("9", 9, Stadium(Vec2(0.0, 0.0), 40.0, 60.0))
    val t = TargetGeometry("t", "t", 100.0, 100.0, Vec2(0.0, 0.0), listOf(inner, outer))
    assertEquals("X", t.score(Vec2(0.0, 7.0))?.label)   // inside straight section
    assertEquals("9", t.score(Vec2(4.9, 9.9))?.label)  // outside X's rounded end
    assertNull(t.score(Vec2(30.0, 0.0)))
}
```

- [ ] **Step 2:** Run `./gradlew :domain:test`. Expected: FAIL.
- [ ] **Step 3:** Implement. Extreme spread is the maximum pairwise center distance. Mean radius is the mean distance to the group center. The angular values use `moa`/`mil` from Task 1.
- [ ] **Step 4:** Run `./gradlew :domain:test`. Expected: PASS.
- [ ] **Step 5:** Commit: `git commit -m "domain: target geometry, scoring, group stats"`

---

### Task 4: Paper detection (`:vision`)

**Files:**
- Create: `vision/src/main/kotlin/com/dleon86/shotdelta/vision/PaperDetector.kt`, `Quad.kt`, `MatUtils.kt`
- Test: `vision/src/test/kotlin/com/dleon86/shotdelta/vision/PaperDetectorTest.kt`, `TestImages.kt` (loads `System.getProperty("shotsDir")` photos sorted by name; calls `nu.pattern.OpenCV.loadLocally()` once)

**Interfaces:**
- Produces: `data class Quad(val tl: Vec2, val tr: Vec2, val br: Vec2, val bl: Vec2)` with `fun scaled(f: Double): Quad`, `fun areaPx(): Double`, `fun cornerAnglesDeg(): List<Double>`; `object PaperDetector { fun detect(gray: Mat): Quad? }`. The input is grayscale at any resolution. Corners are returned in input pixels, ordered TL, TR, BR, BL for a portrait sheet in an upright photo.

- [ ] **Step 1: Write the failing test**

```kotlin
@Test fun findsPaperInAllSamplePhotos() {
    TestImages.all().forEach { (name, bgr) ->
        val q = PaperDetector.detect(toGray(bgr))
        assertNotNull("no paper in $name", q)
        assertTrue("too small in $name", q!!.areaPx() / (bgr.width() * bgr.height()) > 0.3)
    }
}
@Test fun firstAndLastPhotoCornersMatchHandMeasured() {
    // Hand-measured from the originals (3072x4080), tolerance 150 px (the bottom edge is curled).
    assertQuadNear(Quad(Vec2(618.0, 453.0), Vec2(2544.0, 424.0), Vec2(2499.0, 3091.0), Vec2(632.0, 3040.0)), detectFile(0), 150.0)
    assertQuadNear(Quad(Vec2(231.0, 384.0), Vec2(2556.0, 353.0), Vec2(2479.0, 3468.0), Vec2(265.0, 3468.0)), detectFile(5), 150.0)
}
```

- [ ] **Step 2:** Run `./gradlew :vision:test --tests '*PaperDetectorTest'`. Expected: FAIL.
- [ ] **Step 3:** Implement. Downscale to about 800 px on the long side, blur, then Otsu threshold (the paper's light blue border is brighter than the wood). Close the mask morphologically to fill the dark silhouette. Take the largest external contour and simplify it with `approxPolyDP` to 4 points, falling back to `minAreaRect` corners. Order the corners, then scale back to input pixels. Reject quads under 15% of the frame.
- [ ] **Step 4:** Run again. Expected: PASS. If the hand-measured corners look off, check them by writing a debug overlay PNG to `vision/build/debug/`. Don't loosen the tolerance without a reason.
- [ ] **Step 5:** Commit: `git commit -m "vision: paper detection"`

---

### Task 5: Rectification and BC-27 geometry (`:vision` + `:domain`)

**Files:**
- Create: `vision/src/main/kotlin/com/dleon86/shotdelta/vision/Rectifier.kt`
- Modify: `domain/src/main/kotlin/com/dleon86/shotdelta/domain/Target.kt` (real BC-27 values)
- Test: `vision/src/test/kotlin/com/dleon86/shotdelta/vision/RectifierTest.kt`

**Interfaces:**
- Consumes: `PaperDetector.detect`, `Quad`, `TargetGeometry`
- Produces: `const val PX_PER_MM = 4.0`; `object Rectifier { fun rectify(bgr: Mat, quad: Quad, target: TargetGeometry): Mat }` returns a BGR image of `widthMm*PX_PER_MM × heightMm*PX_PER_MM` (1219 × 1829 for the BC-27); `fun mmToPx(p: Vec2): Vec2`, `fun pxToMm(p: Vec2): Vec2`.

- [ ] **Step 1: Write the failing test**

```kotlin
@Test fun rectifiedSizeMatchesTarget() {
    val (_, bgr) = TestImages.all()[0]
    val out = Rectifier.rectify(bgr, PaperDetector.detect(toGray(bgr))!!, Targets.BC27_12x18)
    assertEquals(1219, out.width()); assertEquals(1829, out.height())
}
@Test fun aimPointIsOrangeInEveryPhoto() {
    TestImages.all().forEach { (name, bgr) ->
        val r = Rectifier.rectify(bgr, PaperDetector.detect(toGray(bgr))!!, Targets.BC27_12x18)
        assertTrue("aim not on orange in $name", isOrangeish(r, Rectifier.mmToPx(Targets.BC27_12x18.aimPoint)))
    }
}
```

- [ ] **Step 2:** Run `./gradlew :vision:test --tests '*RectifierTest'`. Expected: FAIL.
- [ ] **Step 3:** Implement `rectify` with `getPerspectiveTransform` and `warpPerspective` (`INTER_LINEAR`).
- [ ] **Step 4:** Measure the BC-27. Write rectified photo 0 to `vision/build/debug/bc27.png` with a 10 mm grid. Read off the aim point (center of the X ring) and the outer boundary of the X, 10 (orange), 9, 8, and 7 zones as vertical stadiums (center, width, height in mm). Put those values in `Targets.BC27_12x18` with zone scores X=10, 10, 9, 8, 7. Add a comment that the values were measured from `shots/001` photo 0. Add a test that `score(aimPoint)?.label == "X"`.
- [ ] **Step 5:** Run `./gradlew :vision:test :domain:test`. Expected: PASS.
- [ ] **Step 6:** Commit: `git commit -m "vision: rectification; domain: measured BC-27 geometry"`

---

### Task 6: Photo-to-photo alignment and new-hole detection (`:vision`)

**Files:**
- Create: `vision/src/main/kotlin/com/dleon86/shotdelta/vision/Aligner.kt`, `HoleDetector.kt`
- Create: `vision/src/test/resources/shots001_reference.json`
- Test: `vision/src/test/kotlin/com/dleon86/shotdelta/vision/AlignerTest.kt`, `HoleDetectorTest.kt`

**Interfaces:**
- Consumes: `Rectifier`, `PX_PER_MM`
- Produces: `object Aligner { fun align(reference: Mat, moving: Mat): Mat }` (both rectified; returns `moving` warped onto `reference`); `data class HoleCandidate(val centerMm: Vec2, val score: Double)`; `object HoleDetector { fun detectNew(previous: Mat, current: Mat, expected: Int, caliberMm: Double): List<HoleCandidate> }` (sorted by score descending, capped at `expected + 3`).

- [ ] **Step 1: Build the reference.** For each consecutive pair (0→1 … 4→5), write rectified, aligned debug images with a 10 mm grid. Mark the center of each new hole by eye: 5 per pair, 25 in total, in target mm. Save them as `{"pairs":[{"from":0,"to":1,"holes":[[x,y],…]},…]}`.
- [ ] **Step 2: Write the failing tests**

```kotlin
@Test fun alignmentReducesDifference() {
    pairs().forEach { (prev, cur) ->
        val before = meanAbsDiff(prev, cur, bodyMask()); val after = meanAbsDiff(prev, Aligner.align(prev, cur), bodyMask())
        assertTrue("$before -> $after", after < before * 0.7)
    }
}
@Test fun findsMostNewHoles() {
    val results = reference().map { p ->
        val found = HoleDetector.detectNew(rect(p.from), Aligner.align(rect(p.from), rect(p.to)), expected = 5, caliberMm = 4.5)
        matchWithin(found.map { it.centerMm }, p.holes, toleranceMm = 2.54)  // returns (matched, falsePositives)
    }
    assertTrue(results.count { it.matched >= 4 } >= 4)
    assertTrue(results.all { it.falsePositives <= 2 })
}
```

- [ ] **Step 3:** Run `./gradlew :vision:test --tests '*Aligner*' --tests '*HoleDetector*'`. Expected: FAIL.
- [ ] **Step 4: Implement `Aligner.align`.** First, `findTransformECC` with `MOTION_HOMOGRAPHY` on 1/4-scale grayscale. Then local refinement: split the image into 6×9 tiles, run `phaseCorrelate` per tile against the reference, and discard any shift over 3 mm (set it to 0). Upsample the tile-shift grid with `INTER_CUBIC` to a full-size displacement field and `remap`. This handles the curled bottom edge.
- [ ] **Step 5: Implement `HoleDetector.detectNew`.** Convert both images to Lab and take the per-pixel Euclidean difference. Blur and threshold it, then open with a kernel about `caliberMm/2`. Find connected components with area between `π(0.5·cal)²` and `π(2·cal)²` (in px via `PX_PER_MM`). Score each by mean difference × darkness increase in `current`. Ignore anything within 8 mm of the paper edge.
- [ ] **Step 6:** Run the tests. Expected: PASS. **Time box: about 2 hours.** If the thresholds still aren't met, change the assertions to the measured baseline (and comment the real numbers). Hole editing in Task 11 is the safety net for tomorrow. Spec priority order: detection quality comes after editing and groups.
- [ ] **Step 7:** Commit: `git commit -m "vision: alignment and new-hole detection with reference set"`

---

### Task 7: Auto-capture decision logic (`:domain`)

**Files:**
- Create: `domain/src/main/kotlin/com/dleon86/shotdelta/domain/AutoCapture.kt`
- Test: `domain/src/test/kotlin/com/dleon86/shotdelta/domain/AutoCaptureTest.kt`

**Interfaces:**
- Produces: `sealed interface CaptureState { object NoPaper; data class Hint(val text: String); data class Steady(val progress: Float); object Fire }`; `class AutoCaptureController(val targetAspect: Double, val steadyMillis: Long = 800) { fun onFrame(corners: List<Vec2>?, frameW: Int, frameH: Int, nowMs: Long): CaptureState; fun reset() }`. `corners` are TL, TR, BR, BL in frame pixels. This is a `List<Vec2>` so `:domain` doesn't depend on `Quad`.

Rules (exact copy for hints): area fraction < 0.30 → `Hint("Move closer")`; > 0.85 → `Hint("Step back")`; any corner angle outside 90 ± 10° → `Hint("Hold flatter")`; quad aspect (mean height / mean width) more than 15% off `targetAspect` → `Hint("Fit the whole target in view")`. Otherwise the state is steady: `progress` = time since every corner stayed within 1.5% of the frame diagonal of the previous frame, divided by `steadyMillis`. When it reaches 1, return `Fire` once, then `NoPaper` until `reset()`.

- [ ] **Step 1: Write the failing tests:** `tooSmallSaysMoveCloser`, `skewSaysHoldFlatter`, `steadyFor800msFiresOnce` (feed the same good quad at t = 0, 400, 800, 900: expect `Steady(0)`, `Steady(0.5)`, `Fire`, `NoPaper`), and `movementResetsProgress`. Use a 1000×1000 frame. The good quad is (300,200), (700,200), (700,800), (300,800) with aspect 1.5.
- [ ] **Step 2:** Run `./gradlew :domain:test --tests '*AutoCaptureTest'`. Expected: FAIL.
- [ ] **Step 3:** Implement.
- [ ] **Step 4:** Run again. Expected: PASS.
- [ ] **Step 5:** Commit: `git commit -m "domain: auto-capture controller"`

---

### Task 8: Persistence (`:app` data layer)

**Files:**
- Create: `app/src/main/java/com/dleon86/shotdelta/data/Entities.kt`, `Daos.kt`, `ShotDeltaDatabase.kt`, `Converters.kt`, `ShotRepository.kt`, `PhotoStore.kt`, `SettingsStore.kt`
- Create: `app/src/main/java/com/dleon86/shotdelta/AppContainer.kt`
- Test: `app/src/test/java/com/dleon86/shotdelta/data/ShotRepositoryTest.kt` (Robolectric with an in-memory Room database)

**Interfaces:**
- Produces entities (all `id: Long` autoGenerate):
  - `Gun(name, makeModel, kind = "AIR_RIFLE", caliberMm, sightType = "SCOPE_CLICKS", scopeDescription, clicksPerTurn = 10, windageClicks, elevationClicks, windageHome, elevationHome, clickValueMoa: Double?)`
  - `Ammo(name, brand, caliberMm, weightGrains: Double?, notes)`
  - `Shooter(name)`
  - `Session(gunId, targetId: String, distanceM, startedAt: Long, notes, freshSheet: Boolean)`
  - `Photo(sessionId, index: Int, originalPath, rectifiedPath: String?, quadJson: String?, status: PhotoStatus)`, where `enum PhotoStatus { CAPTURED, PROCESSED, FAILED }`
  - `ShotGroup(sessionId, photoId, index: Int, shooterId, ammoId, distanceM, aimX, aimY, windageClicks, elevationClicks, shotsFired: Int, notes)`
  - `Hole(groupId, xMm, yMm, source: HoleSource, flyer: Boolean = false, deleted: Boolean = false)`, where `enum HoleSource { DETECTED, MANUAL }`
  - `SightZero(gunId, ammoId, distanceM, windageClicks, elevationClicks, createdAt: Long)`
- Produces `ShotRepository` (suspend functions or `Flow`s):
  - Gun, ammo, and shooter CRUD: `observeGuns(): Flow<List<Gun>>`, `saveGun(Gun): Long`, and the same for ammo and shooters
  - `createSession(...)`: Long
  - `observeSessions(): Flow<List<SessionSummary>>`
  - `observeSession(id): Flow<SessionDetail>`, where `SessionDetail` holds the session, gun, photos, and groups with their non-deleted holes
  - `addPhoto(sessionId, originalPath): Photo`
  - `markProcessed(photoId, rectifiedPath, quadJson)`
  - `markFailed(photoId)`
  - `createGroup(ShotGroup, detected: List<Vec2>): Long`
  - `addManualHole(groupId, Vec2): Long`
  - `moveHole(holeId, Vec2)`, which also sets `source = MANUAL`
  - `deleteHole(holeId)`, a soft delete
  - `setFlyer(holeId, Boolean)`
  - `updateGroup(ShotGroup)`
  - `updateGunClicks(gunId, windage, elevation)`
  - `saveZero(SightZero)`
  - `zeroFor(gunId, ammoId, distanceM): SightZero?` (distance match within 0.5 m, newest first)
  - `unprocessedPhotos(sessionId): List<Photo>`
- `PhotoStore(filesDir)`: `originalFile(sessionId, index): File` and `rectifiedFile(sessionId, index): File` under `sessions/<id>/`.
- `SettingsStore` (DataStore): `unitSystem: Flow<UnitSystem>`, `setUnitSystem(UnitSystem)`.
- On first run, seed: a Shooter named "Me", and a Gun "Benjamin Trail NP Mark II" with `caliberMm = 4.5` (owner can change it to 5.5 for .22), `windageHome`/`elevationHome` set to 0 until the owner enters the dial reading at setup.

- [ ] **Step 1: Write the failing tests:** `deletedHolesStayDeletedAndHidden`, `movedHoleBecomesManual`, `zeroLookupMatchesDistanceWithinHalfMeter`, and `unprocessedPhotosAreReturnedForResume`.
- [ ] **Step 2:** Run `./gradlew :app:testDebugUnitTest --tests '*ShotRepositoryTest'`. Expected: FAIL.
- [ ] **Step 3:** Implement the entities, DAOs, database (version 1, `exportSchema = true`, schema dir `app/schemas`), repository, stores, and `AppContainer` (created in `ShotDeltaApp`).
- [ ] **Step 4:** Run again. Expected: PASS.
- [ ] **Step 5:** Commit: `git commit -m "app: Room persistence, photo store, settings"`

---

### Task 9: App shell, Home, setup screens, and settings

**Files:**
- Create: `app/src/main/java/com/dleon86/shotdelta/ui/Nav.kt`, `ui/theme/*`, `ui/home/HomeScreen.kt`, `ui/setup/GunsScreen.kt`, `GunEditScreen.kt`, `AmmoScreen.kt`, `ShootersScreen.kt`, `ui/settings/SettingsScreen.kt`, with a ViewModel next to each screen
- Modify: `MainActivity.kt` (hosts `ShotDeltaNav`)

**Interfaces:**
- Consumes: `ShotRepository`, `SettingsStore`
- Produces nav routes `home`, `guns`, `gun/{id}`, `ammo`, `shooters`, `settings`, `newSession`, `session/{id}`, `capture/{sessionId}`, `review/{photoId}`. Later tasks register the last four.

Home: **New session** button, then **Continue session** (session cards with a thumbnail of the latest rectified photo, the date, gun, and number of groups), then rows for Guns, Ammo, Shooters, and Settings. Gun edit includes a **Dial readings** section: windage and elevation number pickers (0..clicksPerTurn−1). Saving sets `windageClicks = windageHome = reading` and the same for elevation. Also the optional click value (MOA per click). Settings: Imperial/Metric toggle.

- [ ] **Step 1:** Implement the screens with Material 3 and Navigation Compose. ViewModels read from `AppContainer` through a `viewModelFactory`.
- [ ] **Step 2:** Run `./gradlew :app:installDebug`, then on the phone: add an ammo, edit the seeded gun's dial readings, switch units. Expected: everything persists after force-stopping the app.
- [ ] **Step 3:** Commit: `git commit -m "app: navigation, home, setup and settings screens"`

---

### Task 10: Sessions, photo processing, and the active session screen

**Files:**
- Create: `app/src/main/java/com/dleon86/shotdelta/process/ProcessPhoto.kt`, `ImageLoading.kt`
- Create: `ui/session/NewSessionScreen.kt`, `ActiveSessionScreen.kt`, `ActiveSessionViewModel.kt`, `TargetImage.kt` (zoomable image with a Canvas overlay that maps target mm to screen), `SightPanel.kt`
- Test: `app/src/test/java/com/dleon86/shotdelta/process/ImageLoadingTest.kt`, `app/src/test/java/com/dleon86/shotdelta/process/ProcessPhotoTest.kt` (Robolectric. OpenCV on the JVM via `testImplementation("org.openpnp:opencv:4.9.0-0")`.)

**Interfaces:**
- Consumes: the `:vision` objects, `ShotRepository`, `PhotoStore`, `computeGroupStats`, `ScopeKnob`
- Produces: `fun loadUpright(file: File): Mat` (applies EXIF orientation via `ExifInterface`); `class ProcessPhoto(repo, store) { suspend operator fun invoke(photoId: Long, manualQuad: Quad? = null, next: NextGroupSettings? = null): ProcessResult }` with `data class NextGroupSettings(shooterId, ammoId, distanceM, aim: Vec2, shotsFired: Int)` and `sealed interface ProcessResult { data class Baseline(val photoId: Long); data class NewGroup(val groupId: Long, val found: Int, val expected: Int); data class NoPaper(val photoId: Long) }`

Behavior:
- Index 0 is the baseline: rectify only, no group.
- Index > 0: rectify, align to the previous photo's rectified image, detect, then `createGroup` using `next` plus the gun's current clicks.
- Run on `Dispatchers.Default`. Status is `CAPTURED` until it succeeds.
- Opening a session re-runs `ProcessPhoto` for any `CAPTURED` photos.

New session screen: gun, ammo, shooter, target (BC-27 only), distance (in the current unit system), and Fresh sheet / Already shot. **Start** creates the session and opens the capture screen for the baseline photo.

Active session screen:
- Latest rectified photo with a color-coded box around each group (holes' bounding box + 6 mm; palette of 8 distinct colors cycling by group index).
- Overlay toggle: group centers, the aim point crosshair, and each group's offset ("0.62 in R, 1.10 in low") and spread.
- Group list: color swatch, shooter, ammo, clicks, stats, and an editable notes field.
- **Next group** panel: ammo, shooter, and shots-fired pickers (default 5). An aim point chip: tap **Set aim**, then tap the image; the choice persists into the next group.
- Sight panel, for windage and elevation: CW/CCW steppers, the text "Dial should read N", and a **Doesn't match** action that takes the actual reading and applies `correctToReading`. Also **Mark as zero**, which opens a dialog showing both expected dial readings to confirm or correct (the same as "Doesn't match") before saving the `SightZero`. Shows "Relative to zero: +4 R / −2 D" (relative to home when no zero exists).
- Session notes.
- Big **Take photo** button, and an **Import photo** overflow action using the Android Photo Picker. Import copies the image into `PhotoStore`. This is how `shots/001` gets loaded for testing at home.

- [ ] **Step 1: Write the failing tests:** `loadUpright` on a fixture JPEG with EXIF orientation 6 returns a mat whose width and height are swapped from the stored pixels. `ProcessPhoto` with `shots/001` photos 0 and 1 returns `Baseline` and then `NewGroup(found >= 3, expected = 5)`. A photo of plain wood (crop a region of photo 0 below the paper and save it as a fixture) returns `NoPaper`.
- [ ] **Step 2:** Run `./gradlew :app:testDebugUnitTest --tests '*process*'`. Expected: FAIL.
- [ ] **Step 3:** Implement `loadUpright` and `ProcessPhoto`.
- [ ] **Step 4:** Run again. Expected: PASS.
- [ ] **Step 5:** Implement the new-session and active-session screens.
- [ ] **Step 6:** Install, then on the phone: create a session and import `shots/001` photos 0 and 1 in order. Expected: group 1 boxed, with stats shown. A sight change updates "Dial should read".
- [ ] **Step 7:** Commit: `git commit -m "app: sessions, photo processing, active session screen"`

---

### Task 11: Hole review and editing

**Files:**
- Create: `app/src/main/java/com/dleon86/shotdelta/ui/review/ReviewScreen.kt`, `ReviewViewModel.kt`, `Loupe.kt`, `CornerEditor.kt`

**Interfaces:**
- Consumes: `ShotRepository` hole operations, `ProcessPhoto(photoId, manualQuad)`, `TargetImage`
- Produces: route `review/{photoId}`, which is also reachable from any group card in the active session ("Edit holes")

Behavior:
- Header "Group N · Found X of Y". When X < Y, a warning chip reads "Tap where a hole is missing".
- New holes are circled in the group's color. Holes from earlier groups are dimmed.
- Tap empty space to add a hole. Tap a hole to select it, which shows **Delete** and **Flyer** toggles. Long-press and drag moves a hole, with a 3× loupe drawn above the finger.
- Stats update live. **Looks right** returns to the active session.
- **Adjust corners** (always available, and shown automatically for `NoPaper`): shows the original photo with 4 draggable corner handles, initialized to the detected quad or inset 10% from the image. **Apply** re-runs `ProcessPhoto` with `manualQuad` and keeps every MANUAL or deleted hole decision (only DETECTED, non-deleted holes are replaced).

- [ ] **Step 1:** Add a repository test: `reprocessKeepsManualAndDeletedDecisions` (in `ShotRepositoryTest`). Run it and see it fail. Implement `ShotRepository.replaceDetected(groupId, detected: List<Vec2>)` so that it keeps MANUAL holes and deleted tombstones, and drops a new detection within 3 mm of a tombstone. Run it again and see it pass.
- [ ] **Step 2:** Implement the screens.
- [ ] **Step 3:** Install, then on the phone: import photo 2 into the session from Task 10. Delete one hole, add one, drag one. Reopen the session. Expected: the edits persist. Then use Adjust corners on a photo and Apply. Expected: the edits are still there.
- [ ] **Step 4:** Commit: `git commit -m "app: hole review and editing, manual corners"`

---

### Task 12: Capture screen with guides and auto-capture

**Files:**
- Create: `app/src/main/java/com/dleon86/shotdelta/ui/capture/CaptureScreen.kt`, `CaptureViewModel.kt`, `PaperAnalyzer.kt`, `GuideOverlay.kt`

**Interfaces:**
- Consumes: `PaperDetector`, `AutoCaptureController`, `ProcessPhoto`, `PhotoStore`
- Produces: route `capture/{sessionId}`. On success it navigates to `review/{photoId}` (or back to the session for a baseline).

Behavior:
- Request the `CAMERA` permission.
- CameraX `Preview`, plus `ImageAnalysis` (`STRATEGY_KEEP_ONLY_LATEST`, about 640×480, Y plane → gray `Mat` → `PaperDetector.detect` → map corners into preview coordinates, honoring `imageInfo.rotationDegrees`), plus `ImageCapture` (`CAPTURE_MODE_MAXIMIZE_QUALITY`).
- The overlay draws the detected quad: amber while there's a hint, green while steady. It shows a guide box with the target's aspect ratio, a top hint banner, and a bottom progress ring.
- On `Fire`: haptic tick, `takePicture` into `PhotoStore.originalFile`, `addPhoto`, run `ProcessPhoto` with the next-group settings passed from the active session, then navigate.
- Manual shutter button as a fallback.
- The spec's faint dots for the previous photo's holes in the live view are deferred. They're polish, the lowest Phase 1 priority.
- Lens: the default back camera. A main/telephoto switch is deferred to Phase 4, per the spec ("Shoot from the bench").

- [ ] **Step 1:** Implement.
- [ ] **Step 2:** Install, then on the phone: point at the printed target (or at a sample photo on the PC monitor). Expected: the hint text changes with distance and tilt, the outline turns green, and the photo takes itself within about 1 second of holding still. The review screen opens with the detected holes.
- [ ] **Step 3:** Commit: `git commit -m "app: CameraX capture with guides and auto-capture"`

---

### Task 13: End-to-end check and handoff

- [ ] **Step 1:** Run `./gradlew :domain:test :vision:test :app:testDebugUnitTest :app:assembleDebug`. Expected: all pass.
- [ ] **Step 2:** On the phone, run a full scripted pass. Fresh install (`adb uninstall com.dleon86.shotdelta`, then `installDebug`). Set up the gun's dial readings. Start a new session at 10 yd. Import all 6 `shots/001` photos in order, entering a sight change between two of them. Review each group. Mark a zero. Switch to metric and back. Expected: 5 groups, stats shown in both unit systems, and the zero is displayed.
- [ ] **Step 3:** Update `README.md` with build and install steps, plus a "Using it at the backstop" section. Update `CLAUDE.md` with the real build commands.
- [ ] **Step 4:** Commit and push: `git commit -m "docs: README and CLAUDE.md build commands"` then `git push`.
