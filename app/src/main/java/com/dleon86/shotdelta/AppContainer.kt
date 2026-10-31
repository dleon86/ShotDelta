package com.dleon86.shotdelta

import android.content.Context
import com.dleon86.shotdelta.data.PhotoStore
import com.dleon86.shotdelta.data.SettingsStore
import com.dleon86.shotdelta.data.ShotDeltaDatabase
import com.dleon86.shotdelta.data.ShotRepository
import com.dleon86.shotdelta.process.NextGroupSettings
import com.dleon86.shotdelta.process.ProcessPhoto

/**
 * Hand-written dependency wiring: one instance of each long-lived object for the whole app.
 * Screens get what they need from here (see [ShotDeltaApp.container]), no DI framework involved.
 */
class AppContainer(context: Context) {
    private val db = ShotDeltaDatabase.create(context)
    val repository = ShotRepository(db)
    val photoStore = PhotoStore(context.filesDir)
    val settings = SettingsStore(context)
    val processPhoto = ProcessPhoto(repository, photoStore)

    /**
     * What the user picked for the next group, per session. Kept here (in memory) so it survives
     * moving between the session and camera screens; the group itself is saved once its photo is.
     */
    val nextGroups = mutableMapOf<Long, NextGroupSettings>()
}
