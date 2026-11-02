package com.dleon86.shotdelta.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface GunDao {
    @Query("SELECT * FROM Gun ORDER BY name") fun observeAll(): Flow<List<Gun>>
    @Query("SELECT * FROM Gun WHERE id = :id") fun observe(id: Long): Flow<Gun?>
    @Query("SELECT * FROM Gun WHERE id = :id") suspend fun get(id: Long): Gun?
    @Query("SELECT COUNT(*) FROM Gun") suspend fun count(): Int
    @Insert suspend fun insert(gun: Gun): Long
    @Update suspend fun update(gun: Gun)
    @Query("UPDATE Gun SET windageClicks = :windage, elevationClicks = :elevation WHERE id = :id")
    suspend fun updateClicks(id: Long, windage: Int, elevation: Int)
}

@Dao
interface AmmoDao {
    @Query("SELECT * FROM Ammo ORDER BY name") fun observeAll(): Flow<List<Ammo>>
    @Query("SELECT id FROM Ammo ORDER BY id LIMIT 1") suspend fun firstId(): Long?
    @Insert suspend fun insert(ammo: Ammo): Long
    @Update suspend fun update(ammo: Ammo)
}

@Dao
interface ShooterDao {
    @Query("SELECT * FROM Shooter ORDER BY id") fun observeAll(): Flow<List<Shooter>>
    @Query("SELECT COUNT(*) FROM Shooter") suspend fun count(): Int
    @Query("SELECT id FROM Shooter ORDER BY id LIMIT 1") suspend fun firstId(): Long?
    @Insert suspend fun insert(shooter: Shooter): Long
    @Update suspend fun update(shooter: Shooter)
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM Session ORDER BY startedAt DESC") fun observeAll(): Flow<List<Session>>
    @Query("SELECT * FROM Session WHERE id = :id") fun observe(id: Long): Flow<Session?>
    @Query("SELECT * FROM Session WHERE id = :id") suspend fun get(id: Long): Session?
    @Insert suspend fun insert(session: Session): Long
    @Update suspend fun update(session: Session)
    @Query("DELETE FROM Session WHERE id = :id") suspend fun delete(id: Long)
}

@Dao
interface PhotoDao {
    @Query("SELECT * FROM Photo WHERE sessionId = :sessionId ORDER BY `index`")
    fun observeForSession(sessionId: Long): Flow<List<Photo>>
    @Query("SELECT * FROM Photo WHERE sessionId = :sessionId ORDER BY `index`")
    suspend fun forSession(sessionId: Long): List<Photo>
    @Query("SELECT * FROM Photo WHERE id = :id") suspend fun get(id: Long): Photo?
    @Query("SELECT * FROM Photo") fun observeAll(): Flow<List<Photo>>
    @Insert suspend fun insert(photo: Photo): Long
    @Update suspend fun update(photo: Photo)
    @Query("DELETE FROM Photo WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM Photo WHERE sessionId = :sessionId") suspend fun deleteForSession(sessionId: Long)
    /** Closes the gap a deleted photo leaves, so indexes stay 0, 1, 2, ... */
    @Query("UPDATE Photo SET `index` = `index` - 1 WHERE sessionId = :sessionId AND `index` > :index")
    suspend fun shiftDownAfter(sessionId: Long, index: Int)
}

@Dao
interface GroupDao {
    @Query("SELECT * FROM ShotGroup WHERE sessionId = :sessionId ORDER BY `index`")
    fun observeForSession(sessionId: Long): Flow<List<ShotGroup>>
    @Query("SELECT * FROM ShotGroup WHERE sessionId = :sessionId ORDER BY `index`")
    suspend fun forSession(sessionId: Long): List<ShotGroup>
    @Query("SELECT * FROM ShotGroup WHERE photoId = :photoId") suspend fun forPhoto(photoId: Long): ShotGroup?
    @Query("SELECT * FROM ShotGroup WHERE id = :id") suspend fun get(id: Long): ShotGroup?
    @Query("SELECT * FROM ShotGroup") fun observeAll(): Flow<List<ShotGroup>>
    @Insert suspend fun insert(group: ShotGroup): Long
    @Update suspend fun update(group: ShotGroup)
    @Query("DELETE FROM ShotGroup WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM ShotGroup WHERE sessionId = :sessionId") suspend fun deleteForSession(sessionId: Long)
    @Query("UPDATE ShotGroup SET `index` = `index` - 1 WHERE sessionId = :sessionId AND `index` > :index")
    suspend fun shiftDownAfter(sessionId: Long, index: Int)
}

@Dao
interface HoleDao {
    @Query("SELECT Hole.* FROM Hole JOIN ShotGroup ON Hole.groupId = ShotGroup.id WHERE ShotGroup.sessionId = :sessionId AND Hole.deleted = 0")
    fun observeVisibleForSession(sessionId: Long): Flow<List<Hole>>
    @Query("SELECT * FROM Hole WHERE groupId = :groupId AND deleted = 0 ORDER BY id")
    suspend fun visibleForGroup(groupId: Long): List<Hole>
    @Query("SELECT * FROM Hole WHERE groupId = :groupId ORDER BY id") suspend fun allForGroup(groupId: Long): List<Hole>
    @Query("SELECT * FROM Hole WHERE id = :id") suspend fun get(id: Long): Hole?
    @Insert suspend fun insert(hole: Hole): Long
    @Insert suspend fun insertAll(holes: List<Hole>)
    @Update suspend fun update(hole: Hole)
    @Query("DELETE FROM Hole WHERE groupId = :groupId AND source = 'DETECTED' AND deleted = 0")
    suspend fun deleteLiveDetected(groupId: Long)
    @Query("DELETE FROM Hole WHERE groupId = :groupId") suspend fun deleteForGroup(groupId: Long)
    @Query("DELETE FROM Hole WHERE groupId IN (SELECT id FROM ShotGroup WHERE sessionId = :sessionId)")
    suspend fun deleteForSession(sessionId: Long)
}

@Dao
interface ZeroDao {
    @Query("SELECT * FROM SightZero WHERE gunId = :gunId AND ammoId = :ammoId ORDER BY createdAt DESC")
    suspend fun forGunAndAmmo(gunId: Long, ammoId: Long): List<SightZero>
    @Insert suspend fun insert(zero: SightZero): Long
}
