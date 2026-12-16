package com.dleon86.shotdelta.process

import android.util.Log
import com.dleon86.shotdelta.data.HoleSource
import com.dleon86.shotdelta.data.Photo
import com.dleon86.shotdelta.data.PhotoStatus
import com.dleon86.shotdelta.data.PhotoStore
import com.dleon86.shotdelta.data.ShotGroup
import com.dleon86.shotdelta.data.ShotRepository
import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.Vec2
import com.dleon86.shotdelta.vision.Quad
import com.dleon86.shotdelta.vision.Rectifier
import com.dleon86.shotdelta.vision.visionFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.opencv.core.Mat
import org.opencv.core.MatOfInt
import org.opencv.imgcodecs.Imgcodecs
import java.io.File

/** Settings for the group being closed by a photo: chosen on the active-session screen before shooting. */
data class NextGroupSettings(
    val shooterId: Long,
    val ammoId: Long,
    val distanceM: Double,
    val aim: Vec2,
    val shotsFired: Int,
)

sealed interface ProcessResult {
    /** [blurry] means the photo was saved, but it's shaken enough that taking it again is worth it. */
    data class Baseline(val photoId: Long, val blurry: Boolean = false) : ProcessResult
    data class NewGroup(val groupId: Long, val found: Int, val expected: Int, val blurry: Boolean = false) : ProcessResult
    data class NoPaper(val photoId: Long) : ProcessResult
}

/**
 * The whole pipeline for one saved photo: find the sheet, straighten it, align it to the previous
 * photo, then (for every photo after the baseline) find the new holes and record them as a group.
 *
 * Rules that keep groups honest:
 *  - Every photo after the baseline gets a group, even if processing fails, so shots are never lost.
 *  - Holes are only detected against the immediately previous photo. If that one isn't processed,
 *    the group starts empty rather than absorbing the missing group's holes.
 *  - If a photo can't be lined up with the one before, the group starts empty: no hits beats false ones.
 *  - Re-running a photo keeps its group's own settings and the user's hole edits.
 *  - One photo is processed at a time, so the same photo can't produce two groups.
 */
class ProcessPhoto(private val repo: ShotRepository, private val store: PhotoStore) {
    private val lock = Mutex()

    suspend operator fun invoke(
        photoId: Long,
        manualQuad: Quad? = null,
        next: NextGroupSettings? = null,
    ): ProcessResult = lock.withLock { process(photoId, manualQuad, next) }

    /**
     * Re-runs [photoId] (e.g. with hand-placed corners) and then every later photo in the session,
     * since each later photo was aligned to and compared with this one.
     */
    suspend fun reprocessFrom(photoId: Long, manualQuad: Quad? = null): ProcessResult =
        lock.withLock { reprocessChain(photoId, manualQuad) }

    /**
     * Finds the holes again for one photo, e.g. after its group's shot count was edited. Later photos
     * don't need it: they compare against this photo's image, which doesn't change.
     */
    suspend fun redetect(photoId: Long): ProcessResult = lock.withLock {
        process(photoId, quadFromJson(repo.getPhoto(photoId)?.quadJson), null)
    }

    /** Deletes a photo and its group, then re-runs the photos after it against their new neighbors. */
    suspend fun deletePhoto(photoId: Long) = lock.withLock {
        val photo = repo.getPhoto(photoId) ?: return@withLock
        val replacement = repo.deletePhoto(photoId)
        store.deleteIfOwned(photo.originalPath)
        photo.rectifiedPath?.let { store.deleteIfOwned(it) }
        if (replacement != null) reprocessChain(replacement, quadFromJson(repo.getPhoto(replacement)?.quadJson))
    }

    /**
     * Makes [photoId] the session's baseline: every earlier photo and its group is deleted, this
     * photo's own group is dropped, and the later photos are checked again. For a blank sheet that
     * was photographed more than once before any shots.
     */
    suspend fun makeBaseline(photoId: Long): ProcessResult? = lock.withLock {
        val photo = repo.getPhoto(photoId) ?: return@withLock null
        val before = repo.photosFor(photo.sessionId)
        before.filter { it.index < photo.index }.forEach { earlier ->
            repo.deletePhoto(earlier.id)
            store.deleteIfOwned(earlier.originalPath)
        }
        val result = reprocessChain(photoId, quadFromJson(photo.quadJson))
        // Straightened images are named by photo number, so the renumbered photos have new files now.
        val inUse = repo.photosFor(photo.sessionId).mapNotNull { it.rectifiedPath }
        (before.mapNotNull { it.rectifiedPath } - inUse.toSet()).forEach { store.deleteIfOwned(it) }
        result
    }

    /** Deletes a whole session and its photo folder. Waits for any processing in progress first. */
    suspend fun deleteSession(sessionId: Long) = lock.withLock {
        repo.deleteSession(sessionId)
        store.deleteSession(sessionId)
    }

    private suspend fun reprocessChain(photoId: Long, manualQuad: Quad?): ProcessResult {
        val result = process(photoId, manualQuad, null)
        val photo = repo.getPhoto(photoId) ?: return result
        repo.photosFor(photo.sessionId).filter { it.index > photo.index }.sortedBy { it.index }.forEach { later ->
            process(later.id, quadFromJson(later.quadJson), null)
        }
        return result
    }

    /** Finishes photos that were saved but not fully processed (e.g. the app closed mid-way). */
    suspend fun processPending(sessionId: Long) = lock.withLock {
        repo.photosFor(sessionId).sortedBy { it.index }.forEach { p ->
            val unfinished = p.status == PhotoStatus.CAPTURED ||
                (p.status == PhotoStatus.PROCESSED && p.index > 0 && repo.groupForPhoto(p.id) == null)
            if (unfinished) process(p.id, quadFromJson(p.quadJson), null)
        }
    }

