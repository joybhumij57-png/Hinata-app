package com.hinata.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlin.math.abs
import java.util.Locale

/** Hinata ki sunne-bolne wali service: bolti hai, phir sunti hai (apni awaaz nahi sunti). */
class VoiceService : Service(), RecognitionListener, TextToSpeech.OnInitListener {

    companion object {
        @Volatile var instance: VoiceService? = null
    }

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var player: MediaPlayer? = null
    private var running = false
    private var speaking = false
    private var exitAfterSpeech = false
    /** false = "Hey Hinata" sunne ka chup-chaap standby mode (bina greeting/response). */
    var awake = true
        private set
    /** true matlab 'bye/exit' kehne par poori tarah band hone ke bajaye wapas standby me chali jaayegi. */
    private var wakeCapable = false
    private var hasFocus = false
    private val audioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private var focusRequest: AudioFocusRequest? = null
    private val focusListener = AudioManager.OnAudioFocusChangeListener { }

    /** Background music ko pura band karne ke bajaye sirf halka "duck" (dheema) karne ko kaho,
     *  taaki mic sunte waqt gaana ruke na, sirf aawaaz kam ho jaye. */
    private fun requestDuckFocus() {
        if (hasFocus) return
        hasFocus = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            )
        }
    }

    /** Sunna/bolna khatam, music ko wapas poori aawaaz me chhod do. */
    private fun releaseFocus() {
        if (!hasFocus) return
        hasFocus = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        } else {
            @Suppress("DEPRECATION")
            audioManager.abandonAudioFocus(focusListener)
        }
    }

    private var windowManager: WindowManager? = null
    private var bubble: OrbView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private val bubbleTicker = object : Runnable {
        override fun run() {
            val st = Bus.state
            bubble?.state = when {
                st.contains("Sun") -> 1
                st.contains("Soch") || st.contains("kaam") -> 2
                st.contains("Bol") -> 3
                else -> 0
            }
            handler.postDelayed(this, 350)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel("hinata", "Hinata", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 0, Intent(this, VoiceService::class.java).setAction("STOP"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n: Notification = NotificationCompat.Builder(this, "hinata")
            .setContentTitle("Hinata sun rahi hai")
            .setContentText("Band karne ke liye 'Band' dabao")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .addAction(0, "Band", stop)
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(this, 1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        tts = TextToSpeech(this, this)
        addBubble()
        handler.post(bubbleTicker)
        registerReceiver(batteryLowReceiver, IntentFilter(Intent.ACTION_BATTERY_LOW))
    }

    /** JARVIS jaisi ek chhoti proactive aadat: battery kam ho to khud bata do, boss ke pooche bina. */
    private val batteryLowReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (running && !speaking) say("Boss, phone ki battery kam ho gayi hai, charger laga lijiye.")
        }
    }

    /** Siri jaisa chhota chamakta button, jo kisi bhi app ke upar tairta rehta hai. */
    private fun addBubble() {
        if (!Settings.canDrawOverlays(this)) {
            Bus.line("(Floating button ke liye 'Display over other apps' ki ijaazat chahiye)")
            return
        }
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val size = (64 * resources.displayMetrics.density).toInt()
        val type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        val params = WindowManager.LayoutParams(
            size, size, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = (16 * resources.displayMetrics.density).toInt()
        params.y = (120 * resources.displayMetrics.density).toInt()
        bubbleParams = params

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        val orb = OrbView(this).apply {
            setOnTouchListener { _, ev ->
                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.rawX; downY = ev.rawY
                        startX = params.x; startY = params.y
                        moved = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.rawX - downX
                        val dy = ev.rawY - downY
                        if (abs(dx) > 10 || abs(dy) > 10) moved = true
                        params.x = startX + dx.toInt()
                        params.y = startY + dy.toInt()
                        try { wm.updateViewLayout(this, params) } catch (e: Exception) {}
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            val open = Intent(this@VoiceService, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            startActivity(open)
                        }
                        true
                    }
                    else -> false
                }
            }
        }
        bubble = orb
        try {
            wm.addView(orb, params)
        } catch (e: Exception) {
            Bus.line("(Floating button nahi dikh paya)")
        }
    }

    private fun removeBubble() {
        try {
            bubble?.let { windowManager?.removeView(it) }
        } catch (e: Exception) {
        }
        bubble = null
    }

    // ---- haath-ishaara overlay (camera + MediaPipe), app ke bahar bhi chalta hai ----
    var gestureOn = false
        private set
    private var gestureWindow: android.widget.FrameLayout? = null
    private var gestureEngine: GestureEngine? = null

    fun toggleGestureOverlay(): Boolean {
        return if (gestureOn) { stopGestureOverlay(); false } else { startGestureOverlay(); gestureOn }
    }

    private fun startGestureOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Bus.line("(Haath-ishaara ke liye 'Display over other apps' ki ijaazat chahiye)")
            return
        }
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        windowManager = wm
        val w = (130 * resources.displayMetrics.density).toInt()
        val h = (170 * resources.displayMetrics.density).toInt()
        val params = WindowManager.LayoutParams(
            w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.END
        params.x = (14 * resources.displayMetrics.density).toInt()
        params.y = (120 * resources.displayMetrics.density).toInt()

        val box = android.widget.FrameLayout(this)
        val previewView = androidx.camera.view.PreviewView(this).apply {
            scaleType = androidx.camera.view.PreviewView.ScaleType.FILL_CENTER
        }
        val handOverlay = HandOverlayView(this)
        box.addView(previewView, android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.MATCH_PARENT
        ))
        box.addView(handOverlay, android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.MATCH_PARENT
        ))

        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0
        box.setOnTouchListener { _, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY
                    startX = params.x; startY = params.y
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    // END gravity hai isliye x ulta chalta hai
                    params.x = startX - (ev.rawX - downX).toInt()
                    params.y = startY + (ev.rawY - downY).toInt()
                    try { wm.updateViewLayout(box, params) } catch (_: Exception) {}
                    true
                }
                else -> false
            }
        }

        try {
            wm.addView(box, params)
            gestureWindow = box
        } catch (e: Exception) {
            Bus.line("(Haath-ishaara box nahi dikh paya: ${e.message})")
            return
        }

        gestureEngine = GestureEngine(
            context = this,
            previewView = previewView,
            overlay = handOverlay,
            onGesture = { gestureName ->
                val cmd = gestureToCommand(gestureName) ?: return@GestureEngine
                Bus.line("(ishaara: $gestureName)")
                val ctx = applicationContext
                Thread {
                    val reply = try { Brain.respond(ctx, cmd) { } } catch (e: Exception) { null }
                    if (reply != null) Bus.line("Hinata: $reply")
                }.start()
            },
            onSwipe = { dir ->
                Thread {
                    try {
                        val acc = HinataAccessibility.instance
                        when (dir) {
                            "up" -> acc?.scroll(true)
                            "down" -> acc?.scroll(false)
                            "left" -> acc?.swipeHorizontal(false)
                            "right" -> acc?.swipeHorizontal(true)
                        }
                    } catch (_: Exception) {}
                }.start()
            },
            onCursor = { xNorm, yNorm, pinching ->
                if (mouseMode) postCursorUpdate(xNorm, yNorm, pinching)
            }
        )
        gestureEngine?.start()
        gestureOn = true
    }

    private fun stopGestureOverlay() {
        stopMouseMode()
        try { gestureEngine?.stop() } catch (_: Exception) {}
        gestureEngine = null
        try { gestureWindow?.let { windowManager?.removeView(it) } } catch (_: Exception) {}
        gestureWindow = null
        gestureOn = false
    }

    // ---- "air mouse" — haath se pura screen par cursor chalana, pinch se click ----
    var mouseMode = false
        private set
    private var cursorView: CursorDotView? = null
    private var cursorParams: WindowManager.LayoutParams? = null
    private var wasPinching = false
    private var lastClickAt = 0L
    private var smoothX = -1f
    private var smoothY = -1f

    // Camera har frame (jaise 15-30 baar/second) onCursor() bulati hai. Pehle yeh har baar
    // handler.post{} kar deta tha — agar main thread thoda bhi busy ho (bolna/TTS, UI, etc.)
    // to post-kiye hue purane frame line mein jama ho jaate the aur cursor "peeche se pakadte"
    // hue dikhta tha (lag jaisa). Ab sirf EK update kabhi bhi pending rehta hai, baaki sab
    // naye values pe seedha overwrite ho jaate hain — isse cursor hamesha latest position
    // dikhata hai, line mein atak kar purana data nahi chalata.
    @Volatile private var pendingCursorX = 0f
    @Volatile private var pendingCursorY = 0f
    @Volatile private var pendingPinching = false
    private val cursorUpdateScheduled = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun postCursorUpdate(xNorm: Float, yNorm: Float, pinching: Boolean) {
        pendingCursorX = xNorm; pendingCursorY = yNorm; pendingPinching = pinching
        if (cursorUpdateScheduled.compareAndSet(false, true)) {
            handler.post {
                cursorUpdateScheduled.set(false)
                updateCursor(pendingCursorX, pendingCursorY, pendingPinching)
            }
        }
    }

    /** Brain se bulaya jaata hai jab user "mouse chalu/band karo" bole.
     *  NOTE: voice command ek background Thread par process hota hai, lekin View banana aur
     *  WindowManager.addView() sirf main/UI thread par chal sakte hain — isliye yahan kaam ko
     *  main thread par post karte hain. Iska matlab yeh turant "ho gaya" nahi bata sakta,
     *  isliye jab haath-ishaara 🖐 pehle se on ho, hum turant "chalu ho rahi hai" maan lete hain
     *  aur agar permission jaisi koi asli dikkat aaye to Bus.line() se alag se bata dete hain. */
    fun setMouseMode(on: Boolean): Boolean {
        if (on && !gestureOn) return false
        handler.post { if (on) startMouseMode() else stopMouseMode() }
        return on
    }

    private fun startMouseMode() {
        if (mouseMode) return
        if (!gestureOn) { Bus.line("(Pehle haath-ishaara 🖐 mode chalu karo)"); return }
        if (!Settings.canDrawOverlays(this)) { Bus.line("(Mouse ke liye 'Display over other apps' ijaazat chahiye)"); return }
        val wm = (windowManager ?: getSystemService(WINDOW_SERVICE) as WindowManager).also { windowManager = it }
        val cw = (22 * resources.displayMetrics.density).toInt()
        val ch = (32 * resources.displayMetrics.density).toInt()
        val params = WindowManager.LayoutParams(
            cw, ch, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        val dot = CursorDotView(this)
        try {
            wm.addView(dot, params)
            cursorView = dot
            cursorParams = params
            mouseMode = true
        } catch (e: Exception) {
            Bus.line("(Mouse cursor nahi dikh paaya: ${e.message})")
        }
    }

    private fun stopMouseMode() {
        try { cursorView?.let { windowManager?.removeView(it) } } catch (_: Exception) {}
        cursorView = null
        cursorParams = null
        mouseMode = false
        wasPinching = false
        smoothX = -1f; smoothY = -1f
    }

    /** Har camera frame par bulaya jaata hai (main thread par) — cursor ko move karo, pinch par tap karo.
     *  Cursor ek asli mouse-pointer (teer/arrow) jaisa dikhta hai — iski nok (tip), yaani jahan se
     *  vah "point" karta hai, view ke top-left corner par hai, bilkul laptop ke cursor ki tarah.
     *  Raw camera reading thodi kaanpti (jitter) hoti hai, isliye halka sa smoothing lagaya hai
     *  taaki cursor bina jhatke, seedha haath ke saath chale — zyada smoothing nahi, warna
     *  cursor peeche chalne wala (laggy) lagne lagta hai. */
    private fun updateCursor(xNormRaw: Float, yNormRaw: Float, pinching: Boolean) {
        val dot = cursorView ?: return
        val params = cursorParams ?: return
        val dm = resources.displayMetrics
        val cw = (22 * dm.density).toInt()
        val ch = (32 * dm.density).toInt()

        if (smoothX < 0f) { smoothX = xNormRaw; smoothY = yNormRaw } else {
            val a = 0.55f // zyada rakha taaki responsiveness bani rahe, bas chhoti kaanp hat jaaye
            smoothX += (xNormRaw - smoothX) * a
            smoothY += (yNormRaw - smoothY) * a
        }

        val tipX = (smoothX.coerceIn(0f, 1f) * dm.widthPixels).toInt()
        val tipY = (smoothY.coerceIn(0f, 1f) * dm.heightPixels).toInt()
        params.x = tipX.coerceIn(0, dm.widthPixels - cw)
        params.y = tipY.coerceIn(0, dm.heightPixels - ch)
        dot.pinching = pinching
        try { windowManager?.updateViewLayout(dot, params) } catch (_: Exception) {}
        dot.invalidate()

        val now = android.os.SystemClock.uptimeMillis()
        if (pinching && !wasPinching && now - lastClickAt > 700) {
            lastClickAt = now
            val tapX = params.x.toFloat()
            val tapY = params.y.toFloat()
            Thread {
                try { HinataAccessibility.instance?.tapAt(tapX, tapY) } catch (_: Exception) {}
            }.start()
        }
        wasPinching = pinching
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") {
            stopSelf()
            return START_NOT_STICKY
        }
        wakeCapable = getSharedPreferences("hinata", MODE_PRIVATE).getBoolean("wakeWordOn", true)
        if (intent?.action == "WAKE_MODE") {
            awake = false
        }
        running = true
        Bus.running = true
        Bus.state = "Chalu ho rahi hoon…"
        Bus.line("(Hinata chalu)")
        return START_STICKY
    }

    override fun onInit(status: Int) {
        val t = tts ?: return
        if (status != TextToSpeech.SUCCESS) {
            Bus.line("(Awaaz engine nahi mila)")
            return
        }
        t.language = Locale("hi", "IN")
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) = afterSpeech()
            @Deprecated("old API")
            override fun onError(id: String?) = afterSpeech()
        })
        if (awake) {
            say("Namaste boss! Main Hinata hoon. Bataiye, kya karun?")
        } else {
            Bus.state = "'Hey Hinata' ka intezaar…"
            Bus.line("(Chup-chaap khadi hoon — 'Hinata' boliye jagane ke liye)")
            listen()
        }
    }

    private fun afterSpeech() {
        handler.post {
            speaking = false
            if (exitAfterSpeech) {
                exitAfterSpeech = false
                if (wakeCapable) {
                    // poori tarah band hone ke bajaye chup-chaap "Hey Hinata" sunne wapas chali jao
                    awake = false
                    Bus.state = "'Hey Hinata' ka intezaar…"
                    Bus.line("(Khadi hoon — 'Hinata' boliye jagane ke liye)")
                    handler.postDelayed({ listen() }, 400)
                } else {
                    stopSelf()
                }
            } else if (running) {
                handler.postDelayed({ listen() }, 500)     // bolna khatam, thoda ruk ke mic kholo
            }
        }
    }

    /** boss ne dono me se koi key di hai to pehle wahi try karo (ElevenLabs, phir Fish Audio),
     *  warna seedha phone ki awaaz. Dono fail ho jayein to bhi phone ki awaaz bol deti hai. */
    private fun voiceOn(ctx: android.content.Context) =
        ctx.getSharedPreferences("hinata", MODE_PRIVATE).getBoolean("voiceOn", true)

    private fun say(text: String) {
        Bus.line("Hinata: $text")
        Bus.lastReply = text
        val ctx = applicationContext
        if (!voiceOn(ctx)) {
            // Awaaz band hai boss ne — chup-chaap kaam turant karte jao, bina bole
            Bus.state = "Tayyar"
            afterSpeech()
            return
        }
        Bus.state = "Bol rahi hoon…"
        speaking = true
        recognizer?.cancel()
        val hasOnlineVoice = Voice.elevenKey(ctx).isNotEmpty() || Voice.fishKey(ctx).isNotEmpty()
        if (!hasOnlineVoice) {
            speakDevice(text)
            return
        }
        Thread {
            val result = try {
                Voice.synthesize(ctx, text)
            } catch (e: Exception) {
                null
            }
            handler.post {
                if (result != null) {
                    Bus.line("   (awaaz: ${result.second})")
                    playAudio(text, result.first)
                } else {
                    speakDevice(text)
                }
            }
        }.start()
    }

    private fun speakDevice(text: String) {
        val latin = text.count { it.code < 128 } > text.length * 0.7
        tts?.language = if (latin) Locale("en", "IN") else Locale("hi", "IN")
        tts?.setSpeechRate(Bus.speakRate)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "u" + System.currentTimeMillis())
    }

    private fun playAudio(text: String, bytes: ByteArray) {
        try {
            val f = Voice.saveToTemp(applicationContext, bytes)
            player?.release()
            player = MediaPlayer().apply {
                setDataSource(f.absolutePath)
                setOnCompletionListener { afterSpeech() }
                setOnErrorListener { _, _, _ -> afterSpeech(); true }
                prepare()
                if (Build.VERSION.SDK_INT >= 23 && Bus.speakRate != 1f) {
                    try { playbackParams = playbackParams.setSpeed(Bus.speakRate) } catch (_: Exception) {}
                }
                start()
            }
        } catch (e: Exception) {
            speakDevice(text)
        }
    }

    // ---- call-control pill buttons (status bar + call-controls UI) ke liye ----

    /** Replay: Hinata ne jo aakhri baar bola tha, wahi dobara bolo. */
    fun replayLast() {
        val text = Bus.lastReply
        if (text.isBlank()) { Bus.line("(Abhi tak koi jawab nahi bola)"); return }
        handler.post {
            try { recognizer?.cancel() } catch (_: Exception) {}
            try { player?.release() } catch (_: Exception) {}
            player = null
            exitAfterSpeech = false
            say(text)
        }
    }

    /** Speed: 1x -> 1.5x -> 2x -> wapas 1x. Naya multiplier wapas deta hai (button label ke liye). */
    fun cycleSpeed(): Float {
        Bus.speakRate = when (Bus.speakRate) {
            1f -> 1.5f
            1.5f -> 2f
            else -> 1f
        }
        return Bus.speakRate
    }

    /** End call: jaisa notification ka "Band" button karta hai, wahi service ko band karo. */
    fun stopNow() {
        handler.post { stopSelf() }
    }

    private fun listen() {
        if (!running || speaking) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Bus.line("(Is phone me speech recognition nahi mila)")
            return
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { it.setRecognitionListener(this) }
        }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
        }
        try {
            // Standby me ("Hey Hinata" ka intezaar) gaana/video ko haath mat lagao — sirf
            // asli command sunte waqt hi background music thoda dheema karo.
            if (awake) requestDuckFocus()
            recognizer?.startListening(i)
            if (awake) {
                Bus.state = "Sun rahi hoon…"
                Bus.line("(sun rahi hu...)")
            } else {
                Bus.state = "'Hey Hinata' ka intezaar…"
            }
        } catch (e: Exception) {
            releaseFocus()
            restartRecognizer()
        }
    }

    private fun restartRecognizer() {
        recognizer?.destroy()
        recognizer = null
        handler.postDelayed({ listen() }, 1000)
    }

    override fun onResults(results: Bundle?) {
        val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
        if (text.isEmpty()) {
            handler.postDelayed({ listen() }, 300)
            return
        }
        if (!awake) {
            // standby me hain — sirf "Hinata" wake-word ke liye sun rahe hain, baaki sab ignore
            val heard = Brain.normalize(text)
            val woke = Regex("(^|\\s)hinata(\\s|$)").containsMatchIn(heard)
            if (woke) {
                awake = true
                say("Haan boss, bataiye!")
            } else {
                handler.postDelayed({ listen() }, 200)
            }
            return
        }
        Bus.line("Aap: $text")
        Bus.state = "Soch rahi hoon…"
        Thread {
            val t = Brain.normalize(text)
            val exit = Regex("(^|\\s)(bye|exit|alvida|अलविदा|बाय)(\\s|$)").containsMatchIn(t)
            val reply = if (exit) {
                "Theek hai, phir milte hain!"
            } else {
                Brain.respond(this, text) { Bus.line("   ($it)") }
            }
            handler.post {
                exitAfterSpeech = exit
                say(reply)
            }
        }.start()
    }

    override fun onError(error: Int) {
        releaseFocus()
        if (!running || speaking) return
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                handler.postDelayed({ listen() }, 300)
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                Bus.line("(Mic ki ijaazat nahi hai)")
                stopSelf()
            }
            else -> restartRecognizer()
        }
    }

    override fun onReadyForSpeech(params: Bundle?) {}
    override fun onBeginningOfSpeech() {}
    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {
        // boss ne bolna band kar diya, ab music ko wapas poori aawaaz de do
        releaseFocus()
    }
    override fun onPartialResults(partialResults: Bundle?) {}
    override fun onEvent(eventType: Int, params: Bundle?) {}

    override fun onDestroy() {
        running = false
        Bus.running = false
        Bus.state = "Tayyar"
        try { unregisterReceiver(batteryLowReceiver) } catch (_: Exception) {}
        releaseFocus()
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        tts?.shutdown()
        player?.release()
        player = null
        removeBubble()
        stopGestureOverlay()
        instance = null
        Bus.line("(Hinata band)")
        super.onDestroy()
    }
}

