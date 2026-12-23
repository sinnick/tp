package dev.sinnick.threadpocket.data

import android.content.Context
import androidx.core.content.edit
import dev.sinnick.threadpocket.BuildConfig

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val pos = context.getSharedPreferences("positions", Context.MODE_PRIVATE)

    var baseUrl: String
        get() = prefs.getString("baseUrl", null)?.takeIf { it.isNotBlank() } ?: BuildConfig.BASE_URL
        set(v) = prefs.edit { putString("baseUrl", v.trim()) }

    /** Always ends with "/", e.g. https://sinnick.dev/tp/ */
    val apiBase: String get() = baseUrl.trimEnd('/') + "/api/"

    var elevenKey: String
        get() = prefs.getString("elevenKey", null)?.takeIf { it.isNotBlank() } ?: BuildConfig.ELEVENLABS_KEY
        set(v) = prefs.edit { putString("elevenKey", v.trim()) }

    var voiceId: String
        get() = prefs.getString("voiceId", null) ?: DEFAULT_VOICE_ID
        set(v) = prefs.edit { putString("voiceId", v) }

    var voiceName: String
        get() = prefs.getString("voiceName", null) ?: DEFAULT_VOICE_NAME
        set(v) = prefs.edit { putString("voiceName", v) }

    var model: String
        get() = prefs.getString("model", null) ?: MODEL_FLASH
        set(v) = prefs.edit { putString("model", v) }

    var speed: Float
        get() = prefs.getFloat("speed", 1f)
        set(v) = prefs.edit { putFloat("speed", v) }

    /** Last choice of the "Incluir respuestas" toggle when saving. */
    var withReplies: Boolean
        get() = prefs.getBoolean("withReplies", false)
        set(v) = prefs.edit { putBoolean("withReplies", v) }

    var lastSync: Long
        get() = prefs.getLong("lastSync", 0L)
        set(v) = prefs.edit { putLong("lastSync", v) }

    var lastPlayedId: String?
        get() = prefs.getString("lastPlayed", null)
        set(v) = prefs.edit { putString("lastPlayed", v) }

    /** Credits per spoken character, learned from the API's character-cost header. */
    fun costFactor(model: String): Float =
        prefs.getFloat("cost_$model", if (model == MODEL_FLASH) 0.5f else 1f)

    fun setCostFactor(model: String, f: Float) = prefs.edit { putFloat("cost_$model", f) }

    fun estimateCredits(chars: Int, model: String = this.model) = (chars * costFactor(model)).toInt()

    // Listening position per article
    fun position(id: String): Long = pos.getLong("p_$id", 0L)
    fun setPosition(id: String, ms: Long) = pos.edit { putLong("p_$id", ms) }
    fun isDone(id: String) = pos.getBoolean("d_$id", false)
    fun markDone(id: String, done: Boolean) = pos.edit {
        putBoolean("d_$id", done)
        if (done) remove("p_$id")
    }

    companion object {
        const val MODEL_FLASH = "eleven_flash_v2_5"
        const val MODEL_QUALITY = "eleven_multilingual_v2"
        const val DEFAULT_VOICE_ID = "JBFqnCBsd6RMkjVDRZzb"
        const val DEFAULT_VOICE_NAME = "George"
    }
}
