package com.dleon86.shotdelta.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// Room tables. Lengths are millimeters and distances meters, matching the domain module.
// Scope positions are absolute click counts (dial reading = clicks mod clicksPerTurn).

@Entity
data class Gun(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val makeModel: String = "",
    /** "AIR_RIFLE" for now; firearms come later, so this is a string rather than a closed enum. */
    val kind: String = "AIR_RIFLE",
    val caliberMm: Double,
    val sightType: String = "SCOPE_CLICKS",
    val scopeDescription: String = "",
    val clicksPerTurn: Int = 10,
    val windageClicks: Int = 0,
    val elevationClicks: Int = 0,
    /** Where the knobs were when the gun was set up; the reference until a zero is saved. */
    val windageHome: Int = 0,
    val elevationHome: Int = 0,
    val clickValueMoa: Double? = null,
    /**
     * Which way the dial numbers rise. Click counts follow the numbers, so this decides whether a
     * clockwise turn adds or subtracts. False matches the owner's first scope (numbers rise
     * counter-clockwise); each gun sets its own on the gun screen.
     */
    @ColumnInfo(defaultValue = "0") val dialNumbersUpClockwise: Boolean = false,
)

@Entity
data class Ammo(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val brand: String = "",
    val caliberMm: Double = 4.5,
    val weightGrains: Double? = null,
    val notes: String = "",
)

@Entity
data class Shooter(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
)

@Entity
data class Session(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gunId: Long,
    val targetId: String,
    val distanceM: Double,
    val startedAt: Long,
    val notes: String = "",
    val freshSheet: Boolean = true,
)

enum class PhotoStatus { CAPTURED, PROCESSED, FAILED }

@Entity(indices = [Index("sessionId")])
data class Photo(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    /** 0 is the baseline photo; each later photo closes one group. */
    val index: Int,
    val originalPath: String,
    /** The straightened image, aligned to the previous photo so every photo shares one frame. */
    val rectifiedPath: String? = null,
    /** Paper corners in the original photo, as JSON [[x,y],...] (TL, TR, BR, BL). */
    val quadJson: String? = null,
    val status: PhotoStatus = PhotoStatus.CAPTURED,
)

@Entity(indices = [Index("sessionId"), Index("photoId")])
data class ShotGroup(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    /** The photo taken after this group was shot. */
    val photoId: Long,
    val index: Int,
    val shooterId: Long,
    val ammoId: Long,
    val distanceM: Double,
    val aimX: Double,
    val aimY: Double,
    val windageClicks: Int,
    val elevationClicks: Int,
    val shotsFired: Int,
    val notes: String = "",
)

enum class HoleSource { DETECTED, MANUAL }

@Entity(indices = [Index("groupId")])
data class Hole(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val groupId: Long,
    val xMm: Double,
    val yMm: Double,
    val source: HoleSource,
    val flyer: Boolean = false,
    /** Deleted holes are kept as tombstones so re-running detection never brings them back. */
    val deleted: Boolean = false,
)

@Entity
data class SightZero(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gunId: Long,
    val ammoId: Long,
    val distanceM: Double,
    val windageClicks: Int,
    val elevationClicks: Int,
    val createdAt: Long,
)
