package com.dleon86.shotdelta.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [Gun::class, Ammo::class, Shooter::class, Session::class, Photo::class, ShotGroup::class, Hole::class, SightZero::class],
    version = 2,
    exportSchema = true,
    // Room writes these migrations itself by comparing the exported schemas in app/schemas.
    autoMigrations = [AutoMigration(from = 1, to = 2)], // 2: Gun.dialNumbersUpClockwise
)
abstract class ShotDeltaDatabase : RoomDatabase() {
    abstract fun guns(): GunDao
    abstract fun ammo(): AmmoDao
    abstract fun shooters(): ShooterDao
    abstract fun sessions(): SessionDao
    abstract fun photos(): PhotoDao
    abstract fun groups(): GroupDao
    abstract fun holes(): HoleDao
    abstract fun zeros(): ZeroDao

    companion object {
        fun create(context: Context): ShotDeltaDatabase =
            Room.databaseBuilder(context, ShotDeltaDatabase::class.java, "shotdelta.db").build()
    }
}
