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

    /** Minimal parser for the reference file's fixed shape (avoids a JSON dependency). */
    private fun reference(): List<RefPair> {
        val text = javaClass.getResource("/shots001_reference.json")!!.readText()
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
        // Measured baseline (2026-10-31): 18 of 24 reference holes within 0.1", at most 2 false
        // detections per pair. Misses are faint tears on dark blue; false hits are old holes whose
        // torn edges grew. The review screen covers both. Raise these as detection improves.
        assertTrue("$results", results.sumOf { it.matched } >= 18)
        assertTrue("$results", results.all { it.falsePositives <= 2 })
    }

    @Test fun identicalImagesHaveNoNewHoles() {
        val img = Pipeline.alignedChain[0]
        assertEquals(emptyList<HoleCandidate>(), HoleDetector.detectNew(img, img, expected = 5, caliberMm = 4.5))
    }
}