    private suspend fun process(photoId: Long, manualQuad: Quad?, next: NextGroupSettings?): ProcessResult =
        withContext(Dispatchers.Default) {
            val photo = requireNotNull(repo.getPhoto(photoId)) { "No photo $photoId" }
            val session = requireNotNull(repo.getSession(photo.sessionId)) { "No session ${photo.sessionId}" }
            val target = Targets.byId(session.targetId)
            val vision = visionFor(target)
            val gun = repo.getGun(session.gunId)
            val existing = repo.groupForPhoto(photoId)
            // A group keeps its own settings; only a brand-new group uses what was picked for "next".
            val settings = existing?.toSettings() ?: next ?: defaultSettings(session.id, session.distanceM, target.aimPoint)
            val newGroup = if (photo.index > 0 && existing == null) {
                ShotGroup(
                    sessionId = session.id, photoId = photoId, index = photo.index,
                    shooterId = settings.shooterId, ammoId = settings.ammoId, distanceM = settings.distanceM,
                    aimX = settings.aim.x, aimY = settings.aim.y,
                    windageClicks = gun?.windageClicks ?: 0, elevationClicks = gun?.elevationClicks ?: 0,
                    shotsFired = settings.shotsFired,
                )
            } else null

            val mats = mutableListOf<Mat>() // released at the end: these are large native buffers
            try {
                val original = try {
                    loadUpright(File(photo.originalPath)).also { mats += it }
                } catch (e: Exception) {
                    Log.w(TAG, "Couldn't read photo $photoId", e)
                    null
                }
                val earlier = repo.photosFor(session.id).filter { it.index < photo.index }
                val lastGood = earlier.filter { it.isUsable() }.maxByOrNull { it.index }
                // A phone on a scope barely moves, so the last photo's corners are a good first guess.
                val quad = original?.let { manualQuad ?: vision.findSheet(it, hint = quadFromJson(lastGood?.quadJson)) }
                if (original == null || quad == null) {
                    repo.failPhoto(photoId, newGroup)
                    return@withContext ProcessResult.NoPaper(photoId)
                }
                val rectified = Rectifier.rectify(original, quad, target).also { mats += it }
                val blurry = vision.isBlurry(rectified)

                // Align to the latest processed earlier photo, so every photo shares the baseline's frame...
                val reference = lastGood?.let { readImage(it) }?.also { mats += it }
                val linedUp = reference?.let { vision.align(it, rectified) }?.also { mats += it }
                if (reference != null && linedUp == null) Log.w(TAG, "Photo $photoId doesn't line up with the one before")
                val aligned = linedUp ?: rectified
                // ...but only look for new holes against the photo taken right before this one.
                val previousIsClean = earlier.maxByOrNull { it.index }?.let { it.index == photo.index - 1 && it.isUsable() } == true
                // Ask for extra candidates when the user has placed or deleted holes: some detections
                // will land on those and be dropped, and the rest should still fill the shot count.
                val edited = existing?.let { g -> repo.allHolesFor(g.id).count { it.deleted || it.source == HoleSource.MANUAL } } ?: 0
                val holes = if (photo.index > 0 && previousIsClean && reference != null && linedUp != null) {
                    vision.findNewHits(reference, linedUp, settings.shotsFired + edited, gun?.caliberMm ?: 4.5).map { it.centerMm }
                } else emptyList()

                val out = store.rectifiedFile(session.id, photo.index)
                Imgcodecs.imwrite(out.absolutePath, aligned, MatOfInt(Imgcodecs.IMWRITE_JPEG_QUALITY, 92))
                val groupId = repo.finishProcessing(photoId, out.absolutePath, quadToJson(quad), existing?.id, newGroup, holes)
                    ?: return@withContext ProcessResult.Baseline(photoId, blurry)
                ProcessResult.NewGroup(groupId, found = repo.holesFor(groupId).size, expected = settings.shotsFired, blurry = blurry)
            } finally {
                mats.forEach { it.release() }
            }
        }

    private fun Photo.isUsable() = status == PhotoStatus.PROCESSED && rectifiedPath != null && File(rectifiedPath).exists()

    private fun readImage(p: Photo): Mat? = Imgcodecs.imread(p.rectifiedPath!!).takeIf { !it.empty() }

    private fun ShotGroup.toSettings() = NextGroupSettings(shooterId, ammoId, distanceM, Vec2(aimX, aimY), shotsFired)

    private suspend fun defaultSettings(sessionId: Long, distanceM: Double, aim: Vec2): NextGroupSettings {
        val last = repo.groupsFor(sessionId).maxByOrNull { it.index }
        return last?.toSettings() ?: NextGroupSettings(
            shooterId = repo.firstShooterId() ?: 0,
            ammoId = repo.firstAmmoId() ?: 0,
            distanceM = distanceM,
            aim = aim,
            shotsFired = 5,
        )
    }

    private companion object {
        const val TAG = "ShotDelta"
    }
}

fun quadToJson(q: Quad): String = q.corners().joinToString(",", "[", "]") { "[${it.x},${it.y}]" }

fun quadFromJson(json: String?): Quad? {
    if (json == null) return null
    val nums = Regex("""-?[\d.]+(?:E-?\d+)?""").findAll(json).map { it.value.toDouble() }.toList()
    if (nums.size != 8) return null
    return Quad.fromCorners(nums.chunked(2).map { Vec2(it[0], it[1]) })
}
