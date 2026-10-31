package com.dleon86.shotdelta.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.dleon86.shotdelta.domain.UnitSystem
import com.dleon86.shotdelta.domain.distanceFieldText
import com.dleon86.shotdelta.domain.parseDistance

/** A button showing the current choice; tapping it opens a menu of [options]. */
@Composable
fun <T> PickerButton(
    label: String,
    options: List<T>,
    selected: T?,
    name: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }) {
            Text("$label: ${selected?.let(name) ?: "—"}")
            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(name(option)) }, onClick = { onSelect(option); open = false })
            }
        }
    }
}

/**
 * A distance typed in the user's units (yards or meters). Calls [onChange] in meters whenever the
 * text is a valid distance, so there's no separate save step; invalid text just isn't saved.
 */
@Composable
fun DistanceField(distanceM: Double, units: UnitSystem, onChange: (Double) -> Unit, modifier: Modifier = Modifier) {
    // Re-seeded when the stored value or the units change, but not on every keystroke.
    var text by remember(units) { mutableStateOf(distanceFieldText(distanceM, units)) }
    val valid = parseDistance(text, units) != null
    OutlinedTextField(
        value = text,
        onValueChange = { t -> text = t; parseDistance(t, units)?.let(onChange) },
        label = { Text(if (units == UnitSystem.IMPERIAL) "Distance (yards)" else "Distance (meters)") },
        isError = !valid,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = modifier,
    )
}
