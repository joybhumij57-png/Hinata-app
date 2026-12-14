package com.hinata.app

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Hinata ka dimaag: seedhe commands pehle, baaki baat-cheet Gemini se. */
object Brain {

    private const val MODEL = "gemini-flash-lite-latest"
    private const val NEED_ACC = "पहले एक्सेसिबिलिटी चालू कीजिए।"

    private val DEV = mapOf(
        "खोलो" to "kholo", "खोल" to "khol", "रील्स" to "reels", "रील" to "reels",
        "इंस्टाग्राम" to "instagram", "इंस्टा" to "insta", "यूट्यूब" to "youtube",
        "व्हाट्सऐप" to "whatsapp", "व्हाट्सएप" to "whatsapp", "क्रोम" to "chrome",
        "शॉर्ट्स" to "shorts", "टॉर्च" to "torch", "बंद" to "band", "चालू" to "chalu",
        "होम" to "home", "वापस" to "back", "नीचे" to "neeche", "ऊपर" to "upar",
        "स्क्रॉल" to "scroll", "वॉल्यूम" to "volume", "टाइम" to "time", "बैटरी" to "battery",
        "अगली" to "agli", "चलाओ" to "chalao", "चला" to "chala", "दो" to "do", "करो" to "karo",
        "ओपन" to "open", "बैक" to "back", "स्क्रीनशॉट" to "screenshot", "नोटिफिकेशन" to "notification",
        "रियल" to "reels", "रियल्स" to "reels", "रेल" to "reels", "रेल्स" to "reels", "रील्स" to "reels",
        "रीलस" to "reels", "रिल" to "reels", "रिल्स" to "reels", "रीलें" to "reels", "रील" to "reels",
        "ऐप" to "app", "एप" to "app", "ऐप्प" to "app", "एप्प" to "app", "ऑन" to "on", "ऑफ" to "off", "कर" to "kar",
        "अच्छा" to "accha", "अब" to "ab", "पर" to "par", "को" to "ko", "का" to "ka", "की" to "ki", "के" to "ke",
        "में" to "mein", "मेरा" to "mera", "मेरे" to "mere", "मेरी" to "meri", "तुम" to "tum", "आप" to "aap",
        "प्लीज" to "please", "प्लीज़" to "please", "ज़रा" to "zara", "जरा" to "zara", "ना" to "na", "भी" to "bhi",
        "हिनाता" to "hinata", "हिनता" to "hinata", "हिनाटा" to "hinata", "हीनाता" to "hinata", "हिना" to "hinata",
        "यार" to "yaar", "भाई" to "bhai", "जल्दी" to "jaldi", "फिर" to "phir", "और" to "aur", "तो" to "to",
        "फेसबुक" to "facebook", "टेलीग्राम" to "telegram", "गूगल" to "google", "मैप्स" to "maps", "जीमेल" to "gmail",
        "कैमरा" to "camera", "सेटिंग" to "settings", "सेटिंग्स" to "settings", "कैलकुलेटर" to "calculator",
        "गैलरी" to "gallery", "फोटो" to "photos", "स्पॉटिफाई" to "spotify", "नेटफ्लिक्स" to "netflix",
        "व्हाट्स" to "whats", "वॉट्सएप" to "whatsapp", "वाट्सएप" to "whatsapp", "चालू" to "chalu", "स्टार्ट" to "start",
        "चलाओ" to "chalao", "चला" to "chala", "चलाना" to "chala", "खोलना" to "khol", "खोलिए" to "kholo"
    )

    private val ALIAS = mapOf(
        "insta" to "instagram", "yt" to "youtube", "you tube" to "youtube", "whats app" to "whatsapp",
        "google chrome" to "chrome", "browser" to "chrome", "mail" to "gmail", "email" to "gmail",
        "playstore" to "play store", "google maps" to "maps", "map" to "maps", "gallery" to "photos",
        "fb" to "facebook", "msg" to "messages", "message" to "messages", "sms" to "messages",
        "gpay" to "google pay"
    )

    private val OPEN_FILLER = setOf(
        "open", "kholo", "khol", "launch", "karo", "kar", "do", "mera", "mere", "meri", "tum", "aap",
        "app", "ko", "ka", "ki", "ke", "please", "jao", "ja", "mein", "me", "par", "pe", "ek", "chalu",
        "hinata", "zara", "na", "hai", "to", "toh", "aur", "phir", "accha", "acha", "ab", "on", "start",
        "chalao", "chala", "bhi", "yaar", "bhai", "jaldi", "mujhe", "mere", "liye", "wala", "wali", "karna", "kardo"
    )

