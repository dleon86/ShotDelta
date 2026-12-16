package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File

/**
 * Real photos of a Shoot-N-C (shots/003): `scope_1..7` through a spotting scope at 41 yd, with the
 * lens switching between ultrawide and main; 1-5 at 75x, then the same sheet at 25x and 50x.
 * The yard session (shots/004) was shot from the app at 25x to 75x.
 * `closeup_*` and `new_*` are clean sheets, the latter once with each of the phone's lenses.
 */
class ShootNcTest {
    init { TestImages.debugDir } // loads OpenCV

    private val photos = File(System.getProperty("shots003Dir")!!).listFiles { f -> f.extension == "jpg" }!!.sortedBy { it.name }
    private fun load(name: String): Mat = Imgcodecs.imread(photos.first { it.nameWithoutExtension == name }.absolutePath)

    /** Corners checked by eye on the outlines drawn over each photo; they follow the paper to a few pixels. */
    private val corners = mapOf(
        "closeup_1" to listOf(128, 325, 1259, 318, 1248, 1412, 176, 1440),
        "closeup_2" to listOf(519, 679, 883, 667, 879, 1025, 528, 1031),
        "new_main_1" to listOf(278, 474, 1196, 473, 1175, 1381, 285, 1368),
        "new_ultrawide" to listOf(310, 534, 1165, 530, 1142, 1384, 312, 1361),
        "scope_1" to listOf(280, 557, 1068, 471, 1147, 1248, 365, 1343),
        "scope_2" to listOf(365, 572, 1071, 527, 1110, 1220, 413, 1275),
        "scope_3" to listOf(364, 535, 1093, 501, 1106, 1214, 402, 1256),
        "scope_4" to listOf(225, 603, 1005, 562, 1049, 1317, 268, 1390),
        "scope_5" to listOf(328, 657, 1032, 635, 1059, 1328, 342, 1370),
        "scope_6" to listOf(633, 905, 883, 892, 883, 1143, 639, 1157),
        "scope_7" to listOf(504, 811, 998, 787, 1015, 1303, 520, 1327),
    ).mapValues { (_, n) -> Quad.fromCorners(n.map { it.toDouble() }.chunked(2).map { Vec2(it[0], it[1]) }) }

    @Test fun findsTheSheetInEveryPhoto() {
        photos.forEach { f ->
            val photo = Imgcodecs.imread(f.absolutePath)
            val q = ShootNcFinder.find(photo)
            assertNotNull("no sheet in ${f.name}", q)
            TestImages.writeDebug("shootnc_${f.name}", TestImages.drawQuad(photo, q!!))
            corners[f.nameWithoutExtension]?.let { assertQuadNear(it, q, tolerancePx = 25.0) }
        }
    }

    /** Live frames are 640x480, so the sheet at 25x is only about 85 px wide. */
    @Test fun findsTheSheetInCameraSizedFrames() {
        val missed = photos.filter { f ->
            val photo = Imgcodecs.imread(f.absolutePath)
            val frame = Mat()
            Imgproc.resize(photo, frame, Size(480.0, 640.0), 0.0, 0.0, Imgproc.INTER_AREA)
            val q = ShootNcFinder.find(frame)?.scaled(photo.width() / 480.0)
            val expected = corners[f.nameWithoutExtension] ?: return@filter q == null
            q == null || expected.corners().zip(q.corners()).any { (a, b) -> (a - b).length() > 40.0 }
        }.map { it.name }
        println("Shoot-N-C missed in live-sized frames: $missed")
        assertEquals(emptyList<String>(), missed)
    }

    @Test fun findsNothingWhenThereIsNoShootNc() {
        TestImages.all().forEach { (name, bgr) -> assertNull("BC-27 $name", ShootNcFinder.find(bgr)) }
        // The yard and the scope view with the sheet painted over in wood brown.
        for (name in listOf("closeup_2", "scope_5", "scope_6")) {
            val photo = load(name)
            val c = corners.getValue(name).corners()
            val middle = c.reduce(Vec2::plus) * 0.25
            val cover = MatOfPoint(*c.map { (middle + (it - middle) * 1.08).toPoint() }.toTypedArray())
            Imgproc.fillConvexPoly(photo, cover, Scalar(95.0, 130.0, 165.0))
            assertNull("$name without its sheet", ShootNcFinder.find(photo))
            assertNull("$name without its sheet, with a hint", ShootNcFinder.find(photo, hint = corners.getValue(name)))
        }
    }

    /** A photo straightened and lined up with the one before it, as the app does it. */
    private class Step(val picture: Mat, private val toPicture: List<Mat>, val linedUp: Boolean) {
        /** Where a spot in the original photo ends up, in mm on the sheet. */
        fun toMm(photoPx: Vec2): Vec2 {
            val p = MatOfPoint2f(photoPx.toPoint())
            toPicture.forEach { Core.perspectiveTransform(p, p, it) }
            return p.toArray()[0].let { Rectifier.pxToMm(Vec2(it.x, it.y)) }
        }
    }

