package com.hinata.app

import android.Manifest
import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Chamakta orb: shaant, sunte, sochte aur bolte waqt alag rang aur chaal. */
class OrbView(context: Context) : View(context) {
    /** 0 shaant, 1 sun rahi, 2 soch rahi, 3 bol rahi */
    var state: Int = 0
    private var phase = 0f
    private var cur = 0xFFFF9B40.toInt()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val eval = ArgbEvaluator()
    private val rnd = java.util.Random(7)
    private val particles = List(40) { Pair(rnd.nextFloat() * 360f, 0.78f + rnd.nextFloat() * 0.5f) }
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 4000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        anim.start()
    }

    override fun onDetachedFromWindow() {
        anim.cancel()
        super.onDetachedFromWindow()
    }

    private fun d(v: Float) = v * resources.displayMetrics.density
    private fun alpha(color: Int, a: Int) = (color and 0x00FFFFFF) or (a.coerceIn(0, 255) shl 24)

    override fun onDraw(canvas: Canvas) {
        val target = when (state) {
            1 -> 0xFFFFC266.toInt()
            2 -> 0xFFFFD98A.toInt()
            3 -> 0xFFFF6A2B.toInt()
            else -> 0xFFFF9B40.toInt()
        }
        cur = eval.evaluate(0.08f, cur, target) as Int
        val cx = width / 2f
        val cy = height / 2f
        val base = minOf(width, height) / 2f * 0.60f
        val two = (2 * Math.PI).toFloat()
        // bolte waqt (state 3) jyada zor se dhadke/hile, jaise jeeta-jaagta ho
        val breathe = when (state) {
            1 -> 0.05f * (0.5f + 0.5f * sin(phase * two * 3))
            3 -> 0.17f * abs(sin(phase * two * 5))
            2 -> 0.03f * sin(phase * two * 2)
            else -> 0.02f * sin(phase * two)
        }
        val jitterX = if (state == 3) d(3f) * sin(phase * two * 7) else 0f
        val jitterY = if (state == 3) d(2f) * sin(phase * two * 6 + 1f) else 0f
        canvas.save()
        canvas.translate(jitterX, jitterY)

        // naram roshni
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            cx, cy, base * 2.0f,
            intArrayOf(alpha(cur, 150), alpha(cur, 45), alpha(cur, 0)),
            floatArrayOf(0.45f, 0.72f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, base * 2.0f, paint)
        paint.shader = null

        // ghoomta hua bhanwar (vortex petals) — naram, ghoomti hui dhaari jaisi roshni
        val petalR = base * 1.5f
        for (i in 0..2) {
            canvas.save()
            canvas.translate(cx, cy)
            val dir = if (i % 2 == 0) 1 else -1
            canvas.rotate(phase * 360f * (0.5f + i * 0.4f) * dir + i * 60f)
            val sweepColors = intArrayOf(
                0x00000000,
                alpha(cur, 85 - i * 18),
                0x00000000
            )
            val sweepPos = floatArrayOf(0f, 0.10f + i * 0.025f, 0.26f + i * 0.04f)
            paint.shader = SweepGradient(0f, 0f, sweepColors, sweepPos)
            canvas.drawCircle(0f, 0f, petalR, paint)
            paint.shader = null
            canvas.restore()
        }

        // faile hue chhalle (sunte ya bolte waqt)
        if (state == 1 || state == 3) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = d(2f)
            for (k in 0..1) {
                val t = ((phase * 2f) + k * 0.5f) % 1f
                paint.color = alpha(cur, ((1f - t) * 170).toInt())
                canvas.drawCircle(cx, cy, base * (1.1f + t * 0.75f), paint)
            }
        }

        // patli ring
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = d(1.5f)
        paint.color = alpha(cur, 110)
        canvas.drawCircle(cx, cy, base * (1.06f + breathe), paint)

        // ghoomte hue chaap
        val spin = if (state == 2) 3 else 1
        paint.strokeCap = Paint.Cap.ROUND
        for (i in 0..2) {
            val r = base * (1.14f + 0.10f * i) + base * breathe
            rect.set(cx - r, cy - r, cx + r, cy + r)
            paint.strokeWidth = d(3.4f - i * 0.8f)
            paint.color = alpha(cur, 235 - i * 55)
            val dir = if (i % 2 == 0) 1 else -1
            val start = phase * 360f * spin * dir * (1 + i)
            canvas.drawArc(rect, start + i * 70f, 70f + i * 35f, false, paint)
            canvas.drawArc(rect, start + 180f + i * 70f, 40f + i * 20f, false, paint)
        }

        // jhuke hue "3D globe" jaise wireframe halke (Jarvis energy-ball look)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        val orbitR = base * 1.0f
        for (i in 0..4) {
            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate((phase * 360f * (if (i % 2 == 0) 0.5f else -0.5f)) + i * 38f)
            paint.strokeWidth = d(1f)
            paint.color = alpha(cur, 60)
            val flat = orbitR * (0.2f + i * 0.17f)
            canvas.drawOval(-orbitR, -flat, orbitR, flat, paint)
            canvas.restore()
        }

        // chamakti chingariyan (particle dust) ghoomte hue
        paint.style = Paint.Style.FILL
        val dustR = base * 1.5f
        for ((ang, rf) in particles) {
            val a = Math.toRadians((ang + phase * 40f).toDouble())
            val r = dustR * rf
            val px = cx + r * cos(a).toFloat()
            val py = cy + r * sin(a).toFloat()
            val tw = 0.3f + 0.7f * abs(sin(phase * two * 2 + ang))
            paint.color = alpha(cur, (120 * tw).toInt())
            canvas.drawCircle(px, py, d(1.3f), paint)
        }

        // nikalti hui kiranen, jaisa energy spikes
        val spokeCount = 7
        for (i in 0 until spokeCount) {
            val ang = Math.toRadians(
                (i * (360f / spokeCount) + phase * 360f * (if (i % 2 == 0) 1.3f else -0.8f)).toDouble()
            )
            val len = base * (0.55f + 0.45f * abs(sin(phase * two * 2 + i)))
            val innerR = base * 0.24f
            val x1 = cx + innerR * cos(ang).toFloat()
            val y1 = cy + innerR * sin(ang).toFloat()
            val x2 = cx + len * cos(ang).toFloat()
            val y2 = cy + len * sin(ang).toFloat()
            paint.strokeWidth = d(1.3f)
            paint.color = alpha(cur, (60 + 90 * abs(sin(phase * two + i))).toInt())
            canvas.drawLine(x1, y1, x2, y2, paint)
        }

        // chamakta hua core, dil jaisa
        val coreR = base * (0.22f + breathe * 1.6f)
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            cx, cy, coreR * 2.4f,
            intArrayOf(0xFFFFFFFF.toInt(), alpha(cur, 235), alpha(cur, 0)),
            floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, coreR * 2.4f, paint)
        paint.shader = null
        canvas.restore()
    }
}