/** Laptop/computer jaisa asli mouse-pointer (teer/arrow) — iski nok (sabse upar-bayan wala point)
 *  hi haath ki ungli ki asli jagah hai. Pinch (click) karne par rang hara ho jaata hai. */
private class CursorDotView(ctx: android.content.Context) : android.view.View(ctx) {
    @Volatile var pinching = false
    private val d = ctx.resources.displayMetrics.density
    private val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.FILL
        setShadowLayer(3f * d, 0f, 1f * d, 0x80000000.toInt())
    }
    private val outline = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = 1.1f * d
        color = 0xFF1A1208.toInt()
    }
    private val arrow = android.graphics.Path()
    private var built = false

    init {
        // shadowLayer ke liye software layer chahiye, warna hardware layer par shadow nahi dikhta
        setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
    }

    private fun buildArrow(w: Float, h: Float) {
        arrow.reset()
        // Thin classic laptop-mouse pointer, tip at (0,0) — top-left of the view
        arrow.moveTo(0f, 0f)
        arrow.lineTo(0f, h * 0.82f)
        arrow.lineTo(w * 0.28f, h * 0.60f)
        arrow.lineTo(w * 0.46f, h * 0.97f)
        arrow.lineTo(w * 0.60f, h * 0.90f)
        arrow.lineTo(w * 0.40f, h * 0.55f)
        arrow.lineTo(w * 0.74f, h * 0.52f)
        arrow.close()
        built = true
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        if (!built) buildArrow(width.toFloat(), height.toFloat())
        fill.color = if (pinching) 0xFF34D058.toInt() else 0xFFFFFFFF.toInt()
        canvas.drawPath(arrow, fill)
        canvas.drawPath(arrow, outline)
    }
}
