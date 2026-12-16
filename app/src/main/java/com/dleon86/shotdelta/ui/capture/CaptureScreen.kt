package com.dleon86.shotdelta.ui.capture

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Camera
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.dleon86.shotdelta.data.Session
import com.dleon86.shotdelta.domain.AutoCaptureController
import com.dleon86.shotdelta.domain.CaptureState
import com.dleon86.shotdelta.domain.TargetLook
import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.domain.choose
import com.dleon86.shotdelta.domain.tiltText
import com.dleon86.shotdelta.process.ProcessResult
import com.dleon86.shotdelta.ui.appContainer
import com.dleon86.shotdelta.ui.shotDeltaApp
import com.dleon86.shotdelta.ui.theme.LocalMarks
import com.dleon86.shotdelta.vision.visionFor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/**
 * Camera screen. While the sheet is in view the app outlines it and coaches framing; once it's
 * framed well and held still for under a second, the photo takes itself. Then the photo is
 * processed and the user lands on the review screen (or back on the session for a baseline).
 *
 * A Shoot-N-C is usually seen through a scope, where the phone is clamped and the sheet stays small.
 * So for that target there's no framing advice and no automatic photo: just the outline, how far the
 * picture is tilted, and the shutter button. Touching the phone shakes the scope, so the photo is
 * taken a moment after the tap, and a photo that still comes out shaken can be taken again.
 *
 * The camera stays on the one lens the user picked. Tapping the picture sets focus and exposure for
 * that spot, and the lock holds both, which a spotting scope's dark surround would otherwise upset.
 *
 * With [retakeBaseline], the new photo replaces the session's baseline instead of closing a group.
 */
