package com.dleon86.shotdelta.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dleon86.shotdelta.data.SessionSummary
import com.dleon86.shotdelta.ui.ScreenScaffold
import com.dleon86.shotdelta.ui.appContainer
import com.dleon86.shotdelta.ui.rememberBitmap
import java.text.DateFormat
import java.util.Date

@Composable
fun HomeScreen(
    onNewSession: () -> Unit,
    onOpenSession: (Long) -> Unit,
    onGuns: () -> Unit,
    onAmmo: () -> Unit,
    onShooters: () -> Unit,
    onSettings: () -> Unit,
) {
    val sessions by appContainer().repository.observeSessions().collectAsStateWithLifecycle(emptyList())

    ScreenScaffold(title = "ShotDelta", onBack = null) { padding ->
        LazyColumn(Modifier.padding(padding).padding(horizontal = 16.dp)) {
            item {
                Button(onClick = onNewSession, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("New session")
                }
                Spacer(Modifier.height(16.dp))
            }
            if (sessions.isNotEmpty()) {
                item { Text("Continue session", style = MaterialTheme.typography.titleMedium) }
                items(sessions, key = { it.session.id }) { s ->
                    SessionCard(s, onClick = { onOpenSession(s.session.id) })
                }
            }
            item {
                Spacer(Modifier.height(16.dp))
                HorizontalDivider()
                NavRow("Guns", onGuns)
                NavRow("Ammo", onAmmo)
                NavRow("Shooters", onShooters)
                NavRow("Settings", onSettings)
            }
        }
    }
}

@Composable
private fun SessionCard(s: SessionSummary, onClick: () -> Unit) {
    val thumb by rememberBitmap(s.latestImagePath, maxSide = 256)
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp, 84.dp)) {
                thumb?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop) }
            }
            Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(s.session.startedAt)))
                Text(s.gunName, style = MaterialTheme.typography.bodySmall)
                Text("${s.groupCount} groups", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun NavRow(label: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}
