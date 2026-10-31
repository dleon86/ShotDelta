package com.dleon86.shotdelta.ui.review

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dleon86.shotdelta.data.Hole
import com.dleon86.shotdelta.data.Photo
import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.UnitSystem
import com.dleon86.shotdelta.domain.Vec2
import com.dleon86.shotdelta.process.quadFromJson
import com.dleon86.shotdelta.ui.ScreenScaffold
import com.dleon86.shotdelta.ui.appContainer
import com.dleon86.shotdelta.ui.rememberBitmap
import com.dleon86.shotdelta.ui.session.TargetMapper
import com.dleon86.shotdelta.ui.session.describeOffset
import com.dleon86.shotdelta.ui.session.describeSpread
import com.dleon86.shotdelta.ui.session.drawAim
import com.dleon86.shotdelta.ui.session.stats
import com.dleon86.shotdelta.ui.shotDeltaApp
import com.dleon86.shotdelta.ui.theme.groupColor
import kotlinx.coroutines.launch

private const val PICK_RADIUS_MM = 6.0

/**
 * Check and fix the holes for the group closed by [photoId]. Tap empty paper to add a hole, tap a
 * hole to select it (then delete it or mark it a flyer), long-press and drag to move one, with a
 * magnifier above your finger. Every edit is saved immediately.
 */
@Composable
fun ReviewScreen(photoId: Long, onDone: () -> Unit) {
    val container = appContainer()
    val app = shotDeltaApp()
    val repo = container.repository
    val scope = rememberCoroutineScope()

    var reloads by remember { mutableIntStateOf(0) }
    var editingCorners by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val photo by produceState<Photo?>(null, photoId, reloads) { value = repo.getPhoto(photoId) }
    val p = photo ?: return

    val detail by remember(p.sessionId) { repo.observeSession(p.sessionId) }.collectAsStateWithLifecycle(null)
    val units by container.settings.unitSystem.collectAsStateWithLifecycle(UnitSystem.IMPERIAL)
    val d = detail ?: return
    val target = Targets.byId(d.session.targetId)
    val mine = d.groups.find { it.group.photoId == photoId }
    val earlier = d.groups.filter { it.group.index < p.index }

    fun reprocess(quad: com.dleon86.shotdelta.vision.Quad) {
        busy = true
        app.appScope.launch {
            // Re-runs this photo and every later one, since they were aligned against it.
            container.processPhoto.reprocessFrom(photoId, manualQuad = quad)
            busy = false
            reloads++
        }
    }

    ScreenScaffold(title = mine?.let { "Group ${it.group.index}" } ?: "Baseline", onBack = onDone) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState())) {
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            if (editingCorners || p.rectifiedPath == null) {
                if (p.rectifiedPath == null && !editingCorners) {
                    Text("Couldn't find the target in this photo. Place the corners by hand.", Modifier.padding(16.dp))
                }
                CornerEditor(
                    originalPath = p.originalPath,
                    initial = quadFromJson(p.quadJson),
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
                    if (found < expected) AssistChip(onClick = {}, label = { Text("Tap where a hole is missing") })
                }
            }

            HoleEditorImage(
                imagePath = p.rectifiedPath,
                version = reloads,
                target = target,
                myHoles = mine?.holes.orEmpty(),
                myColor = mine?.let { groupColor(it.group.index) } ?: Color.White,
                otherHoles = earlier.flatMap { it.holes },
                aim = mine?.let { Vec2(it.group.aimX, it.group.aimY) },
                selected = selected,
                onSelect = { selected = it },
                onAdd = { pt -> mine?.let { g -> scope.launch { repo.addManualHole(g.group.id, pt) } } },
                onMove = { id, pt -> scope.launch { repo.moveHole(id, pt) } },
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
    myColor: Color,
    otherHoles: List<Hole>,
    aim: Vec2?,
    selected: Long?,
    onSelect: (Long?) -> Unit,
    onAdd: (Vec2) -> Unit,
    onMove: (Long, Vec2) -> Unit,
) {
    val bitmap by rememberBitmap(imagePath, version = version)
    var drag by remember { mutableStateOf<Pair<Long, Vec2>?>(null) } // hole id and its live position
    var finger by remember { mutableStateOf<Offset?>(null) }

    fun nearest(p: Vec2): Hole? = myHoles.minByOrNull { (Vec2(it.xMm, it.yMm) - p).length() }
        ?.takeIf { (Vec2(it.xMm, it.yMm) - p).length() <= PICK_RADIUS_MM }

    Box(Modifier.fillMaxWidth().aspectRatio((target.widthMm / target.heightMm).toFloat())) {
        bitmap?.let { Image(it.asImageBitmap(), "Target photo", contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()) }
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(myHoles, selected) {
                    val map = TargetMapper(size.width / target.widthMm.toFloat())
                    detectTapGestures { o ->
                        val p = map.toMm(o)
                        val hit = nearest(p)
                        when {
                            hit != null -> onSelect(if (hit.id == selected) null else hit.id)
                            selected != null -> onSelect(null)
                            else -> onAdd(p)
                        }
                    }
                }
                .pointerInput(myHoles) {
                    val map = TargetMapper(size.width / target.widthMm.toFloat())
                    detectDragGesturesAfterLongPress(
                        onDragStart = { o -> nearest(map.toMm(o))?.let { drag = it.id to Vec2(it.xMm, it.yMm); finger = o; onSelect(it.id) } },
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
            otherHoles.forEach { h -> drawCircle(Color.White.copy(alpha = 0.5f), map.mm(2.5), map.toScreen(Vec2(h.xMm, h.yMm)), style = Stroke(2f)) }
            aim?.let { drawAim(map, it) }
            myHoles.forEach { h ->
                val pos = if (drag?.first == h.id) drag!!.second else Vec2(h.xMm, h.yMm)
                val color = if (h.id == selected) Color.Yellow else myColor
                drawCircle(color, map.mm(3.5), map.toScreen(pos), style = Stroke(if (h.id == selected) 6f else 4f))
                if (h.flyer) drawLine(color, map.toScreen(pos - Vec2(3.5, 3.5)), map.toScreen(pos + Vec2(3.5, 3.5)), strokeWidth = 3f)
            }

            // Magnifier: a 3x view of the paper under the finger, drawn above it so the finger doesn't hide it.
            val bmp = bitmap
            val f = finger
            val dragged = drag
            if (bmp != null && f != null && dragged != null) {
                val img = bmp.asImageBitmap()
                val bmpPerScreen = bmp.width / size.width
                val loupe = 260f
                val srcSide = (loupe / 3f * bmpPerScreen).toInt()
                val center = map.toScreen(dragged.second)
                val src = IntOffset((center.x * bmpPerScreen).toInt() - srcSide / 2, (center.y * bmpPerScreen).toInt() - srcSide / 2)
                val dst = Offset(f.x - loupe / 2, f.y - loupe * 1.4f)
                drawImage(img, srcOffset = src, srcSize = IntSize(srcSide, srcSide),
                    dstOffset = IntOffset(dst.x.toInt(), dst.y.toInt()), dstSize = IntSize(loupe.toInt(), loupe.toInt()))
                drawRect(Color.White, topLeft = dst, size = androidx.compose.ui.geometry.Size(loupe, loupe), style = Stroke(3f))
                val c = dst + Offset(loupe / 2, loupe / 2)
                drawLine(Color.Yellow, c - Offset(18f, 0f), c + Offset(18f, 0f), strokeWidth = 2f)
                drawLine(Color.Yellow, c - Offset(0f, 18f), c + Offset(0f, 18f), strokeWidth = 2f)
            }
        }
    }
}
