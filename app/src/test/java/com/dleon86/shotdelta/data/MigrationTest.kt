package com.dleon86.shotdelta.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Upgrades must keep the owner's data: each test builds an old database and migrates it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class MigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), ShotDeltaDatabase::class.java)

    // A full path, because Room's test driver compares names with paths and Windows paths never match.
    private val dbName: String get() =
        androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().getDatabasePath("migration-test").absolutePath

    @Test fun version1To2KeepsGunsAndAddsDialDirection() {
        helper.createDatabase(dbName, 1).use { db ->
            db.execSQL(
                "INSERT INTO Gun (id, name, makeModel, kind, caliberMm, sightType, scopeDescription, clicksPerTurn, " +
                    "windageClicks, elevationClicks, windageHome, elevationHome) " +
                    "VALUES (1, 'Trail', 'Trail', 'AIR_RIFLE', 4.5, 'SCOPE_CLICKS', '', 10, 21, 4, 0, 0)",
            )
        }
        helper.runMigrationsAndValidate(dbName, 2, true).use { db ->
            db.query("SELECT windageClicks, elevationClicks, dialNumbersUpClockwise FROM Gun WHERE id = 1").use { c ->
                c.moveToFirst()
                assertEquals(21, c.getInt(0))
                assertEquals(4, c.getInt(1))
                assertEquals(0, c.getInt(2))
            }
        }
    }
}
