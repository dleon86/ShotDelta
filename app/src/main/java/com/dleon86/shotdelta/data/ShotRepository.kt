package com.dleon86.shotdelta.data

import androidx.room.withTransaction
import com.dleon86.shotdelta.domain.Vec2
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlin.math.abs

/** A row on the Home screen's "Continue session" list. */
data class SessionSummary(
    val session: Session,
    val gunName: String,
    val groupCount: Int,
    val latestImagePath: String?,
)

data class GroupWithHoles(val group: ShotGroup, val holes: List<Hole>)

/** Everything the active-session screen shows. */
data class SessionDetail(
    val session: Session,
    val gun: Gun?,
    val photos: List<Photo>,
    val groups: List<GroupWithHoles>,
)

/** The single entry point the UI uses for stored data. */
class ShotRepository(private val db: ShotDeltaDatabase) {

    // --- Guns, ammo, shooters ---

    fun observeGuns(): Flow<List<Gun>> = db.guns().observeAll()
    fun observeGun(id: Long): Flow<Gun?> = db.guns().observe(id)
    suspend fun getGun(id: Long): Gun? = db.guns().get(id)
    suspend fun saveGun(gun: Gun): Long =
        if (gun.id == 0L) db.guns().insert(gun) else gun.id.also { db.guns().update(gun) }
    suspend fun updateGunClicks(gunId: Long, windage: Int, elevation: Int) =
        db.guns().updateClicks(gunId, windage, elevation)

    fun observeAmmo(): Flow<List<Ammo>> = db.ammo().observeAll()
    suspend fun saveAmmo(ammo: Ammo): Long =
        if (ammo.id == 0L) db.ammo().insert(ammo) else ammo.id.also { db.ammo().update(ammo) }

    fun observeShooters(): Flow<List<Shooter>> = db.shooters().observeAll()
    suspend fun saveShooter(shooter: Shooter): Long =
        if (shooter.id == 0L) db.shooters().insert(shooter) else shooter.id.also { db.shooters().update(shooter) }

    /** First-run defaults: the owner as a shooter, their air rifle, and a generic pellet. */
    suspend fun seedIfEmpty() = db.withTransaction {
        if (db.shooters().count() == 0) db.shooters().insert(Shooter(name = "Me"))
        if (db.guns().count() == 0) {
            db.guns().insert(Gun(name = "Benjamin Trail NP Mark II", makeModel = "Benjamin Trail NP Mark II", caliberMm = 4.5))
            db.ammo().insert(Ammo(name = "Pellets", caliberMm = 4.5))
        }
    }

    // --- Sessions and photos ---

    suspend fun createSession(session: Session): Long = db.sessions().insert(session)
    suspend fun getSession(id: Long): Session? = db.sessions().get(id)
    suspend fun updateSession(session: Session) = db.sessions().update(session)

    /** Removes a session and its photos, groups and holes. Files are left to the caller. */
    suspend fun deleteSession(sessionId: Long) = db.withTransaction {
        db.holes().deleteForSession(sessionId) // before the groups, which the query looks up
        db.groups().deleteForSession(sessionId)
        db.photos().deleteForSession(sessionId)
        db.sessions().delete(sessionId)
    }

