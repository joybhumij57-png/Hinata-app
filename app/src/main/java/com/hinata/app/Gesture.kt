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
    private val onGesture: (String) -> Unit
) {
    private val owner = SimpleLifecycleOwner()
    private var recognizer: GestureRecognizer? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var executor: ExecutorService? = null
    private var lastGesture = ""
    private var lastFireAt = 0L

    fun start() {
        owner.start(); owner.resume()
        executor = Executors.newSingleThreadExecutor()
        try {
            val base = BaseOptions.builder().setModelAssetPath("gesture_recognizer.task").build()
            val options = com.google.mediapipe.tasks.vision.gesturerecognizer.GestureRecognizerOptions.builder()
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
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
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
        if (landmarksList.isNotEmpty()) {
            val pts = landmarksList[0].map { (1f - it.x()) to it.y() } // selfie mirror ke liye x ulta
            overlay.points = pts
        } else {
            overlay.points = emptyList()
        }
        overlay.postInvalidate()

        val gestures = result.gestures()
        if (gestures.isEmpty() || gestures[0].isEmpty()) return
        val top = gestures[0][0]
        val name = top.categoryName()
        val score = top.score()
        if (name.isNullOrEmpty() || name == "None" || score < 0.65f) return

        val now = SystemClock.uptimeMillis()
        val sameAsLast = name == lastGesture
        if (sameAsLast && now - lastFireAt < 1500) return
        lastGesture = name
        lastFireAt = now
        onGesture(name)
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
