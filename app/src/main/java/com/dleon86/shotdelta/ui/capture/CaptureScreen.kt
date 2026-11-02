package com.dleon86.shotdelta.ui.capture

import android.Manifest
import android.content.pm.PackageManager
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Camera
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.dleon86.shotdelta.domain.AutoCaptureController
import com.dleon86.shotdelta.domain.CaptureState
import com.dleon86.shotdelta.domain.Targets
import com.dleon86.shotdelta.process.ProcessResult
import com.dleon86.shotdelta.ui.appContainer
import com.dleon86.shotdelta.ui.shotDeltaApp
import com.dleon86.shotdelta.ui.theme.LocalMarks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/**
 * Camera screen. While the sheet is in view the app outlines it and coaches framing; once it's
 * framed well and held still for under a second, the photo takes itself. Then the photo is
 * processed and the user lands on the review screen (or back on the session for a baseline).
 */
@Composable
fun CaptureScreen(sessionId: Long, onBaselineDone: () -> Unit, onReview: (photoId: Long) -> Unit) {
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

    val target = Targets.BC27_12x18
    val controller = remember { AutoCaptureController(targetAspect = target.heightMm / target.widthMm) }
    var frame by remember { mutableStateOf<FrameResult?>(null) }
    var state by remember { mutableStateOf<CaptureState>(CaptureState.NoPaper) }
    var processing by remember { mutableStateOf(false) }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setResolutionSelector(fourByThree())
            .build()
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }

    fun takePhoto() {
        if (processing) return
        processing = true
        view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        val file = container.photoStore.newOriginalFile(sessionId)
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    // Processing runs in the app scope so it finishes even if this screen goes away.
                    app.appScope.launch {
                        val photo = container.repository.addPhoto(sessionId, file.absolutePath)
                        val result = container.processPhoto(photo.id, next = container.nextGroups[sessionId])
                        withContext(Dispatchers.Main) {
                            if (result is ProcessResult.Baseline) onBaselineDone() else onReview(photo.id)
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

    // Leaving mid-processing would let the result navigate from the wrong screen; it only takes a few seconds.
    BackHandler(enabled = processing) {}

    val analysis = remember {
        ImageAnalysis.Builder()
            .setResolutionSelector(fourByThree())
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
            .build()
    }
    DisposableEffect(Unit) {
        onDispose {
            analysis.clearAnalyzer()
            analysisExecutor.shutdown()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                val previewView = PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FIT_CENTER }
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener({
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().setResolutionSelector(fourByThree()).build()
                        .also { it.surfaceProvider = previewView.surfaceProvider }
                    analysis.setAnalyzer(analysisExecutor, PaperAnalyzer { r ->
                        val s = controller.onFrame(r.corners, r.width, r.height, r.timeMs)
                        ContextCompat.getMainExecutor(ctx).execute {
                            frame = r
                            if (!processing) {
                                state = s
                                if (s == CaptureState.Fire) takePhoto()
                            }
                        }
                    })
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis, imageCapture)
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            },
        )

        GuideOverlay(frame, state, target.widthMm / target.heightMm)

        val hint = when (val s = state) {
            CaptureState.NoPaper -> "Point at the target"
            is CaptureState.Hint -> s.text
            is CaptureState.Steady -> "Hold steady…"
            CaptureState.Fire -> "Got it"
        }
        Text(
            if (processing) "Processing…" else hint,
            color = Color.White,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(16.dp)
                .background(Color.Black.copy(alpha = 0.6f), MaterialTheme.shapes.small).padding(horizontal = 12.dp, vertical = 6.dp),
        )

        Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(24.dp)) {
            if (processing) {
                CircularProgressIndicator(Modifier.size(72.dp), color = Color.White)
            } else {
                val progress = (state as? CaptureState.Steady)?.progress ?: 0f
                CircularProgressIndicator(progress = { progress }, modifier = Modifier.size(84.dp), color = LocalMarks.current.steady, trackColor = Color.White.copy(alpha = 0.3f))
                FilledIconButton(onClick = { takePhoto() }, modifier = Modifier.size(64.dp).align(Alignment.Center)) {
                    Icon(Icons.Default.Camera, contentDescription = "Take photo now")
                }
            }
        }
    }
}

private fun fourByThree() = ResolutionSelector.Builder()
    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
    .build()

/**
 * Draws the detected sheet outline (one color while coaching, another while steady) and a white guide
 * box showing where the sheet should go. Frame coordinates are mapped the same way PreviewView's
 * FIT_CENTER maps the camera image onto the screen.
 */
@Composable
private fun GuideOverlay(frame: FrameResult?, state: CaptureState, paperAspect: Double) {
    val marks = LocalMarks.current
    Canvas(Modifier.fillMaxSize()) {
        val f = frame ?: return@Canvas
        val scale = minOf(size.width / f.width, size.height / f.height)
        val ox = (size.width - f.width * scale) / 2
        val oy = (size.height - f.height * scale) / 2

        // Guide box: the sheet's shape, about 75% of the image height, centered.
        val gh = f.height * scale * 0.75f
        val gw = (gh * paperAspect).toFloat()
        drawRect(Color.White.copy(alpha = 0.6f), topLeft = Offset((size.width - gw) / 2, (size.height - gh) / 2),
            size = Size(gw, gh), style = Stroke(2f))

        val corners = f.corners ?: return@Canvas
        val steady = state is CaptureState.Steady || state == CaptureState.Fire
        val color = if (steady) marks.steady else marks.coaching
        // For color-blind users the outline also changes form: dashed while coaching, solid once steady.
        val dashes = if (marks.halo && !steady) PathEffect.dashPathEffect(floatArrayOf(24f, 16f)) else null
        val pts = corners.map { Offset(ox + it.x.toFloat() * scale, oy + it.y.toFloat() * scale) }
        for (i in 0 until 4) drawLine(color, pts[i], pts[(i + 1) % 4], strokeWidth = 6f, pathEffect = dashes)
    }
}