    fun normalize(raw: String): String {
        val toks = raw.lowercase(Locale.ROOT).replace(Regex("[,.!?।]"), " ").trim().split(Regex("\\s+"))
        return toks.joinToString(" ") { DEV[it] ?: it }
    }

    private fun has(t: String, vararg words: String): Boolean =
        words.any { w -> Regex("(^|\\s)" + Regex.escape(w) + "(\\s|$)").containsMatchIn(t) }

    // ------------------------------------------------------------------ seedhe kaam
    fun local(ctx: Context, raw: String): String? {
        var t = normalize(raw)
        val acc = HinataAccessibility.instance

        // Reels / Shorts: seedha wahi page
        if (has(t, "insta", "instagram") && has(t, "real", "reals", "ril", "rils", "reil")) t += " reels"
        val scrollWord = has(t, "agli", "agla", "next", "pichli", "pichla", "previous", "scroll", "neeche", "upar", "skip")
        if (has(t, "reel", "reels", "shorts", "short") && !scrollWord) {
            val shorts = has(t, "shorts", "short", "youtube") && !has(t, "insta", "instagram")
            val ok = openUri(ctx, if (shorts) "https://www.youtube.com/shorts" else "https://www.instagram.com/reels/")
            return when {
                !ok -> "ये खुल नहीं पाया।"
                shorts -> "यूट्यूब शॉर्ट्स खोल रही हूँ।"
                else -> "इंस्टाग्राम रील्स खोल रही हूँ।"
            }
        }

        if (has(t, "torch", "flashlight")) return setTorch(ctx, !has(t, "off", "band"))

        if (has(t, "screenshot")) return withAcc(acc) { if (it.screenshot()) "स्क्रीनशॉट ले लिया।" else "स्क्रीनशॉट नहीं ले पाई।" }
        if (has(t, "notification", "notifications")) return withAcc(acc) { it.notifications(); "नोटिफिकेशन खोल दिए।" }
        if (has(t, "recents", "recent")) return withAcc(acc) { it.recents(); "रीसेंट ऐप्स खोल दिए।" }
        if (has(t, "lock")) return withAcc(acc) { if (it.lockScreen()) "फ़ोन लॉक कर दिया।" else "लॉक नहीं कर पाई।" }
        if (has(t, "home") && !has(t, "open")) return withAcc(acc) { it.home(); "होम पर आ गई।" }
        if (has(t, "back", "wapas", "peeche")) return withAcc(acc) { it.back(); "पीछे आ गई।" }

        if (scrollWord) {
            val up = has(t, "upar", "up", "pichli", "pichla", "previous")
            return withAcc(acc) { it.scroll(!up); if (up) "ऊपर कर दिया।" else "नीचे कर दिया।" }
        }

        Regex("^\\s*(?:type|likho|likh)\\s+(.+)", RegexOption.IGNORE_CASE).find(raw)?.let { m ->
            val text = m.groupValues[1].trim()
            return withAcc(acc) {
                when {
                    it.inPaymentApp() -> "पेमेंट वाले ऐप में मैं टाइप नहीं करती।"
                    it.typeText(text) -> "लिख दिया।"
                    else -> "टाइप करने की जगह नहीं मिली। पहले लिखने वाले बॉक्स पर टैप कीजिए।"
                }
            }
        }
        Regex("^\\s*(?:click|tap|dabao|press)\\s+(.+)", RegexOption.IGNORE_CASE).find(raw)?.let { m ->
            val label = m.groupValues[1].trim()
            return withAcc(acc) { if (it.tapText(label)) "दबा दिया।" else "स्क्रीन पर '$label' नहीं दिखा।" }
        }

        if (has(t, "volume")) {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val level = when {
                has(t, "full", "max", "zyada", "badha") -> max
                has(t, "mute", "band") -> 0
                has(t, "kam", "low") -> max / 4
                else -> return "वॉल्यूम फुल, कम या म्यूट बोलिए।"
            }
            am.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)
            return "वॉल्यूम बदल दिया।"
        }

