package com.dleon86.shotdelta.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.dleon86.shotdelta.domain.UnitSystem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/** What the session screen draws on the target. [enabled] is the master switch over the rest. */
data class OverlayLayers(
    val enabled: Boolean = true,
    val center: Boolean = true,
    val box: Boolean = true,
    val holes: Boolean = true,
    val aim: Boolean = true,
)

/** Small app preferences. Only display settings live here; recorded data never depends on them. */
class SettingsStore(private val context: Context) {
    private val unitKey = stringPreferencesKey("unit_system")
    private val colorblindKey = booleanPreferencesKey("colorblind")
    private val overlayEnabledKey = booleanPreferencesKey("overlay_enabled")
    private val overlayCenterKey = booleanPreferencesKey("overlay_center")
    private val overlayBoxKey = booleanPreferencesKey("overlay_box")
    private val overlayHolesKey = booleanPreferencesKey("overlay_holes")
    private val overlayAimKey = booleanPreferencesKey("overlay_aim")

    val unitSystem: Flow<UnitSystem> = context.dataStore.data.map { prefs ->
        prefs[unitKey]?.let { runCatching { UnitSystem.valueOf(it) }.getOrNull() } ?: UnitSystem.IMPERIAL
    }

    suspend fun setUnitSystem(system: UnitSystem) {
        context.dataStore.edit { it[unitKey] = system.name }
    }

    val colorblind: Flow<Boolean> = context.dataStore.data.map { it[colorblindKey] ?: false }

    suspend fun setColorblind(on: Boolean) {
        context.dataStore.edit { it[colorblindKey] = on }
    }

    val overlayLayers: Flow<OverlayLayers> = context.dataStore.data.map { prefs ->
        OverlayLayers(
            enabled = prefs[overlayEnabledKey] ?: true,
            center = prefs[overlayCenterKey] ?: true,
            box = prefs[overlayBoxKey] ?: true,
            holes = prefs[overlayHolesKey] ?: true,
            aim = prefs[overlayAimKey] ?: true,
        )
    }

    suspend fun setOverlayLayers(layers: OverlayLayers) {
        context.dataStore.edit {
            it[overlayEnabledKey] = layers.enabled
            it[overlayCenterKey] = layers.center
            it[overlayBoxKey] = layers.box
            it[overlayHolesKey] = layers.holes
            it[overlayAimKey] = layers.aim
        }
    }
}
