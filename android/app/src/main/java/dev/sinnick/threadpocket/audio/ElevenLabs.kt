package dev.sinnick.threadpocket.audio

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class ElevenLabsException(message: String, val retryable: Boolean = false) : IOException(message)

class ElevenLabs(http: OkHttpClient) {
    private val http = http.newBuilder().readTimeout(180, TimeUnit.SECONDS).build()
    private val json = Json { ignoreUnknownKeys = true }

    data class Subscription(val used: Int, val limit: Int, val resetUnix: Long) {
        val remaining get() = (limit - used).coerceAtLeast(0)
    }

    data class Voice(val id: String, val name: String, val description: String)

    suspend fun subscription(key: String): Subscription = withContext(Dispatchers.IO) {
        val o = getJson(key, "/v1/user/subscription").jsonObject
        Subscription(
            used = o["character_count"]!!.jsonPrimitive.int,
            limit = o["character_limit"]!!.jsonPrimitive.int,
            resetUnix = o["next_character_count_reset_unix"]?.jsonPrimitive?.long ?: 0L,
        )
    }

    suspend fun voices(key: String): List<Voice> = withContext(Dispatchers.IO) {
        getJson(key, "/v2/voices?page_size=100").jsonObject["voices"]!!.jsonArray.map {
            val v = it.jsonObject
            val labels = v["labels"]?.jsonObject
            val desc = listOfNotNull(
                labels?.get("accent")?.jsonPrimitive?.content,
                labels?.get("use_case")?.jsonPrimitive?.content?.replace('_', ' '),
            ).joinToString(" · ")
            Voice(v["voice_id"]!!.jsonPrimitive.content, v["name"]!!.jsonPrimitive.content, desc)
        }
    }

    /**
     * Synthesizes one chunk to [out] as MP3. previous/next text keep prosody continuous across chunks.
     * Returns the credits charged (character-cost header).
     */
    suspend fun synthesize(
        key: String, voiceId: String, model: String, text: String,
        previous: String?, next: String?, out: File,
    ): Int = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("text", text)
            put("model_id", model)
            previous?.let { put("previous_text", it) }
            next?.let { put("next_text", it) }
        }.toString()
        var attempt = 0
        while (true) {
            try {
                return@withContext once(key, voiceId, body, out, text.length)
            } catch (e: IOException) {
                val retryable = (e as? ElevenLabsException)?.retryable ?: true
                if (!retryable || attempt >= 3) throw e
            }
            attempt++
            delay(2_000L shl attempt)
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    private fun once(key: String, voiceId: String, body: String, out: File, fallbackCost: Int): Int {
        val req = Request.Builder()
            .url("$BASE/v1/text-to-speech/$voiceId?output_format=mp3_44100_128")
            .header("xi-api-key", key)
            .header("Accept", "audio/mpeg")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw error(r.code, r.body?.string().orEmpty())
            val tmp = File(out.path + ".tmp")
            r.body!!.byteStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
            if (!tmp.renameTo(out)) throw IOException("No pude guardar el audio")
            return r.header("character-cost")?.toIntOrNull() ?: fallbackCost
        }
    }

    private fun getJson(key: String, path: String) =
        http.newCall(Request.Builder().url(BASE + path).header("xi-api-key", key).build()).execute().use { r ->
            val b = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw error(r.code, b)
            json.parseToJsonElement(b)
        }

    private fun error(code: Int, body: String): ElevenLabsException {
        val detail = runCatching {
            val d = json.parseToJsonElement(body).jsonObject["detail"]
            d?.jsonObject?.get("message")?.jsonPrimitive?.content ?: d?.jsonPrimitive?.content
        }.getOrNull()
        val msg = when {
            code == 401 -> "La API key de ElevenLabs no es válida"
            body.contains("quota_exceeded") -> "No te quedan créditos de ElevenLabs este mes"
            detail != null -> "ElevenLabs: $detail"
            else -> "ElevenLabs respondió $code"
        }
        return ElevenLabsException(msg, retryable = code == 429 || code >= 500)
    }

    companion object {
        private const val BASE = "https://api.elevenlabs.io"
    }
}
