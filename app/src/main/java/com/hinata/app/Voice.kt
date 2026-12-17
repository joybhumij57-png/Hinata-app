package com.hinata.app

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Hinata ki awaaz: pehle ElevenLabs try karti hai, na chale (credits khatam, galat key)
 * to Fish Audio, wo bhi na chale to phone ki apni (device) awaaz. Sab khud-ba-khud.
 */
object Voice {

    private const val ELEVEN_VOICE_ID = "EXAVITQu4vr4xnSDxMaL"

    private fun sp(ctx: Context) = ctx.getSharedPreferences("hinata", Context.MODE_PRIVATE)

    fun elevenKey(ctx: Context) = sp(ctx).getString("elevenKey", "")?.trim().orEmpty()
    fun fishKey(ctx: Context) = sp(ctx).getString("fishKey", "")?.trim().orEmpty()

    /** text ke liye mp3 audio, fallback ke saath. Kaun si service kaam aayi, wo batata hai (log ke liye). */
    fun synthesize(ctx: Context, text: String): Pair<ByteArray, String>? {
        val eleven = elevenKey(ctx)
        if (eleven.isNotEmpty()) {
            tryEleven(eleven, text)?.let { return it to "ElevenLabs" }
        }
        val fish = fishKey(ctx)
        if (fish.isNotEmpty()) {
            tryFish(fish, text)?.let { return it to "Fish Audio" }
        }
        return null
    }

    private fun tryEleven(key: String, text: String): ByteArray? = try {
        val url = URL("https://api.elevenlabs.io/v1/text-to-speech/$ELEVEN_VOICE_ID?output_format=mp3_44100_128")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 10000
        conn.readTimeout = 20000
        conn.doOutput = true
        conn.setRequestProperty("xi-api-key", key)
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("Accept", "audio/mpeg")
        val body = JSONObject()
            .put("text", text)
            .put("model_id", "eleven_flash_v2_5")
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        if (conn.responseCode in 200..299) conn.inputStream.use { it.readBytes() } else null
    } catch (e: Exception) {
        null
    }

    private fun tryFish(key: String, text: String): ByteArray? = try {
        val url = URL("https://api.fish.audio/v1/tts")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.connectTimeout = 10000
        conn.readTimeout = 20000
        conn.doOutput = true
        conn.setRequestProperty("Authorization", "Bearer $key")
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("model", "s3-pro-free")
        val body = JSONObject().put("text", text).put("format", "mp3")
        conn.outputStream.use { it.write(body.toString().toByteArray()) }
        if (conn.responseCode in 200..299) conn.inputStream.use { it.readBytes() } else null
    } catch (e: Exception) {
        null
    }

    fun saveToTemp(ctx: Context, bytes: ByteArray): File {
        val f = File(ctx.cacheDir, "hinata_say.mp3")
        FileOutputStream(f).use { it.write(bytes) }
        return f
    }
}
