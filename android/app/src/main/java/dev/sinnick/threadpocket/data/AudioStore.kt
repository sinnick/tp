package dev.sinnick.threadpocket.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File

/** Generated audio files, one per article, in app-private storage (survives offline, not cleared as cache). */
class AudioStore(context: Context) {
    val dir = File(context.filesDir, "audio").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }

    private val _metas = MutableStateFlow(scan())
    val metas: StateFlow<Map<String, AudioMeta>> = _metas.asStateFlow()

    private fun scan(): Map<String, AudioMeta> =
        dir.listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { f ->
            runCatching { json.decodeFromString<AudioMeta>(f.readText()) }.getOrNull()
                ?.takeIf { File(dir, it.file).exists() }
                ?.let { f.nameWithoutExtension to it }
        }.toMap()

    fun file(id: String): File? = _metas.value[id]?.let { File(dir, it.file) }?.takeIf { it.exists() }

    @Synchronized
    fun commit(id: String, audio: File, ext: String, meta: AudioMeta) {
        delete(id)
        val dest = File(dir, "$id.$ext")
        if (!audio.renameTo(dest)) {
            audio.copyTo(dest, overwrite = true); audio.delete()
        }
        val m = meta.copy(file = dest.name)
        File(dir, "$id.json").writeText(json.encodeToString(m))
        _metas.value = _metas.value + (id to m)
    }

    @Synchronized
    fun delete(id: String) {
        _metas.value[id]?.let { File(dir, it.file).delete() }
        File(dir, "$id.json").delete()
        _metas.value = _metas.value - id
    }

    @Synchronized
    fun deleteAll() {
        dir.listFiles()?.forEach { it.delete() }
        _metas.value = emptyMap()
    }

    fun sizeBytes(): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L
}