@Composable
fun CaptureScreen(sessionId: Long, retakeBaseline: Boolean, onBaselineDone: () -> Unit, onReview: (photoId: Long) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val container = appContainer()
    val app = shotDeltaApp()

    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasPermission = it }
    if (!hasPermission) {
        // Surface supplies the theme's background and text color; without it the text is dark on the dark window.
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                Text("ShotDelta needs the camera to photograph your target.")
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) { Text("Allow camera") }
            }
        }
        return
    }

    val session by produceState<Session?>(null, sessionId) { value = container.repository.getSession(sessionId) }
    val target = Targets.byId((session ?: return).targetId)
    val takesItself = target.look == TargetLook.BLUE_SILHOUETTE
    val controller = remember { AutoCaptureController(targetAspect = target.heightMm / target.widthMm) }
    var frame by remember { mutableStateOf<FrameResult?>(null) }
    var state by remember { mutableStateOf<CaptureState>(CaptureState.NoPaper) }
    var processing by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) } // seconds until the photo, 0 when not counting
    var blurryPhoto by remember { mutableStateOf<ProcessResult?>(null) }
    var blurryPhotoId by remember { mutableLongStateOf(0L) }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FIT_CENTER } }

    val scope = rememberCoroutineScope()
    val lenses = remember { backLenses(context) }
    // Null until the saved choice has loaded, so the camera doesn't open on one lens and jump to another.
    val lensKind by remember(target) { container.settings.lensKind(target.id) }.collectAsStateWithLifecycle(null)
    var lensRefused by remember { mutableStateOf(false) }
    val lens = if (lensRefused) null else lensKind?.let { lenses.choose(it) }
    // Auto-capture calls takePhoto from a callback set up once, which would otherwise see the first lens's streams forever.
    val useCases = remember(lens) { LensUseCases(context, lens) }
    val currentUseCases by rememberUpdatedState(useCases)
    var camera by remember { mutableStateOf<Camera?>(null) }
    var focusSet by remember { mutableStateOf(false) }
    var locked by remember { mutableStateOf(false) }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    fun showResult(photoId: Long, result: ProcessResult) {
        if (result is ProcessResult.Baseline) onBaselineDone() else onReview(photoId)
    }

    fun takePhoto() {
        if (processing) return
        processing = true
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        val file = container.photoStore.newOriginalFile(sessionId)
        val usedLens = currentUseCases.lens
        currentUseCases.imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    // Processing runs in the app scope so it finishes even if this screen goes away.
                    app.appScope.launch {
                        if (usedLens != null && withContext(Dispatchers.IO) { takenWithAnotherLens(file, usedLens) }) {
                            withContext(Dispatchers.Main) {
                                Toast.makeText(app, "The phone switched lenses for this photo", Toast.LENGTH_LONG).show()
                            }
                        }
                        val photo = container.repository.addPhoto(sessionId, file.absolutePath)
                        val result = (if (retakeBaseline) container.processPhoto.makeBaseline(photo.id) else null)
                            ?: container.processPhoto(photo.id, next = container.nextGroups[sessionId])
                        withContext(Dispatchers.Main) {
                            if (result.isBlurry()) { blurryPhotoId = photo.id; blurryPhoto = result } else showResult(photo.id, result)
                        }
                    }
                }

                override fun onError(e: ImageCaptureException) {
                    processing = false
                    controller.reset()
                }
            },
        )
    }

    /** The shutter button. On a scope it waits for the shaking from the tap to die down; tapping again cancels. */
    fun onShutter() {
        when {
            takesItself -> takePhoto()
            countdown > 0 -> countdown = 0
            else -> countdown = SHUTTER_DELAY_S
        }
    }
    LaunchedEffect(countdown) {
        if (countdown == 0) return@LaunchedEffect
        delay(1000)
        if (countdown == 1) takePhoto()
        countdown--
    }

    blurryPhoto?.let { result ->
        AlertDialog(
            onDismissRequest = {}, // it needs an answer: the photo is already saved
            title = { Text("This photo looks blurry") },
            text = { Text("The phone or scope was probably still moving. Hits will be harder to find and less exact. Let it settle, then take it again.") },
            confirmButton = {
                TextButton(onClick = {
                    blurryPhoto = null
                    // Stays on "Processing" until the blurry photo is gone, so the next one takes its place.
                    app.appScope.launch {
                        container.processPhoto.deletePhoto(blurryPhotoId)
                        withContext(Dispatchers.Main) { processing = false; controller.reset() }
                    }
                }) { Text("Take it again") }
            },
            dismissButton = { TextButton(onClick = { blurryPhoto = null; showResult(blurryPhotoId, result) }) { Text("Keep it") } },
        )
    }

    // Leaving mid-processing would let the result navigate from the wrong screen; it only takes a few seconds.
    BackHandler(enabled = processing) {}

    DisposableEffect(Unit) { onDispose { analysisExecutor.shutdown() } }
    DisposableEffect(useCases) {
        useCases.preview.surfaceProvider = previewView.surfaceProvider
        useCases.analysis.setAnalyzer(analysisExecutor, PaperAnalyzer(visionFor(target)) { r ->
            val s = if (takesItself) controller.onFrame(r.corners, r.width, r.height, r.timeMs) else CaptureState.NoPaper
            ContextCompat.getMainExecutor(context).execute {
                frame = r
                if (!processing) {
                    state = s
                    if (s == CaptureState.Fire) takePhoto()
                }
            }
        })
        onDispose { useCases.analysis.clearAnalyzer() }
    }

    // Opens the camera, and reopens it whenever the lens changes. Preview, analysis and photos are
    // bound together, so all three always come from the same lens.
    LaunchedEffect(lensKind, useCases) {
        if (lensKind == null) return@LaunchedEffect
        val provider = ProcessCameraProvider.awaitInstance(context)
        provider.unbindAll()
        camera = null
        focusSet = false
        locked = false
        try {
            camera = provider.bindToLifecycle(
                lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA,
                useCases.preview, useCases.analysis, useCases.imageCapture,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (lens == null) throw e
            // This phone lists the lens but won't open it. Setting this reruns the effect on the normal camera.
            Log.w("ShotDelta", "Couldn't open ${lens.label}", e)
            lensRefused = true
        }
    }

    fun focusAt(x: Float, y: Float, onDone: () -> Unit = {}) {
        val target = camera ?: return
        focusSet = true
        target.focusAt(previewView.meteringPointFactory.createPoint(x, y), context) {
            if (camera === target) onDone() // ignore a late answer from a lens we've since left
        }
    }

    fun setLock(on: Boolean) {
        val target = camera ?: return
        when {
            !on -> { target.releaseHold(); focusSet = false; locked = false }
            focusSet -> { target.holdExposure(); locked = true }
            // Nothing tapped yet: set up for the middle of the picture first.
            else -> focusAt(previewView.width / 2f, previewView.height / 2f) { target.holdExposure(); locked = true }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(Unit) { detectTapGestures { if (!locked && !processing) focusAt(it.x, it.y) } },
    ) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        val corners = frame?.corners
        val steady = if (takesItself) state is CaptureState.Steady || state == CaptureState.Fire else corners != null
        GuideOverlay(frame, steady, guideAspect = if (takesItself) target.widthMm / target.heightMm else null)

        val s = state
        val hint = when {
            !takesItself -> if (corners == null) "Looking for the target…" else "Target found. ${tiltText(corners)}"
            s is CaptureState.Hint -> s.text
            s is CaptureState.Steady -> "Hold steady…"
            s == CaptureState.Fire -> "Got it"
            else -> "Point at the target"
        }
        Text(
            when {
                processing -> "Processing…"
                countdown > 0 -> "Hands off. Photo in $countdown…"
                else -> hint
            },
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp)
                .background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.small).padding(horizontal = 12.dp, vertical = 6.dp),
        )

        if (lensKind != null && !processing && countdown == 0) {
            CameraControls(
                lenses, lens, locked,
                onLens = { scope.launch { container.settings.setLensKind(target.id, it.kind) } },
                onLock = { setLock(it) },
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 120.dp),
            )
        }

        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp)) {
            if (processing) {
                CircularProgressIndicator(Modifier.size(72.dp), color = Color.White)
            } else {
                val progress = (state as? CaptureState.Steady)?.progress ?: 0f
                CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(84.dp), color = LocalMarks.current.steady, trackColor = Color.White.copy(alpha = 0.3f))
                FilledIconButton(onClick = { onShutter() }, modifier = Modifier.size(64.dp).align(Alignment.Center)) {
                    if (countdown > 0) Text("$countdown", style = MaterialTheme.typography.headlineMedium)
                    else Icon(Icons.Default.Camera, contentDescription = if (takesItself) "Take photo now" else "Take photo in $SHUTTER_DELAY_S seconds")
                }
            }
        }
    }
}

