package com.hinata.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.util.Locale

/** Hinata ki sunne-bolne wali service: bolti hai, phir sunti hai (apni awaaz nahi sunti). */
class VoiceService : Service(), RecognitionListener, TextToSpeech.OnInitListener {

    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var running = false
    private var speaking = false
    private var exitAfterSpeech = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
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
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") {
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        Bus.running = true
        Bus.state = "चालू हो रही हूँ…"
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
        say("नमस्ते बॉस! मैं हिनाता हूँ। बताइए, क्या करूँ?")
    }

    private fun afterSpeech() {
        handler.post {
            speaking = false
            if (exitAfterSpeech) {
                stopSelf()
            } else if (running) {
                handler.postDelayed({ listen() }, 500)     // bolna khatam, thoda ruk ke mic kholo
            }
        }
    }

    private fun say(text: String) {
        Bus.line("Hinata: $text")
        Bus.state = "बोल रही हूँ…"
        speaking = true
        recognizer?.cancel()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "u" + System.currentTimeMillis())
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
            recognizer?.startListening(i)
            Bus.state = "सुन रही हूँ…"
            Bus.line("(sun rahi hu...)")
        } catch (e: Exception) {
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
        Bus.line("Aap: $text")
        Bus.state = "सोच रही हूँ…"
        Thread {
            val t = Brain.normalize(text)
            val exit = Regex("(^|\\s)(bye|exit|alvida|अलविदा|बाय)(\\s|$)").containsMatchIn(t)
            val reply = if (exit) {
                "ठीक है, फिर मिलते हैं!"
            } else {
                val simple = Brain.local(this, text)
                if (simple != null) {
                    Brain.boss(simple)
                } else if (HinataAccessibility.instance != null) {
                    Bus.state = "काम कर रही हूँ…"
                    Brain.boss(Brain.agent(this, text) { Bus.line("   ($it)") })
                } else {
                    Brain.boss(Brain.chat(this, text))
                }
            }
            handler.post {
                exitAfterSpeech = exit
                say(reply)
            }
        }.start()
    }

    override fun onError(error: Int) {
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
    override fun onEndOfSpeech() {}
    override fun onPartialResults(partialResults: Bundle?) {}
    override fun onEvent(eventType: Int, params: Bundle?) {}

    override fun onDestroy() {
        running = false
        Bus.running = false
        Bus.state = "तैयार"
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        tts?.shutdown()
        Bus.line("(Hinata band)")
        super.onDestroy()
    }
}