/** Gol mic / stop button, chamak ke saath. */
class MicButton(context: Context) : View(context) {
    var running: Boolean = false
        set(v) {
            field = v
            invalidate()
        }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) / 2f * 0.70f
        val c1 = if (running) 0xFFFF5C7A.toInt() else 0xFF7B61FF.toInt()
        val c2 = if (running) 0xFFB3274F.toInt() else 0xFF29D3FF.toInt()

        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            cx, cy, r * 1.45f,
            intArrayOf((c1 and 0x00FFFFFF) or (0x90 shl 24), (c1 and 0x00FFFFFF)),
            floatArrayOf(0.6f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, r * 1.45f, paint)

        paint.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, c1, c2, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = null

        paint.color = Color.WHITE
        if (running) {
            rect.set(cx - r * 0.30f, cy - r * 0.30f, cx + r * 0.30f, cy + r * 0.30f)
            canvas.drawRoundRect(rect, r * 0.08f, r * 0.08f, paint)
        } else {
            rect.set(cx - r * 0.17f, cy - r * 0.48f, cx + r * 0.17f, cy + r * 0.10f)
            canvas.drawRoundRect(rect, r * 0.17f, r * 0.17f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = r * 0.09f
            paint.strokeCap = Paint.Cap.ROUND
            rect.set(cx - r * 0.33f, cy - r * 0.27f, cx + r * 0.33f, cy + r * 0.38f)
            canvas.drawArc(rect, 0f, 180f, false, paint)
            canvas.drawLine(cx, cy + r * 0.38f, cx, cy + r * 0.54f, paint)
            canvas.drawLine(cx - r * 0.17f, cy + r * 0.54f, cx + r * 0.17f, cy + r * 0.54f, paint)
        }
    }
}

