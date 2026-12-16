package com.dleon86.shotdelta.ui.review

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dleon86.shotdelta.data.Hole
import com.dleon86.shotdelta.data.Photo
import com.dleon86.shotdelta.data.ShotGroup
import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.UnitSystem
import com.dleon86.shotdelta.domain.Vec2
import com.dleon86.shotdelta.process.quadFromJson
import com.dleon86.shotdelta.ui.DistanceField
import com.dleon86.shotdelta.ui.ScreenScaffold
import com.dleon86.shotdelta.ui.Stepper
import com.dleon86.shotdelta.ui.appContainer
import com.dleon86.shotdelta.ui.rememberBitmap
import com.dleon86.shotdelta.ui.session.TargetMapper
import com.dleon86.shotdelta.ui.session.describeOffset
import com.dleon86.shotdelta.ui.session.describeSpread
import com.dleon86.shotdelta.ui.session.drawAim
import com.dleon86.shotdelta.ui.session.stats
import com.dleon86.shotdelta.ui.shotDeltaApp
import com.dleon86.shotdelta.ui.theme.LocalMarks
import com.dleon86.shotdelta.ui.theme.drawHoleMark
import kotlinx.coroutines.launch

/** Pick areas are measured on screen so they stay finger-sized at any zoom, but never under 6 mm of paper. */
private const val PICK_RADIUS_MM = 6.0
private val TAP_PICK_RADIUS = 12.dp // small, so a tap next to a hole can still add one
private val DRAG_PICK_RADIUS = 24.dp // generous: long-press is only for moving holes
private const val MAX_ZOOM = 8f

/**
 * Check and fix the group closed by [photoId]. Tap empty paper to add a hole, tap a hole to select
 * it (then delete it or mark it a flyer), long-press and drag to move one, with a magnifier above
 * your finger. Pinch to zoom. The group's shot count, distance and aim point can be corrected here
 * too, and the whole photo deleted (a duplicate import, say). Every edit is saved immediately.
 */