        if (has(t, "time", "samay") && !has(t, "alarm")) {
            return "अभी " + SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date()) + " हुए हैं।"
        }
        if (has(t, "battery")) {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            return "बैटरी ${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)} प्रतिशत है।"
        }

        // App kholna: 'khol/open' pakka, 'on/chalu/chalao' halka (app mile tabhi)
        val strong = has(t, "open", "kholo", "khol", "launch")
        val weak = has(t, "on", "chalu", "chalao", "chala", "start")
        if (strong || weak) {
            val words = t.split(" ").filter { it.isNotBlank() && it !in OPEN_FILLER }
            if (words.isNotEmpty()) {
                val hit = resolveApp(ctx, words)
                if (hit != null) return launch(ctx, hit)
                if (strong) return words.joinToString(" ") + " मुझे फ़ोन में नहीं मिला।"
            }
        }
        return null
    }

    private fun withAcc(acc: HinataAccessibility?, f: (HinataAccessibility) -> String): String =
        if (acc == null) NEED_ACC else f(acc)

    private fun launcher(ctx: Context): Context = HinataAccessibility.instance ?: ctx

    fun openUri(ctx: Context, uri: String): Boolean = try {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        launcher(ctx).startActivity(i)
        true
    } catch (e: Exception) {
        false
    }

    private fun resolveApp(ctx: Context, words: List<String>): Pair<String, String>? {
        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(main, 0)
            .map { it.loadLabel(pm).toString().lowercase(Locale.ROOT) to it.activityInfo.packageName }
        val cands = mutableListOf(words.joinToString(" "))
        for (i in words.indices) {
            if (i + 1 < words.size) cands.add(words[i] + " " + words[i + 1])
            cands.add(words[i])
        }
        for (c in cands) {
            val name = ALIAS[c] ?: c
            apps.firstOrNull { it.first == name }?.let { return it }
            if (name.length >= 3) {
                apps.firstOrNull { it.first.startsWith(name) }?.let { return it }
                apps.firstOrNull { it.first.contains(name) }?.let { return it }
            }
        }
        return null
    }

    private fun launch(ctx: Context, app: Pair<String, String>): String {
        val li = ctx.packageManager.getLaunchIntentForPackage(app.second) ?: return "${app.first} नहीं खुल पाया।"
        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            launcher(ctx).startActivity(li)
            "${app.first} खोल रही हूँ।"
        } catch (e: Exception) {
            "${app.first} नहीं खुल पाया। 'Display over other apps' की इजाज़त दीजिए।"
        }
    }

    private fun setTorch(ctx: Context, on: Boolean): String = try {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.first {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        cm.setTorchMode(id, on)
        if (on) "टॉर्च चालू कर दी।" else "टॉर्च बंद कर दी।"
    } catch (e: Exception) {
        "टॉर्च नहीं चल पाई।"
    }

    // ------------------------------------------------------------------ baat-cheet (Gemini)
    private fun msg(role: String, text: String): JSONObject =
        JSONObject().put("role", role).put("parts", JSONArray().put(JSONObject().put("text", text)))

    fun chat(ctx: Context, user: String): String {
        val sp = ctx.getSharedPreferences("hinata", Context.MODE_PRIVATE)
        val key = sp.getString("key", "")?.trim().orEmpty()
        if (key.isEmpty()) return "पहले ऐप में जेमिनी की डालिए।"
        return try {
            val persona = ctx.resources.openRawResource(R.raw.persona).bufferedReader().use { it.readText() }
            val hist = JSONArray(sp.getString("hist", "[]"))
            val contents = JSONArray()
            var start = maxOf(0, hist.length() - 10)
            if (start % 2 == 1) start++                     // history hamesha user se shuru ho
            for (i in start until hist.length()) contents.put(hist.getJSONObject(i))
            contents.put(msg("user", user))

            val body = JSONObject()
                .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", persona))))
                .put("contents", contents)
                .put("generationConfig", JSONObject().put("temperature", 0.7))

            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent?key=$key")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val resp = (if (code in 200..299) conn.inputStream else conn.errorStream).bufferedReader().use { it.readText() }
            if (code !in 200..299) return "माफ़ कीजिए, AI से जुड़ नहीं पाई। (कोड $code)"

            val text = JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                .replace(Regex("[*#`_]"), "").trim()

            hist.put(msg("user", user)); hist.put(msg("model", text))
            val keep = JSONArray()
            for (i in maxOf(0, hist.length() - 20) until hist.length()) keep.put(hist.getJSONObject(i))
            sp.edit().putString("hist", keep.toString()).apply()
            text
        } catch (e: Exception) {
            "माफ़ कीजिए, AI से जुड़ नहीं पाई।"
        }
    }

    /** Chhote jawab ke aakhir me 'बॉस' jodta hai. */
    fun boss(reply: String): String =
        if (reply.length < 45 && reply.endsWith("।") && !reply.contains("बॉस")) reply.dropLast(1) + " बॉस।" else reply
}
