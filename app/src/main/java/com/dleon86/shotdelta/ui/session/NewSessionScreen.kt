package com.dleon86.shotdelta.ui.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dleon86.shotdelta.data.Ammo
import com.dleon86.shotdelta.data.Gun
import com.dleon86.shotdelta.data.Session
import com.dleon86.shotdelta.data.Shooter
import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.UnitSystem
import com.dleon86.shotdelta.domain.distanceFieldText
import com.dleon86.shotdelta.domain.parseDistance
import com.dleon86.shotdelta.process.NextGroupSettings
import com.dleon86.shotdelta.ui.PickerButton
import com.dleon86.shotdelta.ui.ScreenScaffold
import com.dleon86.shotdelta.ui.appContainer
import kotlinx.coroutines.launch

/** Pick the gun, ammo, shooter, target and distance, then go take the baseline photo. */
@Composable
fun NewSessionScreen(onBack: () -> Unit, onStarted: (Long) -> Unit) {
    val container = appContainer()
    val repo = container.repository
    val scope = rememberCoroutineScope()
    val guns by repo.observeGuns().collectAsStateWithLifecycle(emptyList())
    val ammo by repo.observeAmmo().collectAsStateWithLifecycle(emptyList())
    val shooters by repo.observeShooters().collectAsStateWithLifecycle(emptyList())
    val units by container.settings.unitSystem.collectAsStateWithLifecycle(UnitSystem.IMPERIAL)

    var gun by remember { mutableStateOf<Gun?>(null) }
    var pellet by remember { mutableStateOf<Ammo?>(null) }
    var shooter by remember { mutableStateOf<Shooter?>(null) }
    var distanceText by remember { mutableStateOf("10") }
    var distanceEdited by remember { mutableStateOf(false) }
    val sessions by repo.observeSessions().collectAsStateWithLifecycle(emptyList())
    var fresh by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf(Targets.BC27_12x18) }
    var targetPicked by remember { mutableStateOf(false) }

    // Start from the last session's distance and target: they rarely change.
    LaunchedEffect(sessions, units) {
        val last = sessions.firstOrNull()?.session
        if (!distanceEdited && last != null) distanceText = distanceFieldText(last.distanceM, units)
        if (!targetPicked && last != null) target = Targets.byId(last.targetId)
    }

    LaunchedEffect(guns, ammo, shooters) {
        if (gun == null) gun = guns.firstOrNull()
        if (pellet == null) pellet = ammo.firstOrNull()
        if (shooter == null) shooter = shooters.firstOrNull()
    }

    ScreenScaffold(title = "New session", onBack = onBack) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PickerButton("Gun", guns, gun, { it.name }, { gun = it })
            PickerButton("Ammo", ammo, pellet, { it.name }, { pellet = it })
            PickerButton("Shooter", shooters, shooter, { it.name }, { shooter = it })
            PickerButton("Target", Targets.all, target, { it.name }, { target = it; targetPicked = true })
            OutlinedTextField(
                distanceText,
                { distanceText = it; distanceEdited = true; error = null },
                label = { Text(if (units == UnitSystem.IMPERIAL) "Distance (yards)" else "Distance (meters)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                isError = error != null,
                supportingText = { error?.let { Text(it) } },
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Sheet", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = fresh, onClick = { fresh = true }, label = { Text("Fresh sheet") })
                FilterChip(selected = !fresh, onClick = { fresh = false }, label = { Text("Already shot") })
            }
            Text(
                "Either way, the first photo is the baseline. Holes already on the sheet are ignored.",
                style = MaterialTheme.typography.bodySmall,
            )
            Button(
                onClick = {
                    val distance = parseDistance(distanceText, units)
                    val g = gun
                    when {
                        distance == null -> error = "Enter a distance greater than 0"
                        g == null -> error = "Add a gun first"
                        else -> scope.launch {
                            val id = repo.createSession(
                                Session(gunId = g.id, targetId = target.id, distanceM = distance,
                                    startedAt = System.currentTimeMillis(), freshSheet = fresh),
                            )
                            container.nextGroups[id] = NextGroupSettings(
                                shooterId = shooter?.id ?: 0, ammoId = pellet?.id ?: 0,
                                distanceM = distance, aim = target.aimPoint, shotsFired = 5,
                            )
                            onStarted(id)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Start and take baseline photo") }
        }
    }
}
