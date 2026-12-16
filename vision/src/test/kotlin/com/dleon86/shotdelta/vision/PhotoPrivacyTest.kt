package com.dleon86.shotdelta.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The repo is public, and phones write the place, time and device into every photo. This fails if any
 * image that git has, or would add, carries metadata. It allows a short list of harmless things
 * instead of looking for bad ones, so a kind of metadata nobody thought of fails too.
 *
 * To fix a failure, re-save the photo without metadata before committing it. Once it has been
 * committed, deleting it isn't enough: it stays in git's history.
 */
class PhotoPrivacyTest {
    private val root = File(System.getProperty("repoDir")!!)

    @Test fun noImageInTheRepoHasMetadata() {
        val images = gitFiles().filter { it.extension.lowercase() in MEDIA && it.exists() }
        assertTrue("found only ${images.size} images, so the search is broken", images.size > 30)
        val problems = images.associate { it.relativeTo(root).invariantSeparatorsPath to findMetadata(it.readBytes()) }.filterValues { it.isNotEmpty() }
        assertEquals("These images must not be committed", emptyMap<String, List<String>>(), problems)
    }

    /** Run by the pre-commit hook (tools/hooks) on the staged copies. Skipped in a normal test run. */
    @Test fun stagedImagesHaveNoMetadata() {
        val folder = System.getProperty("stagedImages")
        assumeTrue("only for the pre-commit hook", folder != null)
        val images = File(folder).walk().filter { it.isFile }.toList()
        assertEquals("not every staged image was checked", System.getProperty("stagedCount").toInt(), images.size)
        val problems = images.associate { it.relativeTo(File(folder)).invariantSeparatorsPath to findMetadata(it.readBytes()) }.filterValues { it.isNotEmpty() }
        problems.forEach { (name, found) -> println("METADATA IN $name: ${found.joinToString("; ")}") }
        assertTrue("${problems.size} staged images must not be committed", problems.isEmpty())
    }

    @Test fun catchesMetadata() {
        val clean = File(root, "shots/004/yard_1.jpg").readBytes()
        assertEquals(emptyList<String>(), findMetadata(clean))
        fun with(marker: Int, content: ByteArray) =
            clean.copyOf(2) + byteArrayOf(0xFF.toByte(), marker.toByte()) + ByteBuffer.allocate(2).putShort((content.size + 2).toShort()).array() +
                content + clean.copyOfRange(2, clean.size)

        assertEquals("rotation alone is fine", emptyList<String>(), findMetadata(with(0xE1, exif(ORIENTATION))))
        val bad = mapOf(
            "location" to with(0xE1, exif(GPS)),
            "rotation and location" to with(0xE1, exif(ORIENTATION, GPS)),
            "phone model" to with(0xE1, exif(0x0110)),
            "rotation with data hidden after it" to with(0xE1, exif(ORIENTATION) + ByteArray(40)),
            "XMP" to with(0xE1, "http://ns.adobe.com/xap/1.0/\u0000<x/>".toByteArray()),
            "comment" to with(0xFE, "taken at home".toByteArray()),
            "second picture or video after the first" to clean + clean,
            "PNG text" to png("tEXt"),
            "PNG EXIF" to png("eXIf"),
            "a format this can't check" to "....ftypheic".toByteArray(),
        )
        assertEquals("missed", emptyList<String>(), bad.filterValues { findMetadata(it).isEmpty() }.keys.toList())
        assertEquals(emptyList<String>(), findMetadata(png("IDAT")))
    }

    /** Tracked files plus new ones that aren't ignored: what a commit of everything would contain. */
    private fun gitFiles(): List<File> {
        val git = ProcessBuilder("git", "ls-files", "-co", "--exclude-standard", "-z").directory(root).start()
        val names = git.inputStream.readBytes().decodeToString().split('\u0000').filter { it.isNotEmpty() }
        assertEquals("git failed", 0, git.waitFor())
        return names.map { File(root, it) }
    }

    private fun findMetadata(file: ByteArray): List<String> = try {
        when {
            file.size > 4 && u16(file, 0) == 0xFFD8 -> inJpeg(file)
            file.size > 8 && file.decode(1, 3) == "PNG" -> inPng(file)
            file.size > 12 && file.decode(0, 4) == "RIFF" && file.decode(8, 4) == "WEBP" -> inWebp(file)
            else -> listOf("a format this test can't check")
        }
    } catch (e: IndexOutOfBoundsException) {
        listOf("damaged, so it can't be checked")
    }

