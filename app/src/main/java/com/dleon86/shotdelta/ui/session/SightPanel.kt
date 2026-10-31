package com.dleon86.shotdelta.ui.session

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.dleon86.shotdelta.data.Gun
import com.dleon86.shotdelta.data.SightZero
import com.dleon86.shotdelta.domain.ScopeKnob
import com.dleon86.shotdelta.domain.Turn
import com.dleon86.shotdelta.domain.applyTurn
import com.dleon86.shotdelta.ui.Stepper

/**
 * Scope adjustments between groups. The user turns a knob and records the clicks here; the app
 * tracks the absolute count and shows what the dial should now read as a quick check.
 */
@Composable
fun SightPanel(
    gun: Gun,
    zero: SightZero?,
    onClicksChanged: (windage: Int, elevation: Int) -> Unit,
    onMarkZero: (windage: Int, elevation: Int) -> Unit,
) {
    var fixing by remember { mutableStateOf<String?>(null) } // "W" or "E"
    var confirmingZero by remember { mutableStateOf(false) }
    val perTurn = gun.clicksPerTurn
    val upCw = gun.dialNumbersUpClockwise
    val refW = zero?.windageClicks ?: gun.windageHome
    val refE = zero?.elevationClicks ?: gun.elevationHome

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Scope", style = MaterialTheme.typography.titleMedium)
        KnobRow(
            label = "Windage",
            dial = ScopeKnob.dialReading(gun.windageClicks, perTurn),
            onCcw = { onClicksChanged(applyTurn(gun.windageClicks, Turn.CCW, 1, upCw), gun.elevationClicks) },
            onCw = { onClicksChanged(applyTurn(gun.windageClicks, Turn.CW, 1, upCw), gun.elevationClicks) },
            onMismatch = { fixing = "W" },
        )
        KnobRow(
            label = "Elevation",
            dial = ScopeKnob.dialReading(gun.elevationClicks, perTurn),
            onCcw = { onClicksChanged(gun.windageClicks, applyTurn(gun.elevationClicks, Turn.CCW, 1, upCw)) },
            onCw = { onClicksChanged(gun.windageClicks, applyTurn(gun.elevationClicks, Turn.CW, 1, upCw)) },
            onMismatch = { fixing = "E" },
        )
        Text(
            "${if (zero != null) "From zero" else "From start"}: windage ${signed(ScopeKnob.relative(gun.windageClicks, refW))}, " +
                "elevation ${signed(ScopeKnob.relative(gun.elevationClicks, refE))} clicks " +
                "(+ is toward higher numbers, ${if (upCw) "clockwise" else "counter-clockwise"})",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(onClick = { confirmingZero = true }) { Text("Mark as zero") }
    }

    fixing?.let { knob ->
        DialReadingDialog(
            title = if (knob == "W") "What does the windage dial read?" else "What does the elevation dial read?",
            initial = ScopeKnob.dialReading(if (knob == "W") gun.windageClicks else gun.elevationClicks, perTurn),
            onDismiss = { fixing = null },
            onConfirm = { reading ->
                if (knob == "W") onClicksChanged(ScopeKnob.correctToReading(gun.windageClicks, reading, perTurn), gun.elevationClicks)
                else onClicksChanged(gun.windageClicks, ScopeKnob.correctToReading(gun.elevationClicks, reading, perTurn))
                fixing = null
            },
        )
    }

    if (confirmingZero) {
        var w by remember { mutableStateOf(ScopeKnob.dialReading(gun.windageClicks, perTurn)) }
        var e by remember { mutableStateOf(ScopeKnob.dialReading(gun.elevationClicks, perTurn)) }
        AlertDialog(
            onDismissRequest = { confirmingZero = false },
            title = { Text("Mark as zero") },
            text = {
                Column {
                    Text("Check the dials match the scope, then save this as your zero for this gun, ammo and distance.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Windage", Modifier.weight(1f))
                        Stepper(w.toString(), { w = Math.floorMod(w - 1, perTurn) }, { w = (w + 1) % perTurn })
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Elevation", Modifier.weight(1f))
                        Stepper(e.toString(), { e = Math.floorMod(e - 1, perTurn) }, { e = (e + 1) % perTurn })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onMarkZero(
                        ScopeKnob.correctToReading(gun.windageClicks, w, perTurn),
                        ScopeKnob.correctToReading(gun.elevationClicks, e, perTurn),
                    )
                    confirmingZero = false
                }) { Text("Save zero") }
            },
            dismissButton = { TextButton(onClick = { confirmingZero = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun KnobRow(label: String, dial: Int, onCcw: () -> Unit, onCw: () -> Unit, onMismatch: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label)
            Text("Dial should read $dial", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = onMismatch) { Text("Doesn't match") }
        Stepper("CCW · CW", onMinus = onCcw, onPlus = onCw)
    }
}

@Composable
private fun DialReadingDialog(title: String, initial: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    var reading by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Stepper(reading.toString(), { reading = Math.floorMod(reading - 1, 10) }, { reading = (reading + 1) % 10 }) },
        confirmButton = { TextButton(onClick = { onConfirm(reading) }) { Text("Update") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun signed(n: Int) = if (n > 0) "+$n" else n.toString()