class MainActivity : Activity() {

    private class SetupRow(val root: LinearLayout, val badge: TextView)

    private lateinit var orb: OrbView
    private lateinit var humanoid: ParticleHumanoidView
    private lateinit var orbBox: FrameLayout
    private var usingHumanoid = false
    private lateinit var greetText: TextView
    private lateinit var voiceBtn: TextView
    private lateinit var pillsRow: LinearLayout
    private lateinit var replayPill: TextView
    private lateinit var speedPill: TextView
    private lateinit var soundPill: TextView
    private lateinit var endPill: TextView
    private lateinit var mic: MicButton
    private lateinit var stateText: TextView
    private lateinit var subText: TextView
    private lateinit var chatBox: LinearLayout
    private lateinit var chatScroll: ScrollView
    private lateinit var setupSheet: FrameLayout
    private lateinit var keyField: EditText
    private lateinit var elevenField: EditText
    private lateinit var fishField: EditText
    private lateinit var typeField: EditText
    private lateinit var rowMic: SetupRow
    private lateinit var rowAcc: SetupRow
    private lateinit var rowOverlay: SetupRow
    private lateinit var rowKey: SetupRow
    private lateinit var rowDnd: SetupRow
    private lateinit var gestureBtn: TextView
    private lateinit var wakeToggleBtn: TextView

    private val ui = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            ui.postDelayed(this, 400)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun round(color: Int, radiusDp: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun micOk() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun askMic() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(perms.toTypedArray(), 1)
    }

    private fun keySaved() =
        !getSharedPreferences("hinata", Context.MODE_PRIVATE).getString("key", "").isNullOrBlank()

    // ------------------------------------------------------------------ screen banana
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

