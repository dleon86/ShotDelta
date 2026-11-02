package com.dleon86.shotdelta.data

import java.io.File

/** Where session photos live: app-private storage, one folder per session. */
class PhotoStore(private val filesDir: File) {
    private fun sessionDir(sessionId: Long) = File(filesDir, "sessions/$sessionId").also { it.mkdirs() }

    /** A new file name each call, so a retaken photo never overwrites an older one. */
    fun newOriginalFile(sessionId: Long): File = File(sessionDir(sessionId), "original_${System.currentTimeMillis()}.jpg")

    fun rectifiedFile(sessionId: Long, index: Int): File = File(sessionDir(sessionId), "aligned_$index.jpg")

    /** Deletes a session's whole folder of photos. */
    fun deleteSession(sessionId: Long) {
        File(filesDir, "sessions/$sessionId").deleteRecursively()
    }

    /** Deletes [path] only if it's one of ours, never a file elsewhere that a photo merely points at. */
    fun deleteIfOwned(path: String) {
        val file = File(path).canonicalFile
        if (file.startsWith(File(filesDir, "sessions").canonicalFile)) file.delete()
    }
}
