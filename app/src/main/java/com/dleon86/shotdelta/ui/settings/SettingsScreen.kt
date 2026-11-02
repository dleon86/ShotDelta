package com.dleon86.shotdelta.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dleon86.shotdelta.domain.UnitSystem
import com.dleon86.shotdelta.ui.ScreenScaffold
import com.dleon86.shotdelta.ui.appContainer
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val settings = appContainer().settings
    val scope = rememberCoroutineScope()
    val units by settings.unitSystem.collectAsStateWithLifecycle(UnitSystem.IMPERIAL)
    val colorblind by settings.colorblind.collectAsStateWithLifecycle(false)

    ScreenScaffold(title = "Settings", onBack = onBack) { padding ->
        Column(Modifier.padding(padding).padding(16.dp)) {
            Text("Units", style = MaterialTheme.typography.titleMedium)
            Text("Changes how values are shown. Recorded data isn't affected.", style = MaterialTheme.typography.bodySmall)
            SingleChoiceSegmentedButtonRow(Modifier.padding(top = 8.dp)) {
                UnitSystem.entries.forEachIndexed { i, system ->
                    SegmentedButton(
                        selected = units == system,
                        onClick = { scope.launch { settings.setUnitSystem(system) } },
                        shape = SegmentedButtonDefaults.itemShape(i, UnitSystem.entries.size),
                    ) { Text(if (system == UnitSystem.IMPERIAL) "Imperial (in, yd)" else "Metric (mm, m)") }
                }
            }

            Row(Modifier.fillMaxWidth().padding(top = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Colorblind-friendly colors", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Switch(colorblind, { scope.launch { settings.setColorblind(it) } })
            }
            Text("Uses colors that stay distinct with any common color blindness, and gives each group its own marker shape.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}
