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
    private const val NEED_ACC = "Pehle Accessibility chalu kijiye."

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
        "चलाओ" to "chalao", "चला" to "chala", "चलाना" to "chala", "खोलना" to "khol", "खोलिए" to "kholo",
        "माउस" to "mouse", "क्लिक" to "click", "टैप" to "tap", "स्वाइप" to "swipe", "इशारा" to "ishaara",
        "हाथ" to "hath", "कर्सर" to "cursor",
        "वाइफाइ" to "wifi", "वाई-फाई" to "wifi", "वाईफाई" to "wifi", "ब्लूटूथ" to "bluetooth",
        "डिस्टर्ब" to "disturb", "नॉट" to "not"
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
        // Lambe ya kai-kaam wale vaakya agent ko do (screen dekhkar ek-ek karke karega)
        if (acc != null && isComplex(t)) return null

        // Reels / Shorts: seedha wahi page
        if (has(t, "insta", "instagram") && has(t, "real", "reals", "ril", "rils", "reil")) t += " reels"
        val scrollWord = has(t, "agli", "agla", "next", "pichli", "pichla", "previous", "scroll", "neeche", "upar", "skip")
        if (has(t, "reel", "reels", "shorts", "short") && !scrollWord) {
            val shorts = has(t, "shorts", "short", "youtube") && !has(t, "insta", "instagram")
            val ok = openUri(ctx, if (shorts) "https://www.youtube.com/shorts" else "https://www.instagram.com/reels/")
            return when {
                !ok -> "Ye khul nahi paya."
                shorts -> "YouTube Shorts khol rahi hoon."
                else -> "Instagram Reels khol rahi hoon."
            }
        }

        if (has(t, "mouse")) {
            val on = !has(t, "band", "off", "bandh")
            val svc = VoiceService.instance ?: return "Pehle Hinata ko on karo (neeche wala mic button)."
            return if (on) {
                val ok = svc.setMouseMode(true)
                if (ok) "Mouse mode chalu — ab apni ungli hawa mein ghumao, screen par cursor chalega. Anguthe-ungli ko milao (pinch) to tap ho jaayega."
                else "Mouse mode chalu nahi ho paaya — pehle haath-ishaara 🖐 mode chalu karo."
            } else {
                svc.setMouseMode(false)
                "Mouse mode band kar diya."
            }
        }

        if (has(t, "torch", "flashlight")) return setTorch(ctx, !has(t, "off", "band"))

        if (has(t, "wifi", "वाइफाइ")) return try {
            val i = Intent(android.provider.Settings.Panel.ACTION_INTERNET_CONNECTIVITY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            launcher(ctx).startActivity(i)
            "WiFi settings khol diye, boss — wahan se on/off kar lo."
        } catch (e: Exception) {
            "WiFi settings nahi khul paayi."
        }

        if (has(t, "bluetooth")) return try {
            val i = Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            launcher(ctx).startActivity(i)
            "Bluetooth settings khol diye, boss."
        } catch (e: Exception) {
            "Bluetooth settings nahi khul paayi."
        }

        if (has(t, "dnd") || (has(t, "disturb") && has(t, "not"))) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            if (!nm.isNotificationPolicyAccessGranted) return "Pehle Setup screen me 'Do Not Disturb' ki ijaazat dijiye, boss."
            val turnOn = !has(t, "band", "off", "hatao", "khatam")
            nm.setInterruptionFilter(
                if (turnOn) android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
                else android.app.NotificationManager.INTERRUPTION_FILTER_ALL
            )
            return if (turnOn) "Do Not Disturb on kar diya, boss — ab sirf zaroori notification aayenge." else "Do Not Disturb off kar diya, boss."
        }

        if (has(t, "screenshot")) return withAcc(acc) { if (it.screenshot()) "Screenshot le liya." else "Screenshot nahi le paayi." }
        if (has(t, "notification", "notifications")) return withAcc(acc) { it.notifications(); "Notifications khol diye." }
        if (has(t, "recents", "recent")) return withAcc(acc) { it.recents(); "Recent apps khol diye." }
        if (has(t, "lock")) return withAcc(acc) { if (it.lockScreen()) "Phone lock kar diya." else "Lock nahi kar paayi." }
        if (has(t, "home") && !has(t, "open")) return withAcc(acc) { it.home(); "Home par aa gayi." }
        if (has(t, "back", "wapas", "peeche")) return withAcc(acc) { it.back(); "Peeche aa gayi." }

        if (scrollWord) {
            val up = has(t, "upar", "up", "pichli", "pichla", "previous")
            return withAcc(acc) { it.scroll(!up); if (up) "Upar kar diya." else "Neeche kar diya." }
        }

        Regex("^\\s*(?:type|likho|likh)\\s+(.+)", RegexOption.IGNORE_CASE).find(raw)?.let { m ->
            val text = m.groupValues[1].trim()
            return withAcc(acc) {
                when {
                    it.inPaymentApp() -> "Payment wale app mein main type nahi karti."
                    it.typeText(text) -> "Likh diya."
                    else -> "Type karne ki jagah nahi mili. Pehle likhne wale box par tap kijiye."
                }
            }
        }
        Regex("^\\s*(?:click|tap|dabao|press)\\s+(.+)", RegexOption.IGNORE_CASE).find(raw)?.let { m ->
            val label = m.groupValues[1].trim()
            return withAcc(acc) { if (it.tapText(label)) "Daba diya." else "Screen par '$label' nahi dikha." }
        }

        if (has(t, "volume")) {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val level = when {
                has(t, "full", "max", "zyada", "badha") -> max
                has(t, "mute", "band") -> 0
                has(t, "kam", "low") -> max / 4
                else -> return "Volume full, kam ya mute boliye."
            }
            am.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)
            return "Volume badal diya."
        }

        if (has(t, "time", "samay") && !has(t, "alarm")) {
            return "Abhi " + SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date()) + " hue hain."
        }
        if (has(t, "battery")) {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            return "Battery ${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)} percent hai."
        }

        // App kholna: 'khol/open' pakka, 'on/chalu/chalao' halka (app mile tabhi)
        val strong = has(t, "open", "kholo", "khol", "launch")
        val weak = has(t, "on", "chalu", "chalao", "chala", "start")
        if (strong || weak) {
            val words = t.split(" ").filter { it.isNotBlank() && it !in OPEN_FILLER }
            if (words.isNotEmpty()) {
                val hit = resolveApp(ctx, words)
                if (hit != null) return launch(ctx, hit)
                if (strong) return words.joinToString(" ") + " mujhe phone mein nahi mila."
            }
        }
        return null
    }

    private val CONNECTORS = listOf("aur", "phir", "fir", "uske", "baad", "then", "and", "karke", "jakar", "jaakar", "dekho", "dekh", "bhejo", "bhej")

    private fun isComplex(t: String): Boolean =
        t.split(" ").size > 5 || has(t, *CONNECTORS.toTypedArray())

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
        val li = ctx.packageManager.getLaunchIntentForPackage(app.second) ?: return "${app.first} nahi khul paya."
        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            launcher(ctx).startActivity(li)
            "${app.first} khol rahi hoon."
        } catch (e: Exception) {
            "${app.first} nahi khul paya. 'Display over other apps' ki ijaazat dijiye."
        }
    }

    private fun setTorch(ctx: Context, on: Boolean): String = try {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.first {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        cm.setTorchMode(id, on)
        if (on) "Torch on kar di." else "Torch off kar di."
    } catch (e: Exception) {
        "Torch nahi chal paayi."
    }

    // ------------------------------------------------------------------ agent: screen dekhkar kaam
    private const val AGENT_PROMPT = """Tum Hinata ho, boss ke Android phone ko chalane wali assistant. Boss ne jo bola hai, use screen dekhkar poora karo.
Har baar sirf EK action JSON me do, is format me: {"action":"...", ...}
Allowed actions:
{"action":"open_app","name":"whatsapp"}
{"action":"open_url","url":"https://..."}   (jaise instagram reels = https://www.instagram.com/reels/)
{"action":"tap","index":N}   (N = screen list ka number)
{"action":"type","text":"..."}   (cursor wale ya pehle EDIT box me likhta hai)
{"action":"scroll","dir":"down"}  ya  "up"
{"action":"back"}  {"action":"home"}  {"action":"wait"}
{"action":"done","say":"..."}   (kaam poora hua, ya sirf baat-cheet; say = Hinglish (Roman letters) me chhota jawab)
{"action":"ask","say":"..."}   (agar zaroori baat pata nahi, boss se poochho)
Niyam:
1. Sirf wahi karo jo boss ne bola, usse zyada kuch nahi.
2. Agar boss sirf baat kar raha ya sawal pooch raha hai, turant done do aur say me jawab do.
3. Agar screen par 'APP: com.hinata.app' dikhe, to ye Hinata ka apna screen hai, pehle zaroorat ka app kholo.
4. Message tabhi bhejo jab boss ne bhejne ko kaha ho. Bhejne se pehle text sahi likha ho, phir Send dabao.
5. Paise bhejna, payment, UPI, password ya OTP likhna, account delete karna kabhi mat karo; done do aur say me mana karo.
6. Ek hi cheez baar-baar mat dabao. Agar 3-4 koshish ke baad bhi na ho, done do aur sach batao ki kya nahi hua.
7. Kaam ho jaye to turant done do. say me chhota, narm jawab, 'boss' ke saath."""

    private val FALLBACK_JSON = Regex("\\{.*\\}", RegexOption.DOT_MATCHES_ALL)

    private fun parseAction(raw: String): JSONObject? = try {
        JSONObject(raw)
    } catch (e: Exception) {
        FALLBACK_JSON.find(raw)?.let { try { JSONObject(it.value) } catch (e2: Exception) { null } }
    }

    private fun gemini(key: String, system: String, user: String): String {
        val body = JSONObject()
            .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", JSONArray().put(msg("user", user)))
            .put("generationConfig", JSONObject().put("temperature", 0.2).put("responseMimeType", "application/json"))
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent?key=$key")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 15000
        conn.readTimeout = 40000
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json")
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        val code = conn.responseCode
        val resp = (if (code in 200..299) conn.inputStream else conn.errorStream).bufferedReader().use { it.readText() }
        if (code !in 200..299) throw RuntimeException("code $code")
        return JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
    }

    private fun remember(ctx: Context, user: String, model: String) {
        val sp = ctx.getSharedPreferences("hinata", Context.MODE_PRIVATE)
        val hist = try { JSONArray(sp.getString("hist", "[]")) } catch (e: Exception) { JSONArray() }
        hist.put(msg("user", user)); hist.put(msg("model", model))
        val keep = JSONArray()
        for (i in maxOf(0, hist.length() - 20) until hist.length()) keep.put(hist.getJSONObject(i))
        sp.edit().putString("hist", keep.toString()).apply()
    }

    /** Boss ka kaam screen dekh-dekhkar ek-ek step me poora karti hai. */
    fun agent(ctx: Context, goal: String, progress: (String) -> Unit): String {
        val acc = HinataAccessibility.instance ?: return NEED_ACC
        val key = ctx.getSharedPreferences("hinata", Context.MODE_PRIVATE).getString("key", "")?.trim().orEmpty()
        if (key.isEmpty()) return "Pehle app mein Gemini key daliye."
        val persona = ctx.resources.openRawResource(R.raw.persona).bufferedReader().use { it.readText() }
        val system = AGENT_PROMPT + "\n\n" + persona
        val done = StringBuilder()
        var lastKey = ""
        var repeat = 0
        for (step in 1..14) {
            val snap = acc.snapshot()
            if (acc.inPaymentApp()) return "Payment wale app mein main kaam nahi karti, boss."
            val screen = snap.first.take(3500)
            val prompt = "Boss ne kaha: $goal\n\nAb tak kiya:\n${done.toString().ifEmpty { "(kuch nahi)" }}\n\nAbhi ki screen:\n${screen.ifEmpty { "(screen khaali ya padh nahi paayi)" }}"
            val rawOut: String = try {
                gemini(key, system, prompt)
            } catch (e: Exception) {
                return "Maaf kijiye boss, AI se jud nahi paayi."
            }
            val out: JSONObject = parseAction(rawOut) ?: return "Maaf kijiye boss, samajh nahi paayi."

            val action = out.optString("action").lowercase(Locale.ROOT)
            val say = out.optString("say").replace(Regex("[*#`_]"), "").trim()
            progress("$step. $action ${out.optString("name")}${out.optString("index")}${out.optString("text")}${out.optString("url")}")

            val sig = action + out.optString("name") + out.optString("index") + out.optString("text") + out.optString("url") + screen.hashCode()
            repeat = if (sig == lastKey) repeat + 1 else 0
            lastKey = sig
            if (repeat >= 2) return "Boss, main isme atak gayi, aage nahi badh paayi."

            var result = "ho gaya"
            var wait = 1100L
            when (action) {
                "done" -> {
                    val reply = if (say.isNotEmpty()) say else "Ho gaya boss."
                    remember(ctx, goal, reply)
                    return reply
                }
                "ask" -> return if (say.isNotEmpty()) say else "Boss, thoda aur bataiye."
                "open_app" -> {
                    val name = normalize(out.optString("name"))
                    val words = name.split(" ").filter { it.isNotBlank() }
                    val hit = if (words.isEmpty()) null else resolveApp(ctx, words)
                    if (hit == null) { result = "app nahi mila" } else { launch(ctx, hit); wait = 2200L }
                }
                "open_url" -> {
                    val u = out.optString("url")
                    if (!u.startsWith("https://")) result = "link galat" else { result = if (openUri(ctx, u)) "khul gaya" else "nahi khula"; wait = 2200L }
                }
                "tap" -> {
                    val n = snap.second.getOrNull(out.optInt("index", -1))
                    result = if (n != null && acc.clickNode(n)) "dab gaya" else "nahi dab paya"
                }
                "type" -> result = if (acc.typeSmart(out.optString("text"), snap.second)) "likh diya" else "likhne ki jagah nahi mili"
                "scroll" -> { acc.scroll(out.optString("dir") != "up"); result = "scroll kiya" }
                "back" -> acc.back()
                "home" -> acc.home()
                "wait" -> wait = 1800L
                else -> result = "ye action maujood nahi"
            }
            done.append(step).append(". ").append(action).append(" ")
                .append(out.optString("name")).append(out.optString("index")).append(out.optString("text")).append(out.optString("url"))
                .append(" -> ").append(result).append("\n")
            Thread.sleep(wait)
        }
        return "Boss, kaafi koshish ki par poora nahi ho paaya."
    }

    // ------------------------------------------------------------------ baat-cheet (Gemini)
    private fun msg(role: String, text: String): JSONObject =
        JSONObject().put("role", role).put("parts", JSONArray().put(JSONObject().put("text", text)))

    fun chat(ctx: Context, user: String): String {
        val sp = ctx.getSharedPreferences("hinata", Context.MODE_PRIVATE)
        val key = sp.getString("key", "")?.trim().orEmpty()
        if (key.isEmpty()) return "Pehle app mein Gemini key daliye."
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
            if (code !in 200..299) return "Maaf kijiye, AI se jud nahi paayi. (code $code)"

            val text = JSONObject(resp).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                .replace(Regex("[*#`_]"), "").trim()

            hist.put(msg("user", user)); hist.put(msg("model", text))
            val keep = JSONArray()
            for (i in maxOf(0, hist.length() - 20) until hist.length()) keep.put(hist.getJSONObject(i))
            sp.edit().putString("hist", keep.toString()).apply()
            text
        } catch (e: Exception) {
            "Maaf kijiye, AI se jud nahi paayi."
        }
    }

    /** Bola ho ya likha ho, jawab ka ek hi raasta: seedha kaam, warna agent, warna baat-cheet. */
    fun respond(ctx: Context, text: String, progress: (String) -> Unit): String {
        val simple = local(ctx, text)
        val reply = when {
            simple != null -> simple
            HinataAccessibility.instance != null -> {
                Bus.state = "Kaam kar rahi hoon…"
                agent(ctx, text, progress)
            }
            else -> chat(ctx, text)
        }
        return boss(reply)
    }


    /** Chhote jawab ke aakhir me ', boss' jodta hai. */
    fun boss(reply: String): String =
        if (reply.length < 45 && !reply.lowercase().contains("boss") && !reply.contains("बॉस"))
            reply.trimEnd('.', '!', '।', ' ') + ", boss."
        else reply
}
