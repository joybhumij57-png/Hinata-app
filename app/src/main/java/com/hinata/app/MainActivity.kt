package com.hinata.app

import android.Manifest
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Outline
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
import android.view.ViewOutlineProvider
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat

class MainActivity : Activity() {

    private lateinit var logView: TextView
    private lateinit var logScroll: ScrollView
    private lateinit var ring: View
    private lateinit var statusChip: TextView
    private lateinit var toggleBtn: TextView
    private lateinit var rowMic: TextView
    private lateinit var rowAcc: TextView
    private lateinit var rowOverlay: TextView
    private lateinit var rowKey: TextView
    private lateinit var setupCard: LinearLayout
    private lateinit var keyField: EditText

    private var pulse: ObjectAnimator? = null
    private val ui = Handler(Looper.getMainLooper())
    private var setupShown = false

    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            ui.postDelayed(this, 600)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun shape(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }

    private fun row(onClick: () -> Unit): TextView = TextView(this).apply {
        textSize = 15f
        setTextColor(0xFFE6EBFF.toInt())
        background = shape(0x22FFFFFF, 12)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) }
    }

    private fun micOk() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun askMic() {
        val perms = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) perms.add(Manifest.permission.POST_NOTIFICATIONS)
        requestPermissions(perms.toTypedArray(), 1)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sp = getSharedPreferences("hinata", MODE_PRIVATE)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF0A0E1C.toInt(), 0xFF1B1546.toInt())
            )
            setPadding(dp(18), dp(28), dp(18), dp(14))
        }

        // ---- chehra + chamakta ghera ----
        val avatar = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(210), dp(210)).apply { gravity = Gravity.CENTER_HORIZONTAL }
        }
        ring = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x00000000)
                setStroke(dp(4), 0xFF7FE9FF.toInt())
            }
            alpha = 0.5f
        }
        avatar.addView(ring, FrameLayout.LayoutParams(dp(204), dp(204), Gravity.CENTER))
        val face = ImageView(this).apply {
            setImageResource(R.drawable.hinata_face)
            scaleType = ImageView.ScaleType.CENTER_CROP
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
        }
        avatar.addView(face, FrameLayout.LayoutParams(dp(170), dp(170), Gravity.CENTER))
        root.addView(avatar)

        root.addView(TextView(this).apply {
            text = "Hinata"
            textSize = 28f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        })
        root.addView(TextView(this).apply {
            text = "आपकी अपनी AI साथी"
            textSize = 13f
            setTextColor(0xFF9FB0D9.toInt())
            gravity = Gravity.CENTER
        })

        statusChip = TextView(this).apply {
            textSize = 14f
            setTextColor(0xFF0A0E1C.toInt())
            background = shape(0xFF7FE9FF.toInt(), 20)
            setPadding(dp(16), dp(6), dp(16), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(12) }
        }
        root.addView(statusChip)

        // ---- bada chalu/band button ----
        toggleBtn = TextView(this).apply {
            textSize = 18f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(16))
            setOnClickListener { toggle() }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        root.addView(toggleBtn)

        // ---- setup ----
        val setupToggle = TextView(this).apply {
            text = "⚙  Setup"
            textSize = 14f
            setTextColor(0xFF9FB0D9.toInt())
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(4))
            setOnClickListener {
                setupShown = !setupShown
                setupCard.visibility = if (setupShown) View.VISIBLE else View.GONE
            }
        }
        root.addView(setupToggle)

        setupCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        rowMic = row { askMic() }
        rowAcc = row { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        rowOverlay = row {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        rowKey = row { }
        keyField = EditText(this).apply {
            hint = "Gemini key yahan paste karo"
            setHintTextColor(0xFF8892A6.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(sp.getString("key", ""))
            setSingleLine()
        }
        val saveKey = row {
            sp.edit().putString("key", keyField.text.toString().trim()).apply()
            Bus.line("(Key save ho gayi)")
        }.apply { text = "💾  Key save karo" }
        setupCard.addView(rowMic)
        setupCard.addView(rowAcc)
        setupCard.addView(rowOverlay)
        setupCard.addView(rowKey)
        setupCard.addView(keyField)
        setupCard.addView(saveKey)
        setupCard.visibility = View.GONE
        root.addView(setupCard)

        // ---- baat-cheet ka log ----
        logScroll = ScrollView(this).apply {
            background = shape(0x22FFFFFF, 14)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { topMargin = dp(12) }
        }
        logView = TextView(this).apply {
            setTextColor(0xFFD2DBF5.toInt())
            textSize = 14f
            setPadding(dp(12), dp(10), dp(12), dp(10))
            text = Bus.all()
        }
        logScroll.addView(logView)
        root.addView(logScroll)

        setContentView(root)
    }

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

    private fun refresh() {
        val accOk = HinataAccessibility.instance != null
        val overlayOk = Settings.canDrawOverlays(this)
        val keyOk = !getSharedPreferences("hinata", MODE_PRIVATE).getString("key", "").isNullOrBlank()
        val mic = micOk()
        rowMic.text = (if (mic) "✓  " else "✗  ") + "Mic ki ijaazat"
        rowAcc.text = (if (accOk) "✓  " else "✗  ") + "Accessibility chalu"
        rowOverlay.text = (if (overlayOk) "✓  " else "✗  ") + "Display over other apps"
        rowKey.text = (if (keyOk) "✓  " else "✗  ") + "Gemini key save hai"

        val running = Bus.running
        toggleBtn.text = if (running) "■  Hinata band karo" else "▶  Hinata chalu karo"
        toggleBtn.background = shape(if (running) 0xFFB3374F.toInt() else 0xFF5B4BFF.toInt(), 28)
        statusChip.text = if (running) Bus.state else "तैयार"
        if (running) startPulse() else stopPulse()
    }

    private fun startPulse() {
        if (pulse != null) return
        pulse = ObjectAnimator.ofPropertyValuesHolder(
            ring,
            PropertyValuesHolder.ofFloat("scaleX", 1f, 1.1f),
            PropertyValuesHolder.ofFloat("scaleY", 1f, 1.1f),
            PropertyValuesHolder.ofFloat("alpha", 1f, 0.3f)
        ).apply {
            duration = 900
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            start()
        }
    }

    private fun stopPulse() {
        pulse?.cancel()
        pulse = null
        ring.scaleX = 1f
        ring.scaleY = 1f
        ring.alpha = 0.5f
    }

    override fun onResume() {
        super.onResume()
        logView.text = Bus.all()
        Bus.onLine = { s ->
            runOnUiThread {
                logView.append(s + "\n")
                logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
            }
        }
        if (!micOk() || HinataAccessibility.instance == null) {
            setupShown = true
            setupCard.visibility = View.VISIBLE
        }
        ui.post(ticker)
    }

    override fun onPause() {
        ui.removeCallbacks(ticker)
        Bus.onLine = null
        stopPulse()
        super.onPause()
    }
}
