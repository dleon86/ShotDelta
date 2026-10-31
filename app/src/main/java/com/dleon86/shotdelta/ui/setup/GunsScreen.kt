package com.dleon86.shotdelta.ui.setup

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dleon86.shotdelta.domain.ScopeKnob
import com.dleon86.shotdelta.ui.ScreenScaffold
import com.dleon86.shotdelta.ui.appContainer

@Composable
fun GunsScreen(onBack: () -> Unit, onEdit: (Long) -> Unit) {
    val guns by appContainer().repository.observeGuns().collectAsStateWithLifecycle(emptyList())
    ScreenScaffold(
        title = "Guns",
        onBack = onBack,
        floatingActionButton = {
            FloatingActionButton(onClick = { onEdit(0) }) { Icon(Icons.Default.Add, contentDescription = "Add gun") }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding)) {
            items(guns, key = { it.id }) { gun ->
                ListItem(
                    headlineContent = { Text(gun.name) },
                    supportingContent = {
                        Text(
                            "Windage dial ${ScopeKnob.dialReading(gun.windageClicks, gun.clicksPerTurn)} · " +
                                "Elevation dial ${ScopeKnob.dialReading(gun.elevationClicks, gun.clicksPerTurn)}",
                        )
                    },
                    modifier = Modifier.clickable { onEdit(gun.id) },
                )
            }
        }
    }
}
