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

    @Test fun noPaperMarksPhotoFailed() = runTest {
        val sessionId = repo.createSession(Session(gunId = 1, targetId = Targets.BC27_12x18.id, distanceM = 9.144, startedAt = 0))
        val p = repo.addPhoto(sessionId, resource("wood_only.jpg").absolutePath)
        assertEquals(ProcessResult.NoPaper(p.id), process(p.id))
        assertEquals(PhotoStatus.FAILED, repo.getPhoto(p.id)!!.status)
    }
}
