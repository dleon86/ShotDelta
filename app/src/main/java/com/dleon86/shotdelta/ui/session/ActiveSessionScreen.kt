package com.dleon86.shotdelta.ui.session

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dleon86.shotdelta.data.GroupWithHoles
import com.dleon86.shotdelta.data.PhotoStatus
import com.dleon86.shotdelta.data.SightZero
import com.dleon86.shotdelta.domain.GroupStats
import com.dleon86.shotdelta.domain.ScopeKnob
import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.UnitSystem
import com.dleon86.shotdelta.domain.Vec2
import com.dleon86.shotdelta.domain.computeGroupStats
import com.dleon86.shotdelta.domain.formatDistance
import com.dleon86.shotdelta.domain.formatLength
import com.dleon86.shotdelta.process.NextGroupSettings
import com.dleon86.shotdelta.process.ProcessResult
import com.dleon86.shotdelta.ui.DistanceField
import com.dleon86.shotdelta.ui.PickerButton
import com.dleon86.shotdelta.ui.ScreenScaffold
import com.dleon86.shotdelta.ui.Stepper
import com.dleon86.shotdelta.ui.appContainer
import com.dleon86.shotdelta.ui.shotDeltaApp
import com.dleon86.shotdelta.data.OverlayLayers
import com.dleon86.shotdelta.ui.theme.LocalMarks
import com.dleon86.shotdelta.ui.theme.drawHoleMark
import com.dleon86.shotdelta.ui.theme.drawMarkShape
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Checkbox
import androidx.compose.ui.graphics.drawscope.Fill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

/** Stats for a group, leaving out holes the shooter marked as their own mistake. */
fun GroupWithHoles.stats(): GroupStats? = computeGroupStats(
    holes.filter { !it.flyer }.map { Vec2(it.xMm, it.yMm) },
    Vec2(group.aimX, group.aimY),
    group.distanceM,
)

fun describeOffset(s: GroupStats, units: UnitSystem): String {
    val lr = if (s.rightMm >= 0) "right" else "left"
    val ud = if (s.upMm >= 0) "high" else "low"
    return "${formatLength(abs(s.rightMm), units)} $lr, ${formatLength(abs(s.upMm), units)} $ud"
}

fun describeSpread(s: GroupStats, units: UnitSystem): String =
    "spread ${formatLength(s.extremeSpreadMm, units)} (" +
        String.format(Locale.US, "%.1f MOA / %.2f mil", s.spreadMoa, s.spreadMil) + ")"