        val root = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = dp(520).toFloat()
                setGradientCenter(0.5f, 0.28f)
                colors = intArrayOf(0xFF2A1F6B.toInt(), 0xFF111436.toInt(), 0xFF070914.toInt())
            }
        }

        val main = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(26), dp(18), dp(10))
        }

        // upar ki patti
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(TextView(this).apply {
            text = "HINATA"
            textSize = 18f
            letterSpacing = 0.3f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            setTextColor(0xFFFFFFFF.toInt())
        })
        top.addView(TextView(this).apply {
            text = "  v2"
            textSize = 11f
            setTextColor(0xFF7C89B0.toInt())
        })
        top.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        val voiceSp = getSharedPreferences("hinata", Context.MODE_PRIVATE)
        voiceBtn = TextView(this).apply {
            text = if (voiceSp.getBoolean("voiceOn", true)) "🔊" else "🔇"
            textSize = 20f
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        voiceBtn.setOnClickListener { toggleVoice() }
        top.addView(voiceBtn)
        gestureBtn = TextView(this).apply {
            text = "🖐"
            textSize = 20f
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        gestureBtn.setOnClickListener { toggleGesture() }
        top.addView(gestureBtn)
        top.addView(TextView(this).apply {
            text = "⚙"
            textSize = 22f
            setTextColor(0xFFB9C4EA.toInt())
            setPadding(dp(10), dp(4), dp(4), dp(4))
            setOnClickListener { setupSheet.visibility = View.VISIBLE }
        })
        main.addView(top)

        // status-patti: waqt + "Good afternoon" jaisa greeting (NORA-video se inspire)
        greetText = TextView(this).apply {
            textSize = 11f
            setTextColor(0xFF9FB0E0.toInt())
            gravity = Gravity.CENTER
            letterSpacing = 0.02f
            setPadding(0, dp(2), 0, 0)
        }
        main.addView(greetText)

        // Jarvis jaisa chamakta energy-orb (chehre ki photo ki jagah) — ya particle-insaan avatar,
        // dabakar der tak dabaye rakho (long-press) to dono ke beech badla ja sakta hai.
        orbBox = FrameLayout(this)
        orb = OrbView(this)
        humanoid = ParticleHumanoidView(this)
        usingHumanoid = getSharedPreferences("hinata", Context.MODE_PRIVATE).getString("avatarStyle", "orb") == "particle"
        orbBox.addView(
            if (usingHumanoid) humanoid else orb,
            FrameLayout.LayoutParams(dp(250), dp(250), Gravity.CENTER)
        )
        orbBox.setOnLongClickListener { switchAvatar(); true }
        main.addView(orbBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(250)))

        stateText = TextView(this).apply {
            textSize = 22f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
        }
        main.addView(stateText)
        subText = TextView(this).apply {
            textSize = 13f
            setTextColor(0xFF8D9AC4.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(2), 0, dp(6))
        }
        main.addView(subText)

        // call-control pill buttons (Replay / Speed / Sound / End) — sirf tab dikhti hain jab Hinata chalu ho
        pillsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
        }
        fun makePill(label: String, tint: Int): TextView = TextView(this).apply {
            text = label
            textSize = 11f
            setTextColor(0xFFFFFFFF.toInt())
            background = round(tint, 20, 0x33FFFFFF)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(4); marginEnd = dp(4) }
        }
        replayPill = makePill("🔁 Replay", 0x26FFFFFF)
        speedPill = makePill("⏩ ${fmtSpeed(Bus.speakRate)}", 0x26FFFFFF)
        soundPill = makePill(if (voiceSp.getBoolean("voiceOn", true)) "🔊 On" else "🔇 Off", 0x26FFFFFF)
        endPill = makePill("⏹ End", 0x40FF5C7A.toInt())
        replayPill.setOnClickListener { VoiceService.instance?.replayLast() }
        speedPill.setOnClickListener {
            val s = VoiceService.instance?.cycleSpeed() ?: Bus.speakRate
            speedPill.text = "⏩ ${fmtSpeed(s)}"
        }
        soundPill.setOnClickListener { toggleVoice() }
        endPill.setOnClickListener { toggle() }
        pillsRow.addView(replayPill)
        pillsRow.addView(speedPill)
        pillsRow.addView(soundPill)
        pillsRow.addView(endPill)
        main.addView(pillsRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(2); bottomMargin = dp(4) })

        // baat-cheet
        chatBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        chatScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(chatBox)
        }
        main.addView(chatScroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // likhne ka box
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = round(0x22FFFFFF, 28, 0x33FFFFFF)
            setPadding(dp(16), dp(2), dp(6), dp(2))
        }
        typeField = EditText(this).apply {
            hint = "Yahan likhkar baat kijiye…"
            setHintTextColor(0xFF6F7BA3.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 15f
            background = null
            maxLines = 3
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    sendTyped()
                    true
                } else {
                    false
                }
            }
        }
        inputRow.addView(typeField, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        inputRow.addView(TextView(this).apply {
            text = "➤"
            textSize = 18f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xFF6C4DFF.toInt(), 0xFF29D3FF.toInt())
            ).apply { shape = GradientDrawable.OVAL }
            setOnClickListener { sendTyped() }
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        main.addView(inputRow, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        // neeche bada button
        mic = MicButton(this).apply { setOnClickListener { toggle() } }
        main.addView(mic, LinearLayout.LayoutParams(dp(92), dp(92)).apply { gravity = Gravity.CENTER_HORIZONTAL })

        root.addView(main, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // ---- setup parda ----
        setupSheet = FrameLayout(this).apply {
            setBackgroundColor(0xE6070914.toInt())
            visibility = View.GONE
            isClickable = true
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = round(0xFF141A38.toInt(), 24, 0x33FFFFFF)
            setPadding(dp(18), dp(18), dp(18), dp(18))
        }
        card.addView(TextView(this).apply {
            text = "Setup"
            textSize = 20f
            setTextColor(0xFFFFFFFF.toInt())
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        })
        card.addView(TextView(this).apply {
            text = "Jo ✗ ya ! dikhe, use dabao."
            textSize = 13f
            setTextColor(0xFF8D9AC4.toInt())
            setPadding(0, dp(2), 0, dp(8))
        })
        rowMic = setupRow("Mic ki ijaazat") { askMic() }
        rowAcc = setupRow("Accessibility (phone chalane ke liye)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        rowOverlay = setupRow("Display over other apps") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        rowDnd = setupRow("Do Not Disturb control (phone control ke liye)") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }
        rowKey = setupRow("Gemini key") { }
        card.addView(rowMic.root)
        card.addView(rowAcc.root)
        card.addView(rowOverlay.root)
        card.addView(rowDnd.root)
        card.addView(rowKey.root)

        keyField = EditText(this).apply {
            hint = "Gemini key yahan paste karo"
            setHintTextColor(0xFF6F7BA3.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(getSharedPreferences("hinata", Context.MODE_PRIVATE).getString("key", ""))
            setSingleLine()
            background = round(0x22FFFFFF, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        card.addView(keyField, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        card.addView(TextView(this).apply {
            text = "Awaaz (optional): koi ek ya dono bharo, ek khatam ho to dusri khud chal jayegi"
            textSize = 12f
            setTextColor(0xFF8D9AC4.toInt())
            setPadding(0, dp(12), 0, dp(2))
        })
        val sp = getSharedPreferences("hinata", Context.MODE_PRIVATE)
        elevenField = EditText(this).apply {
            hint = "ElevenLabs key yahan paste karo"
            setHintTextColor(0xFF6F7BA3.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(sp.getString("elevenKey", ""))
            setSingleLine()
            background = round(0x22FFFFFF, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        card.addView(elevenField, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        fishField = EditText(this).apply {
            hint = "Fish Audio key yahan paste karo"
            setHintTextColor(0xFF6F7BA3.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(sp.getString("fishKey", ""))
            setSingleLine()
            background = round(0x22FFFFFF, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        card.addView(fishField, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })

        card.addView(pillButton("Keys save karo", 0xFF5B4BFF.toInt()) {
            getSharedPreferences("hinata", Context.MODE_PRIVATE).edit()
                .putString("key", keyField.text.toString().trim())
                .putString("elevenKey", elevenField.text.toString().trim())
                .putString("fishKey", fishField.text.toString().trim())
                .apply()
            Bus.line("(Keys save ho gayi)")
        })
        wakeToggleBtn = pillButton(wakeWordLabel(), 0xFF2B3466.toInt()) {
            val sp = getSharedPreferences("hinata", Context.MODE_PRIVATE)
            val now = !sp.getBoolean("wakeWordOn", true)
            sp.edit().putBoolean("wakeWordOn", now).apply()
            wakeToggleBtn.text = wakeWordLabel()
            Bus.line(if (now) "('Hey Hinata' ab phone restart hote hi khud chalu ho jayegi)" else "('Hey Hinata' auto-start band kar diya)")
        }
        card.addView(wakeToggleBtn)
        card.addView(pillButton("Band karo", 0x33FFFFFF) { setupSheet.visibility = View.GONE })

        setupSheet.addView(card, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER
        ).apply { setMargins(dp(18), 0, dp(18), 0) })
        root.addView(setupSheet)

        setContentView(root)
    }

    /** Ab haath-ishaara VoiceService (jo background me bhi chalti hai) ke zariye chalta hai,
     *  taaki "home jao" jaisa ishaara khud is app ko band na kar de — camera bahar bhi chalti rahe. */
    private fun toggleGesture() {
        val svc = VoiceService.instance
        if (svc == null) {
            Bus.line("(Pehle neeche wala mic button dabao Hinata ko ON karne ke liye, fir haath-ishaara kaam karega)")
            return
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 2)
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Bus.line("(Pehle ⚙ Setup me 'Display over other apps' ki ijaazat do)")
            return
        }
        val nowOn = svc.toggleGestureOverlay()
        gestureBtn.text = if (nowOn) "🖐️" else "🖐"
        if (nowOn) {
            Bus.line("(Haath-ishaara mode chalu — ab app ke bahar bhi kaam karega: khula haath=torch on, I-love-you=torch off, mutthi=home, ungli upar=back, victory=screenshot, thumbs up/down=volume)")
        } else {
            Bus.line("(Haath-ishaara mode band)")
        }
    }

    private fun fmtSpeed(v: Float): String = if (v == v.toInt().toFloat()) "${v.toInt()}x" else "${v}x"

    private fun wakeWordLabel(): String {
        val on = getSharedPreferences("hinata", Context.MODE_PRIVATE).getBoolean("wakeWordOn", true)
        return if (on) "🎙️ 'Hey Hinata' auto-start: ON" else "🎙️ 'Hey Hinata' auto-start: OFF"
    }

    private fun toggleVoice() {
        val sp = getSharedPreferences("hinata", Context.MODE_PRIVATE)
        val nowOn = !sp.getBoolean("voiceOn", true)
        sp.edit().putBoolean("voiceOn", nowOn).apply()
        voiceBtn.text = if (nowOn) "🔊" else "🔇"
        soundPill.text = if (nowOn) "🔊 On" else "🔇 Off"
        Bus.line(if (nowOn) "(Awaaz on — ab bolkar jawab degi)" else "(Awaaz off — ab chup-chaap kaam karegi, bina bole)")
    }

    /** Orb ko der tak dabane par energy-orb aur particle-insaan avatar ke beech switch karo. */
    private fun switchAvatar() {
        usingHumanoid = !usingHumanoid
        orbBox.removeAllViews()
        orbBox.addView(
            if (usingHumanoid) humanoid else orb,
            FrameLayout.LayoutParams(dp(250), dp(250), Gravity.CENTER)
        )
        getSharedPreferences("hinata", Context.MODE_PRIVATE).edit()
            .putString("avatarStyle", if (usingHumanoid) "particle" else "orb").apply()
        Bus.line(if (usingHumanoid) "(Avatar: particle insaan)" else "(Avatar: energy-orb)")
    }

    private fun setupRow(label: String, onClick: () -> Unit): SetupRow {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = round(0x18FFFFFF, 14)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        val badge = TextView(this).apply {
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(0xFF0A0E1C.toInt())
        }
        row.addView(badge, LinearLayout.LayoutParams(dp(28), dp(28)))
        row.addView(TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(0xFFE6EBFF.toInt())
            setPadding(dp(12), 0, 0, 0)
        })
        return SetupRow(row, badge)
    }

    private fun pillButton(label: String, color: Int, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        textSize = 15f
        setTextColor(0xFFFFFFFF.toInt())
        gravity = Gravity.CENTER
        background = round(color, 26)
        setPadding(0, dp(13), 0, dp(13))
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) }
    }

    // ------------------------------------------------------------------ chat bubbles
    private fun bubble(text: String, user: Boolean): TextView = TextView(this).apply {
        this.text = text
        textSize = 15f
        maxWidth = (resources.displayMetrics.widthPixels * 0.78f).toInt()
        setTextColor(if (user) 0xFFFFFFFF.toInt() else 0xFFE6EBFF.toInt())
        setPadding(dp(14), dp(10), dp(14), dp(10))
        val r = dp(18).toFloat()
        val s = dp(4).toFloat()
        background = if (user) {
            GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0xFF6C4DFF.toInt(), 0xFF3D7BFF.toInt())).apply {
                cornerRadii = floatArrayOf(r, r, r, r, s, s, r, r)
            }
        } else {
            GradientDrawable().apply {
                setColor(0x26FFFFFF)
                setStroke(dp(1), 0x33FFFFFF)
                cornerRadii = floatArrayOf(s, s, r, r, r, r, r, r)
            }
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = if (user) Gravity.END else Gravity.START
            topMargin = dp(8)
        }
    }

    private fun caption(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(0xFF6F7BA3.toInt())
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(4) }
    }

    private fun addLine(s: String) {
        val v: View = when {
            s.isBlank() || s.trim().startsWith("(sun rahi") -> return
            s.startsWith("Aap:") -> bubble(s.removePrefix("Aap:").trim(), true)
            s.startsWith("Hinata:") -> bubble(s.removePrefix("Hinata:").trim(), false)
            else -> caption(s.trim())
        }
        chatBox.addView(v)
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    // ------------------------------------------------------------------ likhkar baat
    private fun sendTyped() {
        val text = typeField.text.toString().trim()
        if (text.isEmpty()) return
        typeField.setText("")
        Bus.line("Aap: $text")
        val ctx = applicationContext
        Thread {
            val reply = try {
                Brain.respond(ctx, text) { Bus.line("   ($it)") }
            } catch (e: Exception) {
                "Maaf kijiye boss, kuch gadbad ho gayi."
            }
            Bus.line("Hinata: $reply")
        }.start()
    }

    // ------------------------------------------------------------------ chalana aur dikhana
    private fun toggle() {
        if (Bus.running) {
            stopService(Intent(this, VoiceService::class.java))
        } else {
            if (!micOk()) {
                askMic()
                return
            }
            ContextCompat.startForegroundService(this, Intent(this, VoiceService::class.java))
        }
    }

    private fun setBadge(row: SetupRow, ok: Boolean) {
        row.badge.text = if (ok) "✓" else "!"
        row.badge.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (ok) 0xFF4DFFB0.toInt() else 0xFFFFC857.toInt())
        }
    }

    private fun refresh() {
        setBadge(rowMic, micOk())
        setBadge(rowAcc, HinataAccessibility.instance != null)
        setBadge(rowOverlay, Settings.canDrawOverlays(this))
        setBadge(rowDnd, (getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager).isNotificationPolicyAccessGranted)
        setBadge(rowKey, keySaved())

        val running = Bus.running
        mic.running = running
        val st = Bus.state
        val avatarState = when {
            !running -> 0
            st.contains("Sun") -> 1
            st.contains("Soch") || st.contains("Kaam") -> 2
            st.contains("Bol") -> 3
            else -> 0
        }
        orb.state = avatarState
        humanoid.state = avatarState
        stateText.text = if (running) st else "Tayyar"
        val svcAwake = VoiceService.instance?.awake ?: true
        subText.text = when {
            running && !svcAwake -> "Chup-chaap hoon — 'Hinata' boliye jagane ke liye"
            running -> "Boliye, main sun rahi hoon"
            else -> "Neeche ka button dabakar mujhe jagaiye"
        }
        gestureBtn.text = if (VoiceService.instance?.gestureOn == true) "🖐️" else "🖐"
        pillsRow.visibility = if (running) View.VISIBLE else View.GONE

        val cal = java.util.Calendar.getInstance()
        val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
        val greet = when {
            hour < 5 -> "Good night"
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            hour < 21 -> "Good evening"
            else -> "Good night"
        }
        val time = String.format(java.util.Locale.ENGLISH, "%02d:%02d", hour, cal.get(java.util.Calendar.MINUTE))
        val date = java.text.SimpleDateFormat("EEE, d MMM", java.util.Locale.ENGLISH).format(cal.time)
        greetText.text = "$time · $date  ·  $greet, Boss"
    }

    override fun onResume() {
        super.onResume()
        chatBox.removeAllViews()
        Bus.all().lines().forEach { addLine(it) }
        Bus.onLine = { s -> runOnUiThread { addLine(s) } }
        if (!micOk() || HinataAccessibility.instance == null || !keySaved()) {
            setupSheet.visibility = View.VISIBLE
        }
        ui.post(ticker)
    }

    override fun onPause() {
        ui.removeCallbacks(ticker)
        Bus.onLine = null
        // gesture overlay VoiceService ke andar chalta hai, isliye app chhodne par band nahi hota
        super.onPause()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 2 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            toggleGesture()
        }
    }
}
