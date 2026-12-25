package com.hinata.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

/** Phone (re)start hote hi Hinata ko chup-chaap "Hey Hinata" sunne ke liye chalu kar deta hai —
 *  taaki app khole bina bhi sirf bolkar jagaya ja sake, "Hey Google" jaisa. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action != Intent.ACTION_BOOT_COMPLETED && action != "android.intent.action.QUICKBOOT_POWERON") return

        val sp = context.getSharedPreferences("hinata", Context.MODE_PRIVATE)
        val wakeWordOn = sp.getBoolean("wakeWordOn", true)
        val micOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!wakeWordOn || !micOk) return

        try {
            val svc = Intent(context, VoiceService::class.java).setAction("WAKE_MODE")
            ContextCompat.startForegroundService(context, svc)
        } catch (_: Exception) {
            // boot ke turant baad kabhi-kabhi background-start restriction lag sakti hai — chup-chaap chhod do
        }
    }
}
