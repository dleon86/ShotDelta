package com.dleon86.shotdelta.process

import com.dleon86.shotdelta.data.PhotoStatus
import com.dleon86.shotdelta.data.PhotoStore
import com.dleon86.shotdelta.data.ShotGroup
import com.dleon86.shotdelta.data.ShotRepository
import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.Vec2
import com.dleon86.shotdelta.vision.Aligner
import com.dleon86.shotdelta.vision.HoleDetector
import com.dleon86.shotdelta.vision.PaperDetector
import com.dleon86.shotdelta.vision.Quad
import com.dleon86.shotdelta.vision.Rectifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    data class Baseline(val photoId: Long) : ProcessResult
    data class NewGroup(val groupId: Long, val found: Int, val expected: Int) : ProcessResult
    data class NoPaper(val photoId: Long) : ProcessResult
}

/**
 * The whole pipeline for one saved photo: find the sheet, straighten it, align it to the previous
 * photo, then (for every photo after the baseline) find the new holes and record them as a group.
 * Safe to run again on the same photo, e.g. after the user fixes the corners: the existing group is
 * kept and only its automatic detections are refreshed.
 */
class ProcessPhoto(private val repo: ShotRepository, private val store: PhotoStore) {

    suspend operator fun invoke(
        photoId: Long,
        manualQuad: Quad? = null,
        next: NextGroupSettings? = null,
    ): ProcessResult = withContext(Dispatchers.Default) {
        val photo = requireNotNull(repo.getPhoto(photoId)) { "No photo $photoId" }
        val session = requireNotNull(repo.getSession(photo.sessionId)) { "No session ${photo.sessionId}" }
        val target = Targets.byId(session.targetId)

        val original = loadUpright(File(photo.originalPath))
        val quad = manualQuad ?: PaperDetector.detect(original)
        if (quad == null) {
            repo.markFailed(photoId)
            return@withContext ProcessResult.NoPaper(photoId)
        }
        val rectified = Rectifier.rectify(original, quad, target)

        // Align to the latest earlier photo that processed, so every photo shares the baseline's frame.
        val previous = repo.photosFor(session.id)
            .filter { it.index < photo.index && it.status == PhotoStatus.PROCESSED && it.rectifiedPath != null }
            .maxByOrNull { it.index }
            ?.let { Imgcodecs.imread(it.rectifiedPath!!) }
        val aligned = if (previous == null || previous.empty()) rectified else Aligner.align(previous, rectified)

        val out = store.rectifiedFile(session.id, photo.index)
        Imgcodecs.imwrite(out.absolutePath, aligned, MatOfInt(Imgcodecs.IMWRITE_JPEG_QUALITY, 92))
        repo.markProcessed(photoId, out.absolutePath, quadToJson(quad))

        if (photo.index == 0 || previous == null || previous.empty()) {
            return@withContext ProcessResult.Baseline(photoId)
        }

        val existing = repo.groupForPhoto(photoId)
        val settings = next ?: existing?.let { NextGroupSettings(it.shooterId, it.ammoId, it.distanceM, Vec2(it.aimX, it.aimY), it.shotsFired) }
            ?: defaultSettings(session.id, session.distanceM, target.aimPoint)
        val gun = repo.getGun(session.gunId)
        val caliber = gun?.caliberMm ?: 4.5
        val holes = HoleDetector.detectNew(previous, aligned, settings.shotsFired, caliber).map { it.centerMm }

        val groupId = if (existing != null) {
            repo.replaceDetected(existing.id, holes)
            existing.id
        } else {
            repo.createGroup(
                ShotGroup(
                    sessionId = session.id,
                    photoId = photoId,
                    index = photo.index,
                    shooterId = settings.shooterId,
                    ammoId = settings.ammoId,
                    distanceM = settings.distanceM,
                    aimX = settings.aim.x,
                    aimY = settings.aim.y,
                    windageClicks = gun?.windageClicks ?: 0,
                    elevationClicks = gun?.elevationClicks ?: 0,
                    shotsFired = settings.shotsFired,
                ),
                holes,
            )
        }
        ProcessResult.NewGroup(groupId, found = repo.holesFor(groupId).size, expected = settings.shotsFired)
    }

    /** Re-runs any photos that were saved but never processed (e.g. the app closed mid-way). */
    suspend fun processPending(sessionId: Long) {
        repo.unprocessedPhotos(sessionId).sortedBy { it.index }.forEach { runCatching { invoke(it.id) } }
    }

    private suspend fun defaultSettings(sessionId: Long, distanceM: Double, aim: Vec2): NextGroupSettings {
        val last = repo.groupsFor(sessionId).maxByOrNull { it.index }
        return NextGroupSettings(
            shooterId = last?.shooterId ?: repo.firstShooterId() ?: 0,
            ammoId = last?.ammoId ?: repo.firstAmmoId() ?: 0,
            distanceM = last?.distanceM ?: distanceM,
            aim = last?.let { Vec2(it.aimX, it.aimY) } ?: aim,
            shotsFired = last?.shotsFired ?: 5,
        )
    }
}

fun quadToJson(q: Quad): String = q.corners().joinToString(",", "[", "]") { "[${it.x},${it.y}]" }

fun quadFromJson(json: String?): Quad? {
    if (json == null) return null
    val nums = Regex("""-?[\d.]+(?:E-?\d+)?""").findAll(json).map { it.value.toDouble() }.toList()
    if (nums.size != 8) return null
    return Quad.fromCorners(nums.chunked(2).map { Vec2(it[0], it[1]) })
}
