package com.dleon86.shotdelta.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dleon86.shotdelta.domain.Vec2
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ShotRepositoryTest {
    private lateinit var db: ShotDeltaDatabase
    private lateinit var repo: ShotRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), ShotDeltaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = ShotRepository(db)
    }

    @After fun tearDown() = db.close()

    private suspend fun newGroup(): Long {
        val gunId = repo.saveGun(Gun(name = "Trail", caliberMm = 4.5))
        val sessionId = repo.createSession(Session(gunId = gunId, targetId = "bc27-12x18", distanceM = 9.144, startedAt = 0))
        val photo = repo.addPhoto(sessionId, "/tmp/1.jpg")
        return repo.createGroup(
            ShotGroup(sessionId = sessionId, photoId = photo.id, index = 1, shooterId = 0, ammoId = 0, distanceM = 9.144,
                aimX = 153.0, aimY = 295.5, windageClicks = 0, elevationClicks = 0, shotsFired = 5),
            detected = listOf(Vec2(100.0, 100.0), Vec2(120.0, 100.0)),
        )
    }

    @Test fun deletedHolesStayDeletedAndHidden() = runTest {
        val groupId = newGroup()
        val first = repo.holesFor(groupId).first()
        repo.deleteHole(first.id)
        val visible = repo.holesFor(groupId)
        assertEquals(1, visible.size)
        assertTrue(visible.none { it.id == first.id })
    }

    @Test fun movedHoleBecomesManual() = runTest {
        val groupId = newGroup()
        val hole = repo.holesFor(groupId).first()
        repo.moveHole(hole.id, Vec2(50.0, 60.0))
        val moved = repo.holesFor(groupId).first { it.id == hole.id }
        assertEquals(HoleSource.MANUAL, moved.source)
        assertEquals(50.0, moved.xMm, 0.0)
    }

    @Test fun reprocessKeepsManualAndDeletedDecisions() = runTest {
        val groupId = newGroup()
        val holes = repo.holesFor(groupId)
        repo.deleteHole(holes[0].id)                       // tombstone at (100,100)
        repo.addManualHole(groupId, Vec2(200.0, 200.0))
        repo.replaceDetected(groupId, listOf(Vec2(101.0, 101.0), Vec2(150.0, 150.0)))
        val after = repo.holesFor(groupId).map { it.source to Vec2(it.xMm, it.yMm) }.toSet()
        // (101,101) is within 3 mm of the deleted hole, so it stays gone; (120,100) was a detection and is replaced.
        assertEquals(setOf(HoleSource.MANUAL to Vec2(200.0, 200.0), HoleSource.DETECTED to Vec2(150.0, 150.0)), after)
    }

    @Test fun zeroLookupMatchesDistanceWithinHalfMeter() = runTest {
        repo.saveZero(SightZero(gunId = 1, ammoId = 2, distanceM = 9.144, windageClicks = 3, elevationClicks = -2, createdAt = 1))
        assertEquals(3, repo.zeroFor(1, 2, 9.5)!!.windageClicks)
        assertNull(repo.zeroFor(1, 2, 10.0))
        assertNull(repo.zeroFor(1, 3, 9.144))
    }

    @Test fun unprocessedPhotosAreReturnedForResume() = runTest {
        val sessionId = repo.createSession(Session(gunId = 1, targetId = "bc27-12x18", distanceM = 9.144, startedAt = 0))
        val a = repo.addPhoto(sessionId, "/tmp/a.jpg")
        val b = repo.addPhoto(sessionId, "/tmp/b.jpg")
        repo.markProcessed(a.id, "/tmp/a_rect.jpg", "[]")
        assertEquals(listOf(b.id), repo.unprocessedPhotos(sessionId).map { it.id })
        assertEquals(1, b.index)
    }

    @Test fun seedsDefaultsOnce() = runTest {
        repo.seedIfEmpty()
        repo.seedIfEmpty()
        assertEquals(1, repo.observeGuns().first().size)
        assertEquals("Me", repo.observeShooters().first().single().name)
    }

    @Test fun redetectionSkipsHolesNearManualOnesAndKeepsTheShotCount() = runTest {
        val groupId = newGroup() // 5 shots fired
        repo.addManualHole(groupId, Vec2(50.0, 50.0))
        repo.addManualHole(groupId, Vec2(60.0, 50.0))
        // Strongest first, as the detector returns them. (50.5, 50) is the manual hole found again.
        repo.replaceDetected(groupId, listOf(Vec2(50.5, 50.0), Vec2(100.0, 100.0), Vec2(120.0, 100.0), Vec2(140.0, 100.0), Vec2(160.0, 100.0)))
        val detected = repo.holesFor(groupId).filter { it.source == HoleSource.DETECTED }.map { Vec2(it.xMm, it.yMm) }
        // 2 manual + 3 detected = the 5 shots fired; the weakest extra detection is dropped.
        assertEquals(listOf(Vec2(100.0, 100.0), Vec2(120.0, 100.0), Vec2(140.0, 100.0)), detected)
    }

    private suspend fun sessionWithPhotos(count: Int): Pair<Long, List<Photo>> {
        val sessionId = repo.createSession(Session(gunId = 1, targetId = "bc27-12x18", distanceM = 9.144, startedAt = 0))
        val photos = (0 until count).map { i ->
            repo.addPhoto(sessionId, "/tmp/$i.jpg").also { p ->
                if (i > 0) repo.createGroup(
                    ShotGroup(sessionId = sessionId, photoId = p.id, index = i, shooterId = 0, ammoId = 0, distanceM = 9.144,
                        aimX = 153.0, aimY = 295.5, windageClicks = 0, elevationClicks = 0, shotsFired = 5),
                    detected = listOf(Vec2(10.0 * i, 10.0)),
                )
            }
        }
        return sessionId to photos
    }

    @Test fun deletingAPhotoRemovesItsGroupAndRenumbersLaterOnes() = runTest {
        val (sessionId, photos) = sessionWithPhotos(4)
        val deletedGroup = repo.groupForPhoto(photos[1].id)!!.id

        val replacement = repo.deletePhoto(photos[1].id)

        assertEquals(photos[2].id, replacement)
        assertEquals(listOf(photos[0].id to 0, photos[2].id to 1, photos[3].id to 2), repo.photosFor(sessionId).map { it.id to it.index })
        assertEquals(listOf(photos[2].id to 1, photos[3].id to 2), repo.groupsFor(sessionId).map { it.photoId to it.index })
        assertNull(repo.getGroup(deletedGroup))
        assertEquals(0, db.holes().allForGroup(deletedGroup).size)
    }

    @Test fun deletingTheBaselineMakesTheNextPhotoTheBaseline() = runTest {
        val (sessionId, photos) = sessionWithPhotos(3)
        repo.deletePhoto(photos[0].id)
        // The new baseline closes no group: its holes are now background.
        assertNull(repo.groupForPhoto(photos[1].id))
        assertEquals(listOf(photos[2].id to 1), repo.groupsFor(sessionId).map { it.photoId to it.index })
    }

    @Test fun deletingTheLastPhotoHasNothingToReprocess() = runTest {
        val (_, photos) = sessionWithPhotos(3)
        assertNull(repo.deletePhoto(photos[2].id))
    }

    @Test fun deletingASessionRemovesEverythingInItAndNothingElse() = runTest {
        val (doomed, photos) = sessionWithPhotos(3)
        val (kept, _) = sessionWithPhotos(2)
        val doomedGroups = repo.groupsFor(doomed).map { it.id }

        repo.deleteSession(doomed)

        assertNull(repo.getSession(doomed))
        assertEquals(0, repo.photosFor(doomed).size)
        assertEquals(0, repo.groupsFor(doomed).size)
        assertTrue(doomedGroups.all { db.holes().allForGroup(it).isEmpty() })
        assertNull(repo.getPhoto(photos[0].id))
        assertEquals(2, repo.photosFor(kept).size)
        assertEquals(1, repo.groupsFor(kept).size)
        assertEquals(1, repo.holesFor(repo.groupsFor(kept).single().id).size)
    }
}
