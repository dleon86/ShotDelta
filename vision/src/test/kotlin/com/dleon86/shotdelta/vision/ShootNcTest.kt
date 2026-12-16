package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgcodecs.Imgcodecs
import org.opencv.imgproc.Imgproc
import java.io.File

/**
 * Real photos of a Shoot-N-C (shots/003): `scope_1..7` through a spotting scope at 41 yd, with the
 * lens switching between ultrawide and main; 1-5 at 75x, then the same sheet at 25x and 50x.
 * `closeup_*` and `new_*` are clean sheets, the latter once with each of the phone's lenses.
 */
class ShootNcTest {
    init { TestImages }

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

    /** Each scope photo straightened and lined up with the one before, as the app does it. */
    private val aligned: List<Mat> by lazy {
        val flat = (1..7).map { i -> load("scope_$i").let { Rectifier.rectify(it, ShootNcFinder.find(it)!!, Targets.SHOOT_N_C_12) } }
        flat.drop(1).runningFold(flat[0]) { previous, next -> FeatureAligner.align(previous, next)!! }
    }

    private fun reference(): Map<Pair<Int, Int>, List<Vec2>> {
        val text = javaClass.getResource("/shots003_reference.json")!!.readText()
        return Regex("""\{"from":\s*(\d+),\s*"to":\s*(\d+),\s*"holes":\s*\[(.*?)]}""").findAll(text).associate { m ->
            (m.groupValues[1].toInt() to m.groupValues[2].toInt()) to
                Regex("""\[([\d.]+),\s*([\d.]+)]""").findAll(m.groupValues[3]).map { Vec2(it.groupValues[1].toDouble(), it.groupValues[2].toDouble()) }.toList()
        }
    }

    @Test fun marksEveryNewHaloAndNothingElse() {
        var found = 0
        val extras = mutableListOf<String>()
        val errors = mutableListOf<Double>()
        for ((pair, holes) in reference()) {
            val (from, to) = pair
            val hits = HaloDetector.detectNew(aligned[from - 1], aligned[to - 1]).map { it.centerMm }.toMutableList()
            val picture = aligned[to - 1].clone()
            hits.forEach { Imgproc.circle(picture, Rectifier.mmToPx(it).toPoint(), 8, Scalar(255.0, 0.0, 255.0), 2) }
            TestImages.writeDebug("halos_${from}_$to.jpg", picture)
            for (hole in holes) {
                val hit = hits.minByOrNull { (it - hole).length() }?.takeIf { (it - hole).length() < 8.0 } ?: continue
                found++
                errors += (hit - hole).length()
                hits -= hit
            }
            extras += hits.map { "$from-$to at (%.0f, %.0f)".format(it.x, it.y) }
        }
        println("Halos: $found of ${reference().values.sumOf { it.size }}, extra: $extras, off by mm: ${errors.map { "%.1f".format(it) }}")
        // Measured 2026-12-15 on the photos the detector was tuned on. Never lower silently.
        // 5-6 and 6-7 only change the scope's zoom, so anything found there is false.
        assertEquals(14, found)
        assertEquals(emptyList<String>(), extras)
        assertTrue("$errors", errors.sorted()[errors.size / 2] < 1.5)
        assertTrue("$errors", errors.count { it > 2.54 } <= 1)
    }

    /** A new sheet has no halos to match on, only print. Different lenses and light must not look like hits. */
    @Test fun linesUpCleanSheetsWithoutInventingHits() {
        fun flat(name: String) = load(name).let { Rectifier.rectify(it, ShootNcFinder.find(it)!!, Targets.SHOOT_N_C_12) }
        val pairs = listOf("new_main_1" to "new_ultrawide", "new_ultrawide" to "new_main_1", "new_main_1" to "new_telephoto", "closeup_1" to "closeup_2", "closeup_2" to "closeup_1")
        val results = pairs.map { (a, b) ->
            val before = flat(a)
            val after = FeatureAligner.align(before, flat(b))
            TestImages.writeDebug("clean_${a}_$b.jpg", after ?: before)
            "$a-$b" to after?.let { HaloDetector.detectNew(before, it).size }
        }
        println("Clean sheets, false hits: $results")
        assertTrue("$results", results.all { it.second == 0 })
    }

    @Test fun refusesToLineUpPhotosThatDoNotMatch() {
        val noise = Mat(aligned[0].size(), aligned[0].type())
        org.opencv.core.Core.randu(noise, 0.0, 255.0)
        assertNull(FeatureAligner.align(aligned[0], noise))
        val blank = Mat(aligned[0].size(), aligned[0].type(), Scalar(20.0, 20.0, 20.0))
        assertNull(FeatureAligner.align(aligned[0], blank))
    }
}