@Composable
fun ReviewScreen(photoId: Long, onDone: () -> Unit, onOpen: (photoId: Long) -> Unit) {
    val container = appContainer()
    val app = shotDeltaApp()
    val repo = container.repository
    val scope = rememberCoroutineScope()

    var reloads by remember { mutableIntStateOf(0) }
    var editingCorners by remember { mutableStateOf(false) }
    var settingAim by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmBaseline by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val photo by produceState<Photo?>(null, photoId, reloads) { value = repo.getPhoto(photoId) }
    val p = photo ?: return

    val detail by remember(p.sessionId) { repo.observeSession(p.sessionId) }.collectAsStateWithLifecycle(null)
    val units by container.settings.unitSystem.collectAsStateWithLifecycle(UnitSystem.IMPERIAL)
    val d = detail ?: return
    val target = Targets.byId(d.session.targetId)
    val mine = d.groups.find { it.group.photoId == photoId }
    val earlier = d.groups.filter { it.group.index < p.index }
    // Neighbors for previous/next: every photo in the session, the baseline included.
    val previousPhoto = d.photos.filter { it.index < p.index }.maxByOrNull { it.index }
    val nextPhoto = d.photos.filter { it.index > p.index }.minByOrNull { it.index }

    fun reprocess(quad: com.dleon86.shotdelta.vision.Quad) {
        busy = true
        app.appScope.launch {
            // Re-runs this photo and every later one, since they were aligned against it.
            container.processPhoto.reprocessFrom(photoId, manualQuad = quad)
            busy = false
            reloads++
        }
    }

    fun changeShots(group: ShotGroup, shots: Int) {
        busy = true
        app.appScope.launch {
            repo.updateGroup(group.copy(shotsFired = shots))
            // Look again with the new count; holes you placed or deleted by hand are kept as they are.
            container.processPhoto.redetect(photoId)
            busy = false
        }
    }

    if (confirmBaseline) {
        AlertDialog(
            onDismissRequest = { confirmBaseline = false },
            title = { Text("Use this as the baseline?") },
            text = {
                val count = d.photos.count { it.index < p.index }
                Text("For a sheet with no new shots on it yet. This group and the ${if (count == 1) "photo" else "$count photos"} before it are deleted, and later groups are checked again.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmBaseline = false
                    busy = true
                    app.appScope.launch {
                        container.processPhoto.makeBaseline(photoId)
                        busy = false
                        reloads++
                    }
                }) { Text("Use as baseline") }
            },
            dismissButton = { TextButton(onClick = { confirmBaseline = false }) { Text("Cancel") } },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(if (p.index == 0) "Delete the baseline photo?" else "Delete group ${p.index}?") },
            text = {
                Text(
                    if (p.index == 0) "The next photo becomes the baseline, and the group it recorded is removed."
                    else "This photo and its holes are removed. Later groups are renumbered and checked again.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    // Runs in the app's scope: re-checking the later photos outlives this screen.
                    app.appScope.launch { container.processPhoto.deletePhoto(photoId) }
                    onDone()
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    ScreenScaffold(
        title = mine?.let { "Group ${it.group.index} of ${d.groups.size}" } ?: "Baseline",
        onBack = onDone,
        actions = {
            IconButton(onClick = { previousPhoto?.let { onOpen(it.id) } }, enabled = previousPhoto != null && !busy) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous group")
            }
            IconButton(onClick = { nextPhoto?.let { onOpen(it.id) } }, enabled = nextPhoto != null && !busy) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next group")
            }
            IconButton(onClick = { confirmDelete = true }, enabled = !busy) {
                Icon(Icons.Default.Delete, contentDescription = "Delete photo")
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            if (editingCorners || p.rectifiedPath == null) {
                if (p.rectifiedPath == null && !editingCorners) {
                    Text("Couldn't find the target in this photo. Place the corners by hand.", Modifier.padding(16.dp))
                }
                CornerEditor(
                    originalPath = p.originalPath,
                    // Nothing found: start from the photo before, which is usually close.
                    initial = quadFromJson(p.quadJson) ?: quadFromJson(previousPhoto?.quadJson),
                    onApply = { editingCorners = false; reprocess(it) },
                    onCancel = { editingCorners = false },
                )
                return@Column
            }

            var selected by remember { mutableStateOf<Long?>(null) }
            if (mine != null) {
                val found = mine.holes.size
                val expected = mine.group.shotsFired
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Found $found of $expected", style = MaterialTheme.typography.titleMedium)
                    when {
                        settingAim -> AssistChip(onClick = {}, label = { Text("Tap where you aimed") })
                        found < expected -> AssistChip(onClick = {}, label = { Text("Tap where a hole is missing") })
                    }
                }
            }

            HoleEditorImage(
                imagePath = p.rectifiedPath,
                version = reloads,
                target = target,
                myHoles = mine?.holes.orEmpty(),
                myGroupIndex = mine?.group?.index ?: 1,
                otherHoles = earlier.flatMap { it.holes },
                aim = mine?.let { Vec2(it.group.aimX, it.group.aimY) },
                aimMode = settingAim,
                selected = selected,
                onSelect = { selected = it },
                onAdd = { pt -> mine?.let { g -> scope.launch { repo.addManualHole(g.group.id, pt) } } },
                onMove = { id, pt -> scope.launch { repo.moveHole(id, pt) } },
                onAim = { pt ->
                    settingAim = false
                    mine?.let { g -> scope.launch { repo.updateGroup(g.group.copy(aimX = pt.x, aimY = pt.y)) } }
                },
            )

            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val sel = mine?.holes?.find { it.id == selected }
                if (sel != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { scope.launch { repo.deleteHole(sel.id) }; selected = null }) { Text("Delete") }
                        FilterChip(selected = sel.flyer, onClick = { scope.launch { repo.setFlyer(sel.id, !sel.flyer) } },
                            label = { Text("Flyer (my fault)") })
                    }
                }
                mine?.stats()?.let { s ->
                    Text(describeOffset(s, units))
                    Text(describeSpread(s, units), style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { editingCorners = true }) { Text("Adjust corners") }
                    Button(onClick = onDone) { Text("Looks right") }
                }
                // Offered only while nothing has been hit, so it can't throw away recorded shots.
                if (mine != null && mine.holes.isEmpty() && earlier.all { it.holes.isEmpty() }) {
                    OutlinedButton(onClick = { confirmBaseline = true }, enabled = !busy) { Text("No shots yet: use as baseline") }
                }

                if (mine != null) {
                    val g = mine.group
                    HorizontalDivider()
                    Text("This group", style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Shots fired", Modifier.weight(1f))
                        Stepper(g.shotsFired.toString(),
                            onMinus = { if (!busy && g.shotsFired > 1) changeShots(g, g.shotsFired - 1) },
                            onPlus = { if (!busy) changeShots(g, g.shotsFired + 1) })
                    }
                    // Keyed on the group so the field re-seeds if a different group is shown.
                    androidx.compose.runtime.key(g.id) {
                        DistanceField(g.distanceM, units, onChange = { m -> scope.launch { repo.updateGroup(g.copy(distanceM = m)) } },
                            modifier = Modifier.fillMaxWidth())
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Aim point", Modifier.weight(1f))
                        FilterChip(selected = settingAim, onClick = { settingAim = !settingAim; selected = null },
                            label = { Text(if (settingAim) "Tap the target" else "Set aim") })
                        TextButton(onClick = { scope.launch { repo.updateGroup(g.copy(aimX = target.aimPoint.x, aimY = target.aimPoint.y)) } }) {
                            Text("Center")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HoleEditorImage(
    imagePath: String?,
    version: Int,
    target: com.dleon86.shotdelta.domain.TargetGeometry,
    myHoles: List<Hole>,
    myGroupIndex: Int,
    otherHoles: List<Hole>,
    aim: Vec2?,
    aimMode: Boolean,
    selected: Long?,
    onSelect: (Long?) -> Unit,
    onAdd: (Vec2) -> Unit,
    onMove: (Long, Vec2) -> Unit,
    onAim: (Vec2) -> Unit,
) {
    val editorMarks = LocalMarks.current
    val bitmap by rememberBitmap(imagePath, version = version)
    var drag by remember { mutableStateOf<Pair<Long, Vec2>?>(null) } // hole id and its live position
    var finger by remember { mutableStateOf<Offset?>(null) }
    // Pinch zoom: the image is drawn at `zoom` and shifted by `pan` (in the frame's pixels).
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }

    fun nearest(p: Vec2, radiusMm: Double): Hole? = myHoles.minByOrNull { (Vec2(it.xMm, it.yMm) - p).length() }
        ?.takeIf { (Vec2(it.xMm, it.yMm) - p).length() <= radiusMm }

    Box(
        Modifier.fillMaxWidth().aspectRatio((target.widthMm / target.heightMm).toFloat()).clipToBounds()
            // Two-finger gestures zoom and pan. They're handled in the Initial pass, before the tap and
            // drag handlers below (and the page scroll) see them, and consumed so those stand down.
            // One-finger gestures pass through untouched.
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2) {
                            val newZoom = (zoom * event.calculateZoom()).coerceIn(1f, MAX_ZOOM)
                            val c = event.calculateCentroid()
                            // Keep the paper under the fingers in place while zooming, then follow the pan.
                            val moved = c - (c - pan) * (newZoom / zoom) + event.calculatePan()
                            pan = Offset(
                                moved.x.coerceIn(size.width * (1 - newZoom), 0f),
                                moved.y.coerceIn(size.height * (1 - newZoom), 0f),
                            )
                            zoom = newZoom
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = zoom; scaleY = zoom
                translationX = pan.x; translationY = pan.y
            },
        ) {
            bitmap?.let { Image(it.asImageBitmap(), "Target photo", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
            // Touch positions arrive already un-zoomed (Compose maps them through graphicsLayer), so
            // the mm mapping below works the same at any zoom.
            Canvas(
                Modifier.fillMaxSize()
                    .pointerInput(myHoles, selected, aimMode) {
                        val map = TargetMapper(size.width / target.widthMm.toFloat())
                        detectTapGestures { o ->
                            val p = map.toMm(o)
                            val hit = nearest(p, maxOf(PICK_RADIUS_MM, TAP_PICK_RADIUS.toPx() / zoom / map.scale.toDouble()))
                            when {
                                aimMode -> onAim(p)
                                hit != null -> onSelect(if (hit.id == selected) null else hit.id)
                                selected != null -> onSelect(null)
                                else -> onAdd(p)
                            }
                        }
                    }
                    .pointerInput(myHoles) {
                        val map = TargetMapper(size.width / target.widthMm.toFloat())
                        detectDragGesturesAfterLongPress(
                            onDragStart = { o ->
                                val radius = maxOf(PICK_RADIUS_MM, DRAG_PICK_RADIUS.toPx() / zoom / map.scale.toDouble())
                                nearest(map.toMm(o), radius)?.let { drag = it.id to Vec2(it.xMm, it.yMm); finger = o; onSelect(it.id) } },
                            onDrag = { change, delta ->
                                change.consume()
                                drag = drag?.let { (id, pos) -> id to pos + map.toMm(delta) }
                                finger = finger?.plus(delta)
                            },
                            onDragEnd = { drag?.let { (id, pos) -> onMove(id, pos) }; drag = null; finger = null },
                            onDragCancel = { drag = null; finger = null },
                        )
                    },
            ) {
                val map = TargetMapper(size.width / target.widthMm.toFloat())
                val line = 1f / zoom // stroke widths stay the same on screen at any zoom
                val marks = editorMarks
                otherHoles.forEach { h -> drawCircle(Color.White.copy(alpha = 0.5f), map.mm(2.5), map.toScreen(Vec2(h.xMm, h.yMm)), style = Stroke(2f * line)) }
                aim?.let { drawAim(map, it, if (aimMode) marks.aimSetting else marks.aim, marks.halo) }
                myHoles.forEach { h ->
                    val pos = if (drag?.first == h.id) drag!!.second else Vec2(h.xMm, h.yMm)
                    val color = if (h.id == selected) marks.selected else marks.groupColor(myGroupIndex)
                    drawHoleMark(map.toScreen(pos), map.mm(3.5), marks.groupShape(myGroupIndex), color, (if (h.id == selected) 6f else 4f) * line, marks.halo)
                    if (h.flyer) drawLine(color, map.toScreen(pos - Vec2(3.5, 3.5)), map.toScreen(pos + Vec2(3.5, 3.5)), strokeWidth = 3f * line)
                }

                // Magnifier: 3x the current view of the paper under the finger, drawn above it so the
                // finger doesn't hide it. Sizes are divided by zoom so it looks the same at any zoom.
                val bmp = bitmap
                val f = finger
                val dragged = drag
                if (bmp != null && f != null && dragged != null) {
                    val img = bmp.asImageBitmap()
                    val bmpPerScreen = bmp.width / size.width
                    val loupe = 260f / zoom
                    val srcSide = (loupe / 3f * bmpPerScreen).toInt().coerceAtLeast(1)
                    val center = map.toScreen(dragged.second)
                    val src = IntOffset((center.x * bmpPerScreen).toInt() - srcSide / 2, (center.y * bmpPerScreen).toInt() - srcSide / 2)
                    val dst = Offset(f.x - loupe / 2, f.y - loupe * 1.4f)
                    drawImage(img, srcOffset = src, srcSize = IntSize(srcSide, srcSide),
                        dstOffset = IntOffset(dst.x.toInt(), dst.y.toInt()), dstSize = IntSize(loupe.toInt(), loupe.toInt()))
                    drawRect(Color.White, topLeft = dst, size = androidx.compose.ui.geometry.Size(loupe, loupe), style = Stroke(3f * line))
                    val c = dst + Offset(loupe / 2, loupe / 2)
                    drawLine(Color.Yellow, c - Offset(18f * line, 0f), c + Offset(18f * line, 0f), strokeWidth = 2f * line)
                    drawLine(Color.Yellow, c - Offset(0f, 18f * line), c + Offset(0f, 18f * line), strokeWidth = 2f * line)
                }
            }
        }
        if (zoom > 1f) {
            FilledTonalButton(
                onClick = { zoom = 1f; pan = Offset.Zero },
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            ) { Text("Reset zoom") }
        }
    }
}
