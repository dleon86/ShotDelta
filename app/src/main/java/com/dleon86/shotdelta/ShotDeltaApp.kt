package com.dleon86.shotdelta

import android.app.Application
import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.opencv.android.OpenCVLoader

class ShotDeltaApp : Application() {
    lateinit var container: AppContainer
        private set

    /** For work that should outlive a single screen, like processing a photo after capture. */
    val appScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default +
            // A failure in background work is logged rather than crashing the app.
            CoroutineExceptionHandler { _, e -> Log.e(TAG, "Background work failed", e) },
    )

    override fun onCreate() {
        super.onCreate()
        // Loads the native OpenCV library bundled in the AAR. Must happen before any org.opencv call.
        val loaded = OpenCVLoader.initLocal()
        Log.i(TAG, "OpenCV loaded: $loaded")
        container = AppContainer(this)
        appScope.launch { container.repository.seedIfEmpty() }
    }

    companion object {
        const val TAG = "ShotDelta"
    }
}
