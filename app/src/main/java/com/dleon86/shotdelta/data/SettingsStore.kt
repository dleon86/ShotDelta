package com.dleon86.shotdelta.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dleon86.shotdelta.domain.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/** Small app preferences. Only display settings live here; recorded data never depends on them. */
class SettingsStore(private val context: Context) {
    private val unitKey = stringPreferencesKey("unit_system")

    val unitSystem: Flow<UnitSystem> = context.dataStore.data.map { prefs ->
        prefs[unitKey]?.let { runCatching { UnitSystem.valueOf(it) }.getOrNull() } ?: UnitSystem.IMPERIAL
    }

    suspend fun setUnitSystem(system: UnitSystem) {
        context.dataStore.edit { it[unitKey] = system.name }
    }
}
