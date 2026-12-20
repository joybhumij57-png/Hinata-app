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

/**
 * Haath ka chhota status-indicator overlay. Chhoti camera box mein asli skeleton lines
 * draw karna kaafi confusing dikhta hai kyunki preview thoda crop hota hai aur points
 * usse match nahi karte — isliye sirf "haath mila ya nahi" aur jo gesture pehchana
 * gaya uska naam dikhate hain, jo dekhne mein zyada saaf aur sahi hota hai.
 */
class HandOverlayView(ctx: Context) : View(ctx) {
    @Volatile var handFound: Boolean = false
    @Volatile var gestureLabel: String = ""
    private val density = ctx.resources.displayMetrics.density
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3f * density
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt(); textSize = 12f * density; textAlign = Paint.Align.CENTER
        setShadowLayer(4f, 0f, 0f, 0xFF000000.toInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = 8f * density
        ring.color = if (handFound) 0xFF34D058.toInt() else 0x66FFFFFF.toInt()
        canvas.drawCircle(width - pad - 6f * density, pad + 6f * density, 6f * density, ring)
        if (handFound && gestureLabel.isNotEmpty()) {
            canvas.drawText(gestureLabel, width / 2f, height - pad - 4f * density, text)
        }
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
            @Suppress("DEPRECATION")
            val analysis = ImageAnalysis.Builder()
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                // chhoti resolution = har frame jaldi process hota hai = kam lag, haath tez
                // move karne par bhi tracking chhutti nahi (motion blur bhi kam asar karta hai)
                .setTargetResolution(android.util.Size(320, 240))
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
            overlay.handFound = false
            overlay.gestureLabel = ""
            overlay.postInvalidate()
            wristHistory.clear()
            lastGesture = ""
            return
        }
        val raw = landmarksList[0]
        val pts = raw.map { (1f - it.x()) to it.y() } // selfie mirror ke liye x ulta
        overlay.handFound = true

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
        val confident = !name.isNullOrEmpty() && name != "None" && score >= 0.65f

        overlay.gestureLabel = if (confident) name!! else ""
        overlay.postInvalidate()

        // Naya (ya kaafi der baad dobara wahi) ishaara ho to turant command chalao.
        // NOTE: agar yahan har baar "confident" hone par turant return kar diya jaaye (jaisa
        // pehle tha), to swipe wala motion kabhi check hi nahi hota — kyunki haath hilate
        // waqt bhi vahi static shape (khula/mutthi) baar-baar "confident" dikhta rehta hai.
        // Isliye sirf TAB firing karo jab gesture naya ho ya cooldown khatam ho chuka ho;
        // baaki waqt neeche jaake wrist-motion (swipe) bhi check hoga.
        if (confident && (name != lastGesture || now - lastFireAt > 1500)) {
            lastGesture = name!!
            lastFireAt = now
            wristHistory.clear()
            onGesture(name)
            return
        }
        if (!confident) lastGesture = ""

        // haath ki motion dekho (swipe) — static gesture ke saath-saath bhi chalta hai
        wristHistory.addLast(Pt(now, wrist.first, wrist.second))
        while (wristHistory.isNotEmpty() && now - wristHistory.first().t > 400) wristHistory.removeFirst()
        if (wristHistory.size < 2 || now - lastSwipeAt < 700) return
        val first = wristHistory.first()
        val dx = wrist.first - first.x
        val dy = wrist.second - first.y
        val adx = kotlin.math.abs(dx); val ady = kotlin.math.abs(dy)
        val threshold = 0.15f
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
