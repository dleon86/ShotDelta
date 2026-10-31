package com.dleon86.shotdelta

import android.app.Application
import android.util.Log
import org.opencv.android.OpenCVLoader

class ShotDeltaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Loads the native OpenCV library bundled in the AAR. Must happen before any org.opencv call.
        val loaded = OpenCVLoader.initLocal()
        Log.i(TAG, "OpenCV loaded: $loaded")
    }

    companion object {
        const val TAG = "ShotDelta"
    }
}
