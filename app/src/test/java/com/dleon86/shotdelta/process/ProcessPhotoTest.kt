package com.dleon86.shotdelta.process

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.dleon86.shotdelta.data.Gun
import com.dleon86.shotdelta.data.PhotoStatus
import com.dleon86.shotdelta.data.PhotoStore
import com.dleon86.shotdelta.data.Session
import com.dleon86.shotdelta.data.ShotDeltaDatabase
import com.dleon86.shotdelta.data.ShotRepository
import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.Vec2
import com.dleon86.shotdelta.vision.Quad
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ProcessPhotoTest {
    private lateinit var db: ShotDeltaDatabase
    private lateinit var repo: ShotRepository
    private lateinit var store: PhotoStore
    private lateinit var process: ProcessPhoto
    private val shots = File(System.getProperty("shotsDir")!!).listFiles { f -> f.extension == "jpg" }!!.sortedBy { it.name }

    @Before fun setUp() {
        nu.pattern.OpenCV.loadLocally()
        val app = ApplicationProvider.getApplicationContext<Application>()
        db = Room.inMemoryDatabaseBuilder(app, ShotDeltaDatabase::class.java).allowMainThreadQueries().build()
        repo = ShotRepository(db)
        store = PhotoStore(app.filesDir)
        process = ProcessPhoto(repo, store)
    }

    @After fun tearDown() = db.close()

    private fun resource(name: String) = File(javaClass.getResource("/$name")!!.toURI())

    @Test fun loadUprightAppliesExifRotation() {
        val m = loadUpright(resource("rotated_exif6.jpg"))
        assertEquals(100, m.width())
        assertEquals(200, m.height())
    }

    @Test fun baselineThenGroup() = runTest {
        val gunId = repo.saveGun(Gun(name = "Trail", caliberMm = 4.5))
        val sessionId = repo.createSession(Session(gunId = gunId, targetId = Targets.BC27_12x18.id, distanceM = 9.144, startedAt = 0))

        val p0 = repo.addPhoto(sessionId, shots[0].absolutePath)
        assertEquals(ProcessResult.Baseline(p0.id), process(p0.id))

        val p1 = repo.addPhoto(sessionId, shots[1].absolutePath)
        val next = NextGroupSettings(shooterId = 1, ammoId = 1, distanceM = 9.144, aim = Targets.BC27_12x18.aimPoint, shotsFired = 5)
        val result = process(p1.id, next = next) as ProcessResult.NewGroup
        assertEquals(5, result.expected)
        assertTrue("found ${result.found}", result.found >= 3)
        assertEquals(PhotoStatus.PROCESSED, repo.getPhoto(p1.id)!!.status)
        assertTrue(File(repo.getPhoto(p1.id)!!.rectifiedPath!!).exists())
    }

    private fun scopePhoto(n: Int) = File(System.getProperty("shots003Dir")!!, "scope_$n.jpg").absolutePath

    private suspend fun shootNcSession() = repo.createSession(
        Session(gunId = repo.saveGun(Gun(name = "Trail", caliberMm = 4.5)), targetId = Targets.SHOOT_N_C_12.id, distanceM = 37.5, startedAt = 0),
    )

    // Photo 5 has four new halos. All are kept even though only two shots were planned.
    @Test fun shootNcSessionMarksNewHalos() = runTest {
        val sessionId = shootNcSession()
        val p0 = repo.addPhoto(sessionId, scopePhoto(4))
        assertEquals(ProcessResult.Baseline(p0.id), process(p0.id))
        val p1 = repo.addPhoto(sessionId, scopePhoto(5))
        val next = five.copy(aim = Targets.SHOOT_N_C_12.aimPoint, shotsFired = 2)
        assertEquals(4, (process(p1.id, next = next) as ProcessResult.NewGroup).found)
        // Zooming the scope out isn't a hit.
        val p2 = repo.addPhoto(sessionId, scopePhoto(7))
        assertEquals(0, (process(p2.id, next = next) as ProcessResult.NewGroup).found)
    }

    private fun yardPhoto(n: Int) = File(System.getProperty("shots004Dir")!!, "yard_$n.jpg").absolutePath

    // The owner's first yard session: the blank sheet photographed twice (once shaken), then five shots.
    @Test fun blankPhotosCanBeDroppedByPickingANewBaseline() = runTest {
        val sessionId = shootNcSession()
        val next = five.copy(aim = Targets.SHOOT_N_C_12.aimPoint)
        val shaken = repo.addPhoto(sessionId, yardPhoto(3))
        assertEquals(ProcessResult.Baseline(shaken.id, blurry = true), process(shaken.id))
        val blank = repo.addPhoto(sessionId, yardPhoto(4))
        assertEquals(false, (process(blank.id, next = next) as ProcessResult.NewGroup).blurry)
        val shot = repo.addPhoto(sessionId, yardPhoto(5))
        process(shot.id, next = next)
        assertEquals(2, repo.groupsFor(sessionId).size)

        assertEquals(ProcessResult.Baseline(blank.id), process.makeBaseline(blank.id))

        assertEquals(listOf(blank.id, shot.id), repo.photosFor(sessionId).sortedBy { it.index }.map { it.id })
        val group = repo.groupsFor(sessionId).single()
        assertEquals(1, group.index)
        assertEquals(5, repo.holesFor(group.id).size)
        val images = store.rectifiedFile(sessionId, 0).parentFile!!.list()!!.sorted()
        assertEquals(listOf("aligned_0.jpg", "aligned_1.jpg"), images)
        assertTrue(File(yardPhoto(3)).exists()) // not the app's own file
    }

    // "Retake baseline photo": the new photo is added, then takes the old one's place.
    @Test fun aRetakenBaselineReplacesTheOldOne() = runTest {
        val sessionId = shootNcSession()
        process(repo.addPhoto(sessionId, yardPhoto(3)).id)
        val again = repo.addPhoto(sessionId, yardPhoto(4))
        assertEquals(ProcessResult.Baseline(again.id), process.makeBaseline(again.id))
        assertEquals(listOf(again.id), repo.photosFor(sessionId).map { it.id })
        assertEquals(0, repo.groupsFor(sessionId).size)
    }

    @Test fun photoThatCannotBeLinedUpRecordsNoHits() = runTest {
        val sessionId = shootNcSession()
        process(repo.addPhoto(sessionId, scopePhoto(1)).id)
        // Corners placed by hand on plain wood: nothing there matches the target.
        val wood = repo.addPhoto(sessionId, resource("wood_only.jpg").absolutePath)
        val corner = Quad(Vec2(10.0, 10.0), Vec2(300.0, 10.0), Vec2(300.0, 300.0), Vec2(10.0, 300.0))
        assertEquals(0, (process(wood.id, manualQuad = corner, next = five) as ProcessResult.NewGroup).found)
    }

    @Test fun noPaperMarksPhotoFailed() = runTest {
        val sessionId = repo.createSession(Session(gunId = 1, targetId = Targets.BC27_12x18.id, distanceM = 9.144, startedAt = 0))
        val p = repo.addPhoto(sessionId, resource("wood_only.jpg").absolutePath)
        assertEquals(ProcessResult.NoPaper(p.id), process(p.id))
        assertEquals(PhotoStatus.FAILED, repo.getPhoto(p.id)!!.status)
    }

    private suspend fun newSession(): Long {
        val gunId = repo.saveGun(Gun(name = "Trail", caliberMm = 4.5))
        return repo.createSession(Session(gunId = gunId, targetId = Targets.BC27_12x18.id, distanceM = 9.144, startedAt = 0))
    }

    private val five = NextGroupSettings(shooterId = 1, ammoId = 1, distanceM = 9.144, aim = Targets.BC27_12x18.aimPoint, shotsFired = 5)

    // Review finding C1: a failed photo must not let the next group absorb its holes, and must still record its group.
    @Test fun failedPhotoKeepsItsGroupAndNextGroupDoesNotMixHoles() = runTest {
        val sessionId = newSession()
        process(repo.addPhoto(sessionId, shots[0].absolutePath).id)
        val bad = repo.addPhoto(sessionId, resource("wood_only.jpg").absolutePath)
        assertEquals(ProcessResult.NoPaper(bad.id), process(bad.id, next = five))
        val p2 = repo.addPhoto(sessionId, shots[2].absolutePath)
        process(p2.id, next = five)

        val groups = repo.groupsFor(sessionId)
        assertEquals(2, groups.size)
        assertEquals(0, repo.holesFor(repo.groupForPhoto(bad.id)!!.id).size)
        assertEquals(0, repo.holesFor(repo.groupForPhoto(p2.id)!!.id).size) // no clean previous photo to compare with
    }

    // Review finding I1 + C1 (baseline failed): fixing an earlier photo re-runs the later ones.
    @Test fun reprocessingEarlierPhotoRefreshesLaterGroups() = runTest {
        val sessionId = newSession()
        val p0 = repo.addPhoto(sessionId, shots[0].absolutePath)
        val p1 = repo.addPhoto(sessionId, shots[1].absolutePath)
        process(p1.id, next = five) // baseline not processed yet: group created, nothing detected
        val groupId = repo.groupForPhoto(p1.id)!!.id
        assertEquals(0, repo.holesFor(groupId).size)

        process.reprocessFrom(p0.id)
        assertEquals(groupId, repo.groupForPhoto(p1.id)!!.id)
        assertTrue(repo.holesFor(groupId).size >= 3)
    }

    // Review finding I2: re-processing a group keeps that group's own shot count.
    @Test fun reprocessUsesGroupsOwnSettings() = runTest {
        val sessionId = newSession()
        process(repo.addPhoto(sessionId, shots[0].absolutePath).id)
        val p1 = repo.addPhoto(sessionId, shots[1].absolutePath)
        process(p1.id, next = five)
        val again = process(p1.id, next = five.copy(shotsFired = 10)) as ProcessResult.NewGroup
        assertEquals(5, again.expected)
    }

    // Review finding I3: two runs on the same photo at once make one group.
    @Test fun concurrentProcessingCreatesOneGroup() = runTest {
        val sessionId = newSession()
        process(repo.addPhoto(sessionId, shots[0].absolutePath).id)
        val p1 = repo.addPhoto(sessionId, shots[1].absolutePath)
        val a = async { process(p1.id, next = five) }
        val b = async { process(p1.id, next = five) }
        a.await(); b.await()
        assertEquals(1, repo.groupsFor(sessionId).size)
    }

    // Review finding I4: a photo left PROCESSED without its group (killed mid-way) is finished on resume.
    @Test fun pendingFinishesProcessedPhotoWithoutGroup() = runTest {
        val sessionId = newSession()
        process(repo.addPhoto(sessionId, shots[0].absolutePath).id)
        val p1 = repo.addPhoto(sessionId, shots[1].absolutePath)
        repo.markProcessed(p1.id, "/missing.jpg", "[]")
        process.processPending(sessionId)
        assertTrue(repo.groupForPhoto(p1.id) != null)
    }

    // Review finding I5: an unreadable file fails the photo instead of throwing.
    @Test fun unreadableImageMarksFailedInsteadOfThrowing() = runTest {
        val sessionId = newSession()
        val junk = File.createTempFile("junk", ".jpg").apply { writeText("not an image") }
        val p = repo.addPhoto(sessionId, junk.absolutePath)
        assertEquals(ProcessResult.NoPaper(p.id), process(p.id))
        assertEquals(PhotoStatus.FAILED, repo.getPhoto(p.id)!!.status)
    }

    @Test fun redetectUsesTheGroupsEditedShotCountAndKeepsManualHoles() = runTest {
        val sessionId = newSession()
        process(repo.addPhoto(sessionId, shots[0].absolutePath).id)
        val p1 = repo.addPhoto(sessionId, shots[1].absolutePath)
        val first = process(p1.id, next = five.copy(shotsFired = 2)) as ProcessResult.NewGroup
        assertTrue("found ${first.found}", first.found <= 2)
        val group = repo.groupForPhoto(p1.id)!!
        repo.addManualHole(group.id, com.dleon86.shotdelta.domain.Vec2(20.0, 20.0))

        repo.updateGroup(group.copy(shotsFired = 5))
        val again = process.redetect(p1.id) as ProcessResult.NewGroup

        assertEquals(5, again.expected)
        assertTrue("found ${again.found}", again.found in 4..5)
        assertTrue(repo.holesFor(group.id).any { it.xMm == 20.0 && it.yMm == 20.0 })
    }

    // A duplicate import: deleting it re-runs the next photo against the one before the duplicate.
    @Test fun deletingADuplicatePhotoReprocessesTheRest() = runTest {
        val sessionId = newSession()
        process(repo.addPhoto(sessionId, shots[0].absolutePath).id)
        process(repo.addPhoto(sessionId, shots[1].absolutePath).id, next = five)
        val duplicate = repo.addPhoto(sessionId, shots[1].absolutePath)
        process(duplicate.id, next = five)
        val p3 = repo.addPhoto(sessionId, shots[2].absolutePath)
        process(p3.id, next = five)

        process.deletePhoto(duplicate.id)

        val photos = repo.photosFor(sessionId)
        assertEquals(listOf(0, 1, 2), photos.map { it.index })
        assertTrue(photos.all { it.status == PhotoStatus.PROCESSED })
        assertEquals(store.rectifiedFile(sessionId, 2).absolutePath, repo.getPhoto(p3.id)!!.rectifiedPath)
        val last = repo.groupForPhoto(p3.id)!!
        assertEquals(2, last.index)
        assertTrue("found ${repo.holesFor(last.id).size}", repo.holesFor(last.id).size >= 3)
        // Only files in the app's own photo folder are deleted, never a file it merely points at.
        assertTrue(shots[1].exists())
    }

    @Test fun deletingASessionRemovesItsFolderButNotOutsideFiles() = runTest {
        val sessionId = newSession()
        process(repo.addPhoto(sessionId, shots[0].absolutePath).id)
        process(repo.addPhoto(sessionId, shots[1].absolutePath).id, next = five)
        val folder = store.rectifiedFile(sessionId, 0).parentFile!!
        assertTrue(folder.exists())

        process.deleteSession(sessionId)

        assertTrue(!folder.exists())
        assertTrue(shots[0].exists())
        assertEquals(null, repo.getSession(sessionId))
    }
}