private const val SHUTTER_DELAY_S = 3

private fun ProcessResult.isBlurry() = when (this) {
    is ProcessResult.Baseline -> blurry
    is ProcessResult.NewGroup -> blurry
    is ProcessResult.NoPaper -> false
}

/**
 * Draws the detected sheet outline (one color while coaching, another while [steady]) and, given its
 * shape as [guideAspect], a white guide box showing where the sheet should go. Frame coordinates are mapped the same way PreviewView's
 * FIT_CENTER maps the camera image onto the screen.
 */
@Composable
private fun GuideOverlay(frame: FrameResult?, steady: Boolean, guideAspect: Double?) {
    val marks = LocalMarks.current
    Canvas(Modifier.fillMaxSize()) {
        val f = frame ?: return@Canvas
        val scale = minOf(size.width / f.width, size.height / f.height)
        val ox = (size.width - f.width * scale) / 2
        val oy = (size.height - f.height * scale) / 2

        // Guide box: the sheet's shape, about 75% of the image height, centered.
        if (guideAspect != null) {
            val gh = f.height * scale * 0.75f
            val gw = (gh * guideAspect).toFloat()
            drawRect(Color.White.copy(alpha = 0.6f), topLeft = Offset((size.width - gw) / 2, (size.height - gh) / 2),
                size = Size(gw, gh), style = Stroke(2f))
        }

        val corners = f.corners ?: return@Canvas
        val color = if (steady) marks.steady else marks.coaching
        // For color-blind users the outline also changes form: dashed while coaching, solid once steady.
        val dashes = if (marks.halo && !steady) PathEffect.dashPathEffect(floatArrayOf(24f, 16f)) else null
        val pts = corners.map { Offset(ox + it.x.toFloat() * scale, oy + it.y.toFloat() * scale) }
        for (i in 0 until 4) drawLine(color, pts[i], pts[(i + 1) % 4], strokeWidth = 6f, pathEffect = dashes)
    }
}