    fun observeSessions(): Flow<List<SessionSummary>> = combine(
        db.sessions().observeAll(), db.guns().observeAll(), db.photos().observeAll(), db.groups().observeAll(),
    ) { sessions, guns, photos, groups ->
        val gunNames = guns.associate { it.id to it.name }
        sessions.map { s ->
            SessionSummary(
                session = s,
                gunName = gunNames[s.gunId] ?: "",
                groupCount = groups.count { it.sessionId == s.id },
                latestImagePath = photos.filter { it.sessionId == s.id && it.rectifiedPath != null }
                    .maxByOrNull { it.index }?.rectifiedPath,
            )
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeSession(id: Long): Flow<SessionDetail> =
        db.sessions().observe(id).filterNotNull().flatMapLatest { session ->
            combine(
                db.guns().observe(session.gunId),
                db.photos().observeForSession(id),
                db.groups().observeForSession(id),
                db.holes().observeVisibleForSession(id),
            ) { gun, photos, groups, holes ->
                val byGroup = holes.groupBy { it.groupId }
                SessionDetail(session, gun, photos, groups.map { GroupWithHoles(it, byGroup[it.id].orEmpty()) })
            }
        }

    /** Adds a photo at the next index in its session. */
    suspend fun addPhoto(sessionId: Long, originalPath: String): Photo = db.withTransaction {
        val index = db.photos().forSession(sessionId).size
        val photo = Photo(sessionId = sessionId, index = index, originalPath = originalPath)
        photo.copy(id = db.photos().insert(photo))
    }

    suspend fun getPhoto(id: Long): Photo? = db.photos().get(id)

    /**
     * Removes a photo (a duplicate import, say) and the group it closed, and renumbers the later
     * photos and groups. If the baseline goes, the next photo becomes the baseline and its group is
     * dropped, since its holes are now background. Returns the photo that moved into the deleted
     * one's place: it and everything after it must be processed again. Files are left to the caller.
     */
    suspend fun deletePhoto(photoId: Long): Long? = db.withTransaction {
        val photo = db.photos().get(photoId) ?: return@withTransaction null
        db.groups().forPhoto(photoId)?.let { deleteGroup(it.id) }
        db.photos().delete(photoId)
        db.photos().shiftDownAfter(photo.sessionId, photo.index)
        db.groups().shiftDownAfter(photo.sessionId, photo.index)
        val remaining = db.photos().forSession(photo.sessionId)
        remaining.firstOrNull { it.index == 0 }?.let { baseline -> db.groups().forPhoto(baseline.id)?.let { deleteGroup(it.id) } }
        remaining.firstOrNull { it.index == photo.index }?.id
    }

    private suspend fun deleteGroup(groupId: Long) {
        db.holes().deleteForGroup(groupId)
        db.groups().delete(groupId)
    }
    suspend fun photosFor(sessionId: Long): List<Photo> = db.photos().forSession(sessionId)

    suspend fun markProcessed(photoId: Long, rectifiedPath: String, quadJson: String) {
        val p = db.photos().get(photoId) ?: return
        db.photos().update(p.copy(rectifiedPath = rectifiedPath, quadJson = quadJson, status = PhotoStatus.PROCESSED))
    }

    suspend fun markFailed(photoId: Long) {
        val p = db.photos().get(photoId) ?: return
        db.photos().update(p.copy(status = PhotoStatus.FAILED))
    }

    /** Photos saved but never processed, e.g. because the app was closed mid-way. */
    suspend fun unprocessedPhotos(sessionId: Long): List<Photo> =
        db.photos().forSession(sessionId).filter { it.status == PhotoStatus.CAPTURED }

    /**
     * Records a successfully processed photo and its group in one transaction, so a crash can't
     * leave a photo marked done without its group. Returns the group's id (null for a baseline).
     */
    suspend fun finishProcessing(
        photoId: Long,
        rectifiedPath: String,
        quadJson: String,
        existingGroupId: Long?,
        newGroup: ShotGroup?,
        detected: List<Vec2>,
    ): Long? = db.withTransaction {
        markProcessed(photoId, rectifiedPath, quadJson)
        when {
            existingGroupId != null -> existingGroupId.also { replaceDetected(it, detected) }
            newGroup != null -> createGroup(newGroup, detected)
            else -> null
        }
    }

    /** Marks a photo failed, still saving its group (with no holes) so the shots aren't lost. */
    suspend fun failPhoto(photoId: Long, newGroup: ShotGroup?) = db.withTransaction {
        markFailed(photoId)
        newGroup?.let { createGroup(it, emptyList()) }
    }

    // --- Groups and holes ---

    suspend fun createGroup(group: ShotGroup, detected: List<Vec2>): Long = db.withTransaction {
        val id = db.groups().insert(group)
        db.holes().insertAll(detected.map { Hole(groupId = id, xMm = it.x, yMm = it.y, source = HoleSource.DETECTED) })
        id
    }

    suspend fun getGroup(id: Long): ShotGroup? = db.groups().get(id)
    suspend fun groupsFor(sessionId: Long): List<ShotGroup> = db.groups().forSession(sessionId)
    suspend fun firstShooterId(): Long? = db.shooters().firstId()
    suspend fun firstAmmoId(): Long? = db.ammo().firstId()
    suspend fun groupForPhoto(photoId: Long): ShotGroup? = db.groups().forPhoto(photoId)
    suspend fun updateGroup(group: ShotGroup) = db.groups().update(group)

    suspend fun holesFor(groupId: Long): List<Hole> = db.holes().visibleForGroup(groupId)

    /** Every hole in the group, including deleted ones (tombstones). */
    suspend fun allHolesFor(groupId: Long): List<Hole> = db.holes().allForGroup(groupId)

    suspend fun addManualHole(groupId: Long, p: Vec2): Long =
        db.holes().insert(Hole(groupId = groupId, xMm = p.x, yMm = p.y, source = HoleSource.MANUAL))

    /** Moving a hole is a manual decision, so it becomes MANUAL and survives re-detection. */
    suspend fun moveHole(holeId: Long, p: Vec2) {
        val h = db.holes().get(holeId) ?: return
        db.holes().update(h.copy(xMm = p.x, yMm = p.y, source = HoleSource.MANUAL))
    }

    suspend fun deleteHole(holeId: Long) {
        val h = db.holes().get(holeId) ?: return
        db.holes().update(h.copy(deleted = true))
    }

    suspend fun setFlyer(holeId: Long, flyer: Boolean) {
        val h = db.holes().get(holeId) ?: return
        db.holes().update(h.copy(flyer = flyer))
    }

    /**
     * Swaps in a fresh set of detections (after the user fixes the paper corners or the shot count,
     * say) without undoing their edits: manual holes stay, a detection on top of a manual hole or a
     * deleted one is dropped, and manual plus detected holes never exceed the shots fired.
     * [detected] must be strongest first, as the detector returns it, so the weakest are dropped.
     */
    suspend fun replaceDetected(groupId: Long, detected: List<Vec2>) = db.withTransaction {
        db.holes().deleteLiveDetected(groupId)
        val edited = db.holes().allForGroup(groupId) // after the delete: manual holes and tombstones
        val manualCount = edited.count { !it.deleted }
        val room = (db.groups().get(groupId)?.shotsFired ?: Int.MAX_VALUE) - manualCount
        val keep = detected
            .filter { d -> edited.none { (Vec2(it.xMm, it.yMm) - d).length() <= EDITED_RADIUS_MM } }
            .take(room.coerceAtLeast(0))
        db.holes().insertAll(keep.map { Hole(groupId = groupId, xMm = it.x, yMm = it.y, source = HoleSource.DETECTED) })
    }

    // --- Zeros ---

    suspend fun saveZero(zero: SightZero): Long = db.zeros().insert(zero)

    /** The newest zero for this gun and ammo at (about) this distance. */
    suspend fun zeroFor(gunId: Long, ammoId: Long, distanceM: Double): SightZero? =
        db.zeros().forGunAndAmmo(gunId, ammoId).firstOrNull { abs(it.distanceM - distanceM) <= 0.5 }

    private companion object {
        /** A detection this close to a hole the user placed or deleted is that same hole. */
        const val EDITED_RADIUS_MM = 4.0
    }
}
