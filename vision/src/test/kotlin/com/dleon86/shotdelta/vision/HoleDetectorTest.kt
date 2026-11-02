package com.dleon86.shotdelta.vision

import com.dleon86.shotdelta.domain.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc

class HoleDetectorTest {
    data class RefPair(val from: Int, val to: Int, val holes: List<Vec2>)
    data class Match(val matched: Int, val falsePositives: Int, val reference: Int)

    /** Minimal parser for the reference files' fixed shape (avoids a JSON dependency). */
    private fun reference(name: String = "shots001_reference.json"): List<RefPair> {
        val text = javaClass.getResource("/$name")!!.readText()
        val pairRe = Regex("""\{"from":\s*(\d+),\s*"to":\s*(\d+),\s*"holes":\s*\[(.*?)]}""")
        val ptRe = Regex("""\[([\d.]+),\s*([\d.]+)]""")
        return pairRe.findAll(text).map { m ->
            RefPair(
                m.groupValues[1].toInt(), m.groupValues[2].toInt(),
                ptRe.findAll(m.groupValues[3]).map { Vec2(it.groupValues[1].toDouble(), it.groupValues[2].toDouble()) }.toList(),
            )
        }.toList()
    }

    /** Greedy one-to-one matching within [toleranceMm]. */
    private fun matchWithin(found: List<Vec2>, ref: List<Vec2>, toleranceMm: Double): Match {
        val unused = ref.toMutableList()
        var matched = 0
        for (f in found) {
            val best = unused.minByOrNull { (it - f).length() } ?: break
            if ((best - f).length() <= toleranceMm) { matched++; unused.remove(best) }
        }
        return Match(matched, found.size - matched, ref.size)
    }

    @Test fun referenceFileHasAllPairs() {
        assertEquals(5, reference().size)
    }

    @Test fun findsMostNewHoles() {
        val chain = Pipeline.alignedChain
        val results = reference().map { p ->
            val found = HoleDetector.detectNew(chain[p.from], chain[p.to], expected = 5, caliberMm = 4.5)
            val dbg = chain[p.to].clone()
            p.holes.forEach { Imgproc.circle(dbg, Rectifier.mmToPx(it).toPoint(), 14, Scalar(0.0, 255.0, 0.0), 2) }
            found.forEach { Imgproc.circle(dbg, Rectifier.mmToPx(it.centerMm).toPoint(), 20, Scalar(0.0, 255.0, 255.0), 2) }
            TestImages.writeDebug("holes_${p.from}_${p.to}.jpg", dbg)
            matchWithin(found.map { it.centerMm }, p.holes, toleranceMm = 2.54)
        }
        println("Hole detection per pair: $results")
        // Measured baseline: 18 of 24 with the first detector (Lab distance); 21 of 24 since it looks
        // for darkening plus blue turning brown (2026-10-31). At most 2 false detections per pair.
        // Raise these as detection improves; never lower them silently.
        assertTrue("$results", results.sumOf { it.matched } >= 21)
        assertTrue("$results", results.all { it.falsePositives <= 2 })
    }

    /**
     * Session 002 (19 yd, 6 groups of 5), shot after the first build. Its images are the app's own
     * aligned photos, so this measures the detector alone, against the owner's hand-checked holes.
     */
    @Test fun findsNewHolesInSession002() {
        val dir = java.io.File(System.getProperty("shots002Dir")!!)
        val images = (0..6).map { org.opencv.imgcodecs.Imgcodecs.imread(java.io.File(dir, "aligned_$it.jpg").absolutePath) }
        val results = reference("shots002_reference.json").map { p ->
            val found = HoleDetector.detectNew(images[p.from], images[p.to], expected = 5, caliberMm = 4.5)
            val dbg = images[p.to].clone()
            p.holes.forEach { Imgproc.circle(dbg, Rectifier.mmToPx(it).toPoint(), 14, Scalar(0.0, 255.0, 0.0), 2) }
            found.forEach { Imgproc.circle(dbg, Rectifier.mmToPx(it.centerMm).toPoint(), 20, Scalar(0.0, 255.0, 255.0), 2) }
            TestImages.writeDebug("s002_holes_${p.from}_${p.to}.jpg", dbg)
            matchWithin(found.map { it.centerMm }, p.holes, toleranceMm = 2.54)
        }
        println("Session 002 hole detection per pair: $results")
        // Measured baseline: 14 of 30 with the first detector, 25 of 30 with Lab color change, 26 of 30
        // once the edge margin stopped edge noise taking a shot-count slot.
        assertTrue("$results", results.sumOf { it.matched } >= 26)
        assertTrue("$results", results.all { it.falsePositives <= 2 })
    }

    /**
     * The same session two days later, in warmer light. The old paper detection cut the top of the
     * sheet off these photos, so alignment smeared their top edge, and the pins and hanging hole
     * showed up as "holes" that pushed real ones out of the top 5.
     */
    @Test fun ignoresPinsHangingHoleAndSmearAtTheTopEdge() {
        val dir = java.io.File(System.getProperty("shots002Dir")!!)
        val images = (6..10).associateWith { org.opencv.imgcodecs.Imgcodecs.imread(java.io.File(dir, "aligned_$it.jpg").absolutePath) }
        val found = reference("shots002_day2_reference.json").map { p ->
            p to HoleDetector.detectNew(images[p.from]!!, images[p.to]!!, expected = 5, caliberMm = 4.5).map { it.centerMm }
        }
        val results = found.map { (p, holes) -> matchWithin(holes, p.holes, toleranceMm = 2.54) }
        println("Session 002 day 2 hole detection per pair: $results")
        assertEquals("near the top edge", emptyList<Vec2>(), found.flatMap { it.second }.filter { it.y < 20.0 })
        // Measured baseline: 12 of 20 before the edge margin, 15 of 20 with it.
        assertTrue("$results", results.sumOf { it.matched } >= 15)
    }

    @Test fun identicalImagesHaveNoNewHoles() {
        val img = Pipeline.alignedChain[0]
        assertEquals(emptyList<HoleCandidate>(), HoleDetector.detectNew(img, img, expected = 5, caliberMm = 4.5))
    }
}