    private fun lineUp(photos: List<Mat>): List<Step> {
        val steps = mutableListOf<Step>()
        for (photo in photos) {
            val quad = ShootNcFinder.find(photo, hint = null)!!
            val flat = Rectifier.rectify(photo, quad, Targets.SHOOT_N_C_12)
            val straighten = Imgproc.getPerspectiveTransform(
                MatOfPoint2f(*quad.corners().map { it.toPoint() }.toTypedArray()),
                MatOfPoint2f(*Quad(Vec2(0.0, 0.0), Vec2(flat.width() - 1.0, 0.0), Vec2(flat.width() - 1.0, flat.height() - 1.0), Vec2(0.0, flat.height() - 1.0))
                    .corners().map { it.toPoint() }.toTypedArray()),
            )
            val before = steps.lastOrNull()?.picture
            val linedUp = before?.let { FeatureAligner.align(it, flat) }
            // Like the app: a photo that can't be lined up is kept as it is.
            steps += if (linedUp == null) Step(flat, listOf(straighten), linedUp = before == null)
            else Step(linedUp, listOf(straighten, FeatureAligner.correction(before, flat)!!), linedUp = true)
        }
        return steps
    }

    private val scope: List<Step> by lazy { lineUp((1..7).map { load("scope_$it") }) }

    private val yardPhotos = File(System.getProperty("shots004Dir")!!).listFiles { f -> f.extension == "jpg" }!!.sortedBy { it.name }
        .map { Imgcodecs.imread(it.absolutePath) }
    private val yard: List<Step> by lazy { lineUp(yardPhotos) }

    private class Marked(val from: Int, val to: Int, val holes: List<Vec2>, val offBlack: List<Vec2>)

    private fun reference(name: String): List<Marked> {
        val text = javaClass.getResource("/$name")!!.readText()
        fun points(list: String) = Regex("""\[([\d.]+),\s*([\d.]+)]""").findAll(list).map { Vec2(it.groupValues[1].toDouble(), it.groupValues[2].toDouble()) }.toList()
        return Regex("""\{"from":\s*(\d+),\s*"to":\s*(\d+),\s*"holes":\s*(\[.*?])(?:,\s*"offBlack":\s*(\[.*?]))?}""").findAll(text).map { m ->
            Marked(m.groupValues[1].toInt(), m.groupValues[2].toInt(), points(m.groupValues[3]), points(m.groupValues[4]))
        }.toList()
    }

    private class Score(val expected: Int, val errors: List<Double>, val extras: List<String>)

    /** Runs the app's own hit search on each pair, with [planned] shots, against the marked hits. */
    private fun score(name: String, steps: List<Step>, marks: List<Marked>, planned: (Marked) -> Int): Score {
        val extras = mutableListOf<String>()
        val errors = mutableListOf<Double>()
        for (m in marks) {
            val now = steps[m.to - 1]
            // The app looks for no hits in a photo that can't be lined up.
            val hits = if (!now.linedUp) mutableListOf() else visionFor(Targets.SHOOT_N_C_12).findNewHits(steps[m.from - 1].picture, now.picture, planned(m), 4.5).map { it.centerMm }.toMutableList()
            val picture = now.picture.clone()
            hits.forEach { Imgproc.circle(picture, Rectifier.mmToPx(it).toPoint(), 8, Scalar(255.0, 0.0, 255.0), 2) }
            for (mark in (m.holes + m.offBlack).map { now.toMm(it) }) {
                Imgproc.drawMarker(picture, Rectifier.mmToPx(mark).toPoint(), Scalar(255.0, 255.0, 255.0))
                val hit = hits.minByOrNull { (it - mark).length() }?.takeIf { (it - mark).length() < 8.0 } ?: continue
                errors += (hit - mark).length()
                hits -= hit
            }
            TestImages.writeDebug("hits_${name}_${m.from}_${m.to}.jpg", picture)
            extras += hits.map { "${m.from}-${m.to} at (%.0f, %.0f)".format(it.x, it.y) }
        }
        val expected = marks.sumOf { it.holes.size + it.offBlack.size }
        println("$name: lined up ${steps.map { it.linedUp }}, ${errors.size} of $expected, extra: $extras, off by mm: ${errors.map { "%.1f".format(it) }}")
        return Score(expected, errors, extras)
    }

    // Measured on the photos the detector was tuned on. Never lower silently.
    // 5-6 and 6-7 only change the scope's zoom, so anything found there is false.
    @Test fun marksEveryNewHaloAndNothingElse() {
        val marks = reference("shots003_reference.json")
        for (extraShots in listOf(0, 5)) { // shots that missed the sheet must not be made up for
            val s = score("scope", scope, marks) { it.holes.size + extraShots }
            assertEquals(14, s.errors.size)
            assertEquals(emptyList<String>(), s.extras)
            assertTrue("${s.errors}", s.errors.sorted()[7] < 1.0)
            assertTrue("${s.errors}", s.errors.count { it > 2.54 } <= 1)
        }
    }

