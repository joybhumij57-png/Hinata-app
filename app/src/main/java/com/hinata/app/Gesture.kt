package com.hinata.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizer
import com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizerResult
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Chhota lifecycle jo Activity ke base class ko chhue bina camera ko chalu/band karne deta hai.
 */
private class SimpleLifecycleOwner : LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry
    fun start() { registry.currentState = Lifecycle.State.STARTED }
    fun resume() { registry.currentState = Lifecycle.State.RESUMED }
    fun stop() { registry.currentState = Lifecycle.State.CREATED }
    fun destroy() { registry.currentState = Lifecycle.State.DESTROYED }
}

/** Haath ke 21 points screen par dikhane wala chhota overlay. */
class HandOverlayView(ctx: Context) : View(ctx) {
    @Volatile var points: List<Pair<Float, Float>> = emptyList()
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC266.toInt(); style = Paint.Style.FILL }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99FF9B40.toInt(); style = Paint.Style.STROKE; strokeWidth = 4f
    }
    private val links = listOf(
        0 to 1, 1 to 2, 2 to 3, 3 to 4,
        0 to 5, 5 to 6, 6 to 7, 7 to 8,
        5 to 9, 9 to 10, 10 to 11, 11 to 12,
        9 to 13, 13 to 14, 14 to 15, 15 to 16,
        13 to 17, 17 to 18, 18 to 19, 19 to 20,
        0 to 17
    )

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pts = points
        if (pts.size < 21) return
        for ((a, b) in links) {
            val p1 = pts[a]; val p2 = pts[b]
            canvas.drawLine(p1.first * width, p1.second * height, p2.first * width, p2.second * height, line)
        }
        for (p in pts) canvas.drawCircle(p.first * width, p.second * height, 6f, dot)
    }
}

/**
 * Front camera se haath ke ishaare pakadti hai (MediaPipe Gesture Recognizer).
 * Jab koi gesture pehchana jaata hai (aur thoda der tak waisa hi dikha), onGesture() bulaya jata hai.
 */
class GestureEngine(
    private val context: Context,
    private val previewView: PreviewView,
    private val overlay: HandOverlayView,
    private val onGesture: (String) -> Unit,
    private val onSwipe: (String) -> Unit = {},
    private val onCursor: (xNorm: Float, yNorm: Float, pinching: Boolean) -> Unit = { _, _, _ -> }
) {
    private val owner = SimpleLifecycleOwner()
    private var recognizer: GestureRecognizer? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var executor: ExecutorService? = null
    private var lastGesture = ""
    private var lastFireAt = 0L
    private var lastSwipeAt = 0L
    private data class Pt(val t: Long, val x: Float, val y: Float)
    private val wristHistory = ArrayDeque<Pt>()

    fun start() {
        owner.start(); owner.resume()
        executor = Executors.newSingleThreadExecutor()
        try {
            val base = BaseOptions.builder().setModelAssetPath("gesture_recognizer.task").build()
            val options = GestureRecognizer.GestureRecognizerOptions.builder()
                .setBaseOptions(base)
                .setRunningMode(RunningMode.LIVE_STREAM)
                .setNumHands(1)
                .setResultListener(::onResult)
                .setErrorListener { }
                .build()
            recognizer = GestureRecognizer.createFromOptions(context, options)
        } catch (e: Exception) {
            Bus.line("(Gesture model load nahi hua: ${e.message})")
            return
        }

        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            cameraProvider = provider
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val analysis = ImageAnalysis.Builder()
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor!!) { image -> processFrame(image) }
            try {
                provider.unbindAll()
                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, preview, analysis)
            } catch (e: Exception) {
                Bus.line("(Camera shuru nahi hui: ${e.message})")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun processFrame(imageProxy: ImageProxy) {
        try {
            val bitmap = imageProxy.toBitmap()
            val mpImage = BitmapImageBuilder(bitmap).build()
            val opts = ImageProcessingOptions.builder()
                .setRotationDegrees(imageProxy.imageInfo.rotationDegrees)
                .build()
            recognizer?.recognizeAsync(mpImage, opts, SystemClock.uptimeMillis())
        } catch (_: Exception) {
        } finally {
            imageProxy.close()
        }
    }

    private fun onResult(result: GestureRecognizerResult, input: com.google.mediapipe.framework.image.MPImage) {
        val landmarksList = result.landmarks()
        val now = SystemClock.uptimeMillis()
        if (landmarksList.isEmpty()) {
            overlay.points = emptyList()
            overlay.postInvalidate()
            wristHistory.clear()
            return
        }
        val raw = landmarksList[0]
        val pts = raw.map { (1f - it.x()) to it.y() } // selfie mirror ke liye x ulta
        overlay.points = pts
        overlay.postInvalidate()

        // cursor: ungli ke agle sirey (index fingertip) ki jagah, aur "pinch" (chutki) se click
        val indexTip = pts[8]
        val thumbTip = pts[4]
        val wrist = pts[0]
        val midMcp = pts[9]
        val handScale = kotlin.math.hypot((wrist.first - midMcp.first).toDouble(), (wrist.second - midMcp.second).toDouble()).toFloat()
        val pinchDist = kotlin.math.hypot((indexTip.first - thumbTip.first).toDouble(), (indexTip.second - thumbTip.second).toDouble()).toFloat()
        val pinching = handScale > 0.001f && pinchDist < handScale * 0.45f
        onCursor(indexTip.first, indexTip.second, pinching)

        val gestures = result.gestures()
        val top = if (gestures.isNotEmpty() && gestures[0].isNotEmpty()) gestures[0][0] else null
        val name = top?.categoryName()
        val score = top?.score() ?: 0f

        if (!name.isNullOrEmpty() && name != "None" && score >= 0.65f) {
            wristHistory.clear()
            val sameAsLast = name == lastGesture
            if (sameAsLast && now - lastFireAt < 1500) return
            lastGesture = name
            lastFireAt = now
            onGesture(name)
            return
        }
        lastGesture = ""

        // koi fix ishaara nahi (haath khula/neutral hai) — tez motion ho to swipe maano
        wristHistory.addLast(Pt(now, wrist.first, wrist.second))
        while (wristHistory.isNotEmpty() && now - wristHistory.first().t > 450) wristHistory.removeFirst()
        if (wristHistory.size < 3 || now - lastSwipeAt < 800) return
        val first = wristHistory.first()
        val dx = wrist.first - first.x
        val dy = wrist.second - first.y
        val adx = kotlin.math.abs(dx); val ady = kotlin.math.abs(dy)
        val threshold = 0.26f
        if (adx < threshold && ady < threshold) return
        val dir = if (adx > ady) {
            if (dx > 0) "right" else "left"
        } else {
            if (dy > 0) "down" else "up"
        }
        lastSwipeAt = now
        wristHistory.clear()
        onSwipe(dir)
    }

    fun stop() {
        try { cameraProvider?.unbindAll() } catch (_: Exception) {}
        owner.stop(); owner.destroy()
        recognizer?.close()
        recognizer = null
        executor?.shutdown()
        executor = null
    }
}

/** Gesture ka naam → Hinata ka command (in 7 ishaaron ke liye, sab turant/bina AI call ke chalte hain). */
fun gestureToCommand(name: String): String? = when (name) {
    "Open_Palm" -> "torch chalu karo"
    "ILoveYou" -> "torch band karo"
    "Closed_Fist" -> "home jao"
    "Pointing_Up" -> "back jao"
    "Victory" -> "screenshot le lo"
    "Thumb_Up" -> "volume badha do"
    "Thumb_Down" -> "volume kam karo"
    else -> null
}