@Composable
fun ActiveSessionScreen(
    sessionId: Long,
    onBack: () -> Unit,
    onTakePhoto: () -> Unit,
    onRetakeBaseline: () -> Unit,
    onReview: (photoId: Long) -> Unit,
) {
    val container = appContainer()
    val app = shotDeltaApp()
    val repo = container.repository
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val detail by repo.observeSession(sessionId).collectAsStateWithLifecycle(null)
    val units by container.settings.unitSystem.collectAsStateWithLifecycle(UnitSystem.IMPERIAL)
    val ammoList by repo.observeAmmo().collectAsStateWithLifecycle(emptyList())
    val shooters by repo.observeShooters().collectAsStateWithLifecycle(emptyList())

    val overlay by container.settings.overlayLayers.collectAsStateWithLifecycle(OverlayLayers())
    var overlayMenuOpen by remember { mutableStateOf(false) }
    val marks = LocalMarks.current
    var settingAim by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var zeroVersion by remember { mutableIntStateOf(0) }
    var next by remember { mutableStateOf(container.nextGroups[sessionId]) }

    // Finish any photo that was saved but not processed (e.g. the app closed mid-way).
    LaunchedEffect(sessionId) {
        busy = true
        container.processPhoto.processPending(sessionId)
        busy = false
    }

    val d = detail ?: return
    val target = Targets.byId(d.session.targetId)
    val gun = d.gun

    // Default the next-group settings from the last group, or the session, once data has loaded.
    LaunchedEffect(d.session.id, ammoList, shooters) {
        if (next == null && (ammoList.isNotEmpty() || shooters.isNotEmpty())) {
            val last = d.groups.lastOrNull()?.group
            next = NextGroupSettings(
                shooterId = last?.shooterId ?: shooters.firstOrNull()?.id ?: 0,
                ammoId = last?.ammoId ?: ammoList.firstOrNull()?.id ?: 0,
                distanceM = last?.distanceM ?: d.session.distanceM,
                aim = last?.let { Vec2(it.aimX, it.aimY) } ?: target.aimPoint,
                shotsFired = last?.shotsFired ?: 5,
            )
        }
    }
    fun updateNext(n: NextGroupSettings) {
        next = n
        container.nextGroups[sessionId] = n
    }

    val zero by produceState<SightZero?>(null, gun?.id, next?.ammoId, next?.distanceM, zeroVersion) {
        val g = gun; val n = next
        value = if (g == null || n == null) null else repo.zeroFor(g.id, n.ammoId, n.distanceM)
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        app.appScope.launch {
            try {
                val file = container.photoStore.newOriginalFile(sessionId)
                val copied = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input -> file.outputStream().use { input.copyTo(it) } } != null
                }
                if (!copied) return@launch
                val photo = repo.addPhoto(sessionId, file.absolutePath)
                val result = container.processPhoto(photo.id, next = next)
                withContext(Dispatchers.Main) {
                    if (result !is ProcessResult.Baseline) onReview(photo.id)
                }
            } finally {
                withContext(Dispatchers.Main) { busy = false }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this session?") },
            text = {
                Text("Its ${d.groups.size} groups and ${d.photos.size} photos are deleted from the phone. This can't be undone.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    container.nextGroups.remove(sessionId)
                    app.appScope.launch { container.processPhoto.deleteSession(sessionId) }
                    onBack()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    val latest = d.photos.filter { it.rectifiedPath != null }.maxByOrNull { it.index }
    val hasBaseline = latest != null

    ScreenScaffold(
        title = "Session",
        onBack = onBack,
        actions = {
            IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, contentDescription = "More") }
            DropdownMenu(menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Import photo") },
                    onClick = {
                        menuOpen = false
                        importLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                )
                DropdownMenuItem(
                    text = { Text("Delete session") },
                    onClick = { menuOpen = false; confirmDelete = true },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            if (latest == null) {
                Box(Modifier.fillMaxWidth().height(200.dp).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                    Text("Take the baseline photo to start")
                }
            } else {
                TargetImage(
                    imagePath = latest.rectifiedPath,
                    target = target,
                    onTapMm = if (settingAim) { p ->
                        next?.let { updateNext(it.copy(aim = p)) }
                        settingAim = false
                    } else null,
                ) { map ->
                    if (overlay.enabled) d.groups.forEach { g ->
                        val color = marks.groupColor(g.group.index)
                        val pts = g.holes.map { Vec2(it.xMm, it.yMm) }
                        if (overlay.box) drawGroupBox(map, pts, color, marks.halo)
                        if (overlay.holes) g.holes.forEach { h ->
                            drawHoleMark(map.toScreen(Vec2(h.xMm, h.yMm)), map.mm(3.5), marks.groupShape(g.group.index), color, 3f, marks.halo)
                        }
                        if (overlay.center) g.stats()?.let { s ->
                            val c = map.toScreen(s.center)
                            if (marks.halo) {
                                drawLine(Color.Black, c.copy(x = c.x - map.mm(4.0)), c.copy(x = c.x + map.mm(4.0)), strokeWidth = 8f)
                                drawLine(Color.Black, c.copy(y = c.y - map.mm(4.0)), c.copy(y = c.y + map.mm(4.0)), strokeWidth = 8f)
                            }
                            drawLine(color, c.copy(x = c.x - map.mm(4.0)), c.copy(x = c.x + map.mm(4.0)), strokeWidth = 5f)
                            drawLine(color, c.copy(y = c.y - map.mm(4.0)), c.copy(y = c.y + map.mm(4.0)), strokeWidth = 5f)
                        }
                    }
                    if ((overlay.enabled && overlay.aim) || settingAim) next?.let { drawAim(map, it.aim, if (settingAim) marks.aimSetting else marks.aim, marks.halo) }
                }
            }

            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Analysis overlay", Modifier.weight(1f))
                    Box {
                        IconButton(onClick = { overlayMenuOpen = true }) {
                            Icon(Icons.Default.ArrowDropDown, contentDescription = "Choose what the overlay shows")
                        }
                        DropdownMenu(expanded = overlayMenuOpen, onDismissRequest = { overlayMenuOpen = false }) {
                            // The menu stays open on a tap, so several can be switched in one go.
                            fun setLayers(layers: OverlayLayers) { scope.launch { container.settings.setOverlayLayers(layers) } }
                            OverlayItem("Group center", overlay.center) { setLayers(overlay.copy(center = it)) }
                            OverlayItem("Group box", overlay.box) { setLayers(overlay.copy(box = it)) }
                            OverlayItem("Hole markers", overlay.holes) { setLayers(overlay.copy(holes = it)) }
                            OverlayItem("Aim point", overlay.aim) { setLayers(overlay.copy(aim = it)) }
                        }
                    }
                    Switch(overlay.enabled, { on -> scope.launch { container.settings.setOverlayLayers(overlay.copy(enabled = on)) } })
                }

                Button(onClick = onTakePhoto, enabled = !busy, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(if (hasBaseline) "Take photo" else "Take baseline photo")
                }
                // Only before the first group: after that, the baseline is what the hits were found against.
                if (d.photos.size == 1) {
                    OutlinedButton(onClick = onRetakeBaseline, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Retake baseline photo") }
                }

                // Photos where the target wasn't found and no group card leads to them (the baseline).
                d.photos.filter { it.status == PhotoStatus.FAILED && d.groups.none { g -> g.group.photoId == it.id } }.forEach { p ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (p.index == 0) "Baseline photo: target not found" else "Photo ${p.index}: target not found",
                                Modifier.weight(1f))
                            TextButton(onClick = { onReview(p.id) }) { Text("Fix corners") }
                        }
                    }
                }

                d.groups.forEach { g -> GroupCard(g, units, ammoList.associate { it.id to it.name }, shooters.associate { it.id to it.name },
                    gun?.clicksPerTurn ?: 10, onEdit = { onReview(g.group.photoId) },
                    onNotes = { notes -> scope.launch { repo.updateGroup(g.group.copy(notes = notes)) } }) }

                HorizontalDivider()
                Text(if (hasBaseline) "Next group" else "Baseline", style = MaterialTheme.typography.titleLarge)
                next?.let { n ->
                    if (hasBaseline) {
                        PickerButton("Ammo", ammoList, ammoList.find { it.id == n.ammoId }, { it.name }, { updateNext(n.copy(ammoId = it.id)) })
                        PickerButton("Shooter", shooters, shooters.find { it.id == n.shooterId }, { it.name }, { updateNext(n.copy(shooterId = it.id)) })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Shots", Modifier.weight(1f))
                            Stepper(n.shotsFired.toString(), { updateNext(n.copy(shotsFired = maxOf(1, n.shotsFired - 1))) },
                                { updateNext(n.copy(shotsFired = n.shotsFired + 1)) })
                        }
                        DistanceField(n.distanceM, units, onChange = { m ->
                            updateNext(n.copy(distanceM = m))
                            // The session remembers the latest distance, so the next session starts there.
                            scope.launch { repo.updateSession(d.session.copy(distanceM = m)) }
                        }, modifier = Modifier.fillMaxWidth())
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Aim point", Modifier.weight(1f))
                            FilterChip(selected = settingAim, onClick = { settingAim = !settingAim },
                                label = { Text(if (settingAim) "Tap the target" else "Set aim") })
                            TextButton(onClick = { updateNext(n.copy(aim = target.aimPoint)) }) { Text("Center") }
                        }
                    }
                }

                if (gun != null) SightPanel(
                    gun = gun,
                    zero = zero,
                    onClicksChanged = { w, e -> scope.launch { repo.updateGunClicks(gun.id, w, e) } },
                    onMarkZero = { w, e ->
                        scope.launch {
                            repo.updateGunClicks(gun.id, w, e)
                            val n = next
                            repo.saveZero(SightZero(gunId = gun.id, ammoId = n?.ammoId ?: 0, distanceM = n?.distanceM ?: d.session.distanceM,
                                windageClicks = w, elevationClicks = e, createdAt = System.currentTimeMillis()))
                            zeroVersion++
                        }
                    },
                )

                var notes by remember(d.session.id) { mutableStateOf(d.session.notes) }
                OutlinedTextField(notes, { notes = it; scope.launch { repo.updateSession(d.session.copy(notes = it)) } },
                    label = { Text("Session notes") }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun OverlayItem(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Checkbox(checked, onCheckedChange = null) },
        onClick = { onChange(!checked) },
    )
}