    /** The first yard session (shots/004): three lenses on a blank sheet, one photo shaken, then five shots. */
    @Test fun findsAllFiveYardShotsIncludingTheCoverDot() {
        val s = score("yard", yard, reference("shots004_reference.json")) { 5 }
        assertEquals(5, s.errors.size)
        assertEquals(emptyList<String>(), s.extras)
        assertTrue("${s.errors}", s.errors.max() < 2.54)
    }

    /** Photo 3 is shaken. Bending later photos to match it used to leave their rings wavy by 1.7 mm. */
    @Test fun ringsStayRoundAfterAShakenPhoto() {
        val wobble = yard.drop(3).map { ringWobbleMm(it.picture) }
        println("Ring wobble, mm: $wobble")
        assertTrue("$wobble", wobble.all { it < 0.6 })
    }

    /** How far the outer ring strays from an oval, at worst. */
    private fun ringWobbleMm(picture: Mat): Double {
        val n = 72
        val c = Targets.SHOOT_N_C_12.aimPoint
        val radii = (0 until n).map { i ->
            val a = 2 * Math.PI * i / n
            fun redness(r: Double): Double {
                val p = picture.get(((c.y + r * Math.sin(a)) * PX_PER_MM).toInt(), ((c.x + r * Math.cos(a)) * PX_PER_MM).toInt())
                return p[2] - maxOf(p[0], p[1])
            }
            (0..220).map { 74 + it * 0.1 }.maxByOrNull { r -> (-5..5).sumOf { redness(r + it * 0.1) } }!!
        }
        // Take out the average, the center's offset and any oval shape: what's left is waviness.
        fun smooth(i: Int): Double = radii.average() + (1..2).sumOf { k ->
            val cos = radii.withIndex().sumOf { (j, r) -> r * Math.cos(2 * Math.PI * k * j / n) } * 2 / n
            val sin = radii.withIndex().sumOf { (j, r) -> r * Math.sin(2 * Math.PI * k * j / n) } * 2 / n
            cos * Math.cos(2 * Math.PI * k * i / n) + sin * Math.sin(2 * Math.PI * k * i / n)
        }
        return radii.indices.maxOf { Math.abs(radii[it] - smooth(it)) }
    }

    @Test fun onlyTheShakenPhotoIsBlurry() {
        fun flat(photo: Mat) = Rectifier.rectify(photo, ShootNcFinder.find(photo)!!, Targets.SHOOT_N_C_12)
        val all = photos.associate { it.name to Imgcodecs.imread(it.absolutePath) } + yardPhotos.mapIndexed { i, m -> "yard_${i + 1}.jpg" to m }
        val blur = all.mapValues { (_, photo) -> EdgeBlur.measureMm(flat(photo)) }
        println("Edge blur, mm: $blur")
        val vision = visionFor(Targets.SHOOT_N_C_12)
        assertEquals(listOf("yard_3.jpg"), all.filter { vision.isBlurry(flat(it.value)) }.keys.toList())
    }

    /** A new sheet has no halos to match on, only print. Different lenses and light must not look like hits. */
    @Test fun linesUpCleanSheetsWithoutInventingHits() {
        fun flat(name: String) = load(name).let { Rectifier.rectify(it, ShootNcFinder.find(it)!!, Targets.SHOOT_N_C_12) }
        val pairs = listOf("new_main_1" to "new_ultrawide", "new_ultrawide" to "new_main_1", "new_main_1" to "new_telephoto", "closeup_1" to "closeup_2", "closeup_2" to "closeup_1")
        val results = pairs.map { (a, b) ->
            val before = flat(a)
            val after = FeatureAligner.align(before, flat(b))
            TestImages.writeDebug("clean_${a}_$b.jpg", after ?: before)
            "$a-$b" to after?.let { visionFor(Targets.SHOOT_N_C_12).findNewHits(before, it, planned = 5, caliberMm = 4.5).size }
        }
        println("Clean sheets, false hits: $results")
        assertTrue("$results", results.all { it.second == 0 })
    }

    @Test fun refusesToLineUpPhotosThatDoNotMatch() {
        val noise = Mat(scope[0].picture.size(), scope[0].picture.type())
        Core.randu(noise, 0.0, 255.0)
        assertNull(FeatureAligner.align(scope[0].picture, noise))
        val blank = Mat(scope[0].picture.size(), scope[0].picture.type(), Scalar(20.0, 20.0, 20.0))
        assertNull(FeatureAligner.align(scope[0].picture, blank))
    }
}