    /** A JPEG is a list of labelled segments. Metadata sits in the "APP" ones (0xE0-0xEF) and in comments (0xFE). */
    private fun inJpeg(d: ByteArray): List<String> {
        val found = mutableListOf<String>()
        var i = 2
        while (true) {
            val marker = u16(d, i) and 0xFF
            if (marker == 0xD9) { // the end; phones append depth maps and video clips after it
                if (i + 2 < d.size) found += "${d.size - i - 2} bytes after the picture"
                return found
            }
            val length = u16(d, i + 2)
            val content = d.copyOfRange(i + 4, i + 2 + length)
            val name = content.decode(0, minOf(12, content.size))
            val harmless = name.startsWith("JFIF\u0000") || name.startsWith("ICC_PROFILE") || onlyRotation(content)
            if (marker == 0xFE || (marker in 0xE0..0xEF && !harmless)) found += "segment %02X: %s".format(marker, name.filter { it in ' '..'~' })
            i += 2 + length
            // Picture data follows this marker. Inside it, a real marker is FF and then neither 00 nor D0-D7.
            if (marker == 0xDA) while (!(u8(d, i) == 0xFF && u8(d, i + 1) != 0 && u8(d, i + 1) !in 0xD0..0xD7)) i++
        }
    }

    /** EXIF holding exactly one tag, the rotation, and not a byte more. */
    private fun onlyRotation(content: ByteArray): Boolean {
        if (content.size != 32 || content.decode(0, 6) != "Exif\u0000\u0000") return false
        val b = ByteBuffer.wrap(content, 6, 26).slice()
        b.order(if (content.decode(6, 2) == "II") ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN)
        return b.getInt(4) == 8 && b.getShort(8).toInt() == 1 && b.getShort(10).toInt() == ORIENTATION && b.getInt(22) == 0
    }

    private fun inPng(d: ByteArray): List<String> {
        val found = mutableListOf<String>()
        var i = 8
        while (i < d.size) {
            val type = d.decode(i + 4, 4)
            if (type !in PNG_PICTURE_PARTS) found += "PNG part $type"
            i += 12 + ByteBuffer.wrap(d, i, 4).int
            if (type == "IEND" && i < d.size) found += "${d.size - i} bytes after the picture"
            if (type == "IEND") break
        }
        return found
    }

    private fun inWebp(d: ByteArray): List<String> {
        val found = mutableListOf<String>()
        var i = 12
        while (i < d.size) {
            val type = d.decode(i, 4)
            if (type !in WEBP_PICTURE_PARTS) found += "WebP part $type"
            val length = ByteBuffer.wrap(d, i + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
            i += 8 + length + length % 2
        }
        return found
    }

    /** EXIF with an entry for each of [tags]. */
    private fun exif(vararg tags: Int): ByteArray {
        val b = ByteBuffer.allocate(6 + 8 + 2 + 12 * tags.size + 4)
        b.put("Exif\u0000\u0000MM".toByteArray()).putShort(42).putInt(8).putShort(tags.size.toShort())
        tags.forEach { b.putShort(it.toShort()).putShort(3).putInt(1).putInt(6 shl 16) }
        return b.putInt(0).array()
    }

    private fun png(part: String): ByteArray = byteArrayOf(0x89.toByte()) + "PNG\r\n\u001A\n".toByteArray() +
        listOf(part, "IEND").map { ByteArray(4) + it.toByteArray() + ByteArray(4) }.reduce(ByteArray::plus)

    private fun u8(d: ByteArray, i: Int) = d[i].toInt() and 0xFF
    private fun u16(d: ByteArray, i: Int) = (u8(d, i) shl 8) or u8(d, i + 1)
    private fun ByteArray.decode(from: Int, count: Int) = String(this, from, count, Charsets.ISO_8859_1)

    private companion object {
        const val ORIENTATION = 0x0112
        const val GPS = 0x8825
        val MEDIA = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "avif", "tif", "tiff", "dng", "mp4", "mov", "pdf")
        val PNG_PICTURE_PARTS = setOf("IHDR", "PLTE", "IDAT", "IEND", "tRNS", "gAMA", "cHRM", "sRGB", "iCCP", "sBIT", "bKGD", "pHYs")
        val WEBP_PICTURE_PARTS = setOf("VP8 ", "VP8L", "VP8X", "ALPH", "ANIM", "ANMF", "ICCP")
    }
}