@Composable
private fun GroupCard(
    g: GroupWithHoles,
    units: UnitSystem,
    ammoNames: Map<Long, String>,
    shooterNames: Map<Long, String>,
    clicksPerTurn: Int,
    onEdit: () -> Unit,
    onNotes: (String) -> Unit,
) {
    val s = g.stats()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val marks = LocalMarks.current
                // On the card too, so a group's color and shape can be matched to its marks on the target.
                Canvas(Modifier.size(16.dp)) {
                    drawMarkShape(center, size.minDimension * 0.4f, marks.groupShape(g.group.index), marks.groupColor(g.group.index), Fill)
                    if (marks.halo) drawMarkShape(center, size.minDimension * 0.4f, marks.groupShape(g.group.index), Color.Black, Stroke(1.5.dp.toPx()))
                }
                Text("  Group ${g.group.index}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onEdit) { Text("Edit holes") }
            }
            Text("${shooterNames[g.group.shooterId] ?: "?"} · ${ammoNames[g.group.ammoId] ?: "?"} · " +
                "${formatDistance(g.group.distanceM, units)} · ${g.holes.size} of ${g.group.shotsFired} holes",
                style = MaterialTheme.typography.bodySmall)
            Text("Dials W ${ScopeKnob.dialReading(g.group.windageClicks, clicksPerTurn)} / E ${ScopeKnob.dialReading(g.group.elevationClicks, clicksPerTurn)}",
                style = MaterialTheme.typography.bodySmall)
            if (s != null) {
                Text(describeOffset(s, units))
                Text(describeSpread(s, units), style = MaterialTheme.typography.bodySmall)
            }
            var notes by remember(g.group.id) { mutableStateOf(g.group.notes) }
            OutlinedTextField(notes, { notes = it; onNotes(it) }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
        }
    }
}
