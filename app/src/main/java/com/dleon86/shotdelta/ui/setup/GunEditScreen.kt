package com.dleon86.shotdelta.ui.setup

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.dleon86.shotdelta.data.Gun
import com.dleon86.shotdelta.domain.ScopeKnob
import com.dleon86.shotdelta.ui.ScreenScaffold
import com.dleon86.shotdelta.ui.Stepper
import com.dleon86.shotdelta.ui.appContainer
import kotlinx.coroutines.launch

/**
 * Add or edit a gun. The dial readings are what the scope's windage and elevation knobs show
 * right now; saving makes that the gun's starting ("home") position for relative clicks.
 */
@Composable
fun GunEditScreen(gunId: Long, onDone: () -> Unit) {
    val repo = appContainer().repository
    val scope = rememberCoroutineScope()

    var loaded by remember { mutableStateOf<Gun?>(null) }
    var name by remember { mutableStateOf("") }
    var caliber by remember { mutableStateOf("4.5") }
    var scopeDesc by remember { mutableStateOf("") }
    var clickValue by remember { mutableStateOf("") }
    var windageDial by remember { mutableStateOf(0) }
    var elevationDial by remember { mutableStateOf(0) }
    var numbersUpClockwise by remember { mutableStateOf(false) }

    LaunchedEffect(gunId) {
        val g = if (gunId == 0L) null else repo.getGun(gunId)
        loaded = g
        if (g != null) {
            name = g.name
            caliber = g.caliberMm.toString()
            scopeDesc = g.scopeDescription
            clickValue = g.clickValueMoa?.toString() ?: ""
            windageDial = ScopeKnob.dialReading(g.windageClicks, g.clicksPerTurn)
            elevationDial = ScopeKnob.dialReading(g.elevationClicks, g.clicksPerTurn)
            numbersUpClockwise = g.dialNumbersUpClockwise
        }
    }

    ScreenScaffold(title = if (gunId == 0L) "Add gun" else "Edit gun", onBack = onDone) { padding ->
        Column(
            Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                caliber, { caliber = it }, label = { Text("Caliber (mm): 4.5 for .177, 5.5 for .22") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(scopeDesc, { scopeDesc = it }, label = { Text("Scope") }, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                clickValue, { clickValue = it }, label = { Text("Click value in MOA (optional, e.g. 0.25)") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
            )

            Text("Dial readings", style = MaterialTheme.typography.titleMedium)
            Text(
                "Enter the number each knob shows right now. Clicks are counted from here.",
                style = MaterialTheme.typography.bodySmall,
            )
            DialRow("Windage", windageDial) { windageDial = it }
            DialRow("Elevation", elevationDial) { elevationDial = it }
            Text("The numbers go up when the knob turns", style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = numbersUpClockwise, onClick = { numbersUpClockwise = true }, label = { Text("Clockwise") })
                FilterChip(selected = !numbersUpClockwise, onClick = { numbersUpClockwise = false }, label = { Text("Counter-clockwise") })
            }

            Button(
                onClick = {
                    scope.launch {
                        val base = loaded ?: Gun(name = name, caliberMm = 4.5)
                        val perTurn = base.clicksPerTurn
                        // Keep the absolute count if the dial already agrees; otherwise snap to the reading.
                        val w = ScopeKnob.correctToReading(base.windageClicks, windageDial, perTurn)
                        val e = ScopeKnob.correctToReading(base.elevationClicks, elevationDial, perTurn)
                        val dialsChanged = loaded == null || w != base.windageClicks || e != base.elevationClicks
                        repo.saveGun(
                            base.copy(
                                name = name.ifBlank { "Gun" },
                                makeModel = base.makeModel.ifBlank { name },
                                caliberMm = caliber.toDoubleOrNull() ?: base.caliberMm,
                                scopeDescription = scopeDesc,
                                clickValueMoa = clickValue.toDoubleOrNull(),
                                windageClicks = w,
                                elevationClicks = e,
                                windageHome = if (dialsChanged) w else base.windageHome,
                                elevationHome = if (dialsChanged) e else base.elevationHome,
                                dialNumbersUpClockwise = numbersUpClockwise,
                            ),
                        )
                        onDone()
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Save") }
        }
    }
}

@Composable
private fun DialRow(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Stepper(value.toString(), onMinus = { onChange(Math.floorMod(value - 1, 10)) }, onPlus = { onChange((value + 1) % 10) })
    }
}
