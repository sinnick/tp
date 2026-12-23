package dev.sinnick.threadpocket.data

import android.content.Context
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Offline-first store of articles: a local JSON copy of the server list, refreshed by sync(). */
class Repository(
    private val context: Context,
    private val settings: Settings,
    private val audio: AudioStore,
    http: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val file = File(context.filesDir, "threads.json")
    private val mutex = Mutex()
    private val http = http.newBuilder().readTimeout(90, TimeUnit.SECONDS).build()

    private val _articles = MutableStateFlow(load())
    val articles: StateFlow<List<Article>> = _articles.asStateFlow()

    private val _syncing = MutableStateFlow(false)
    val syncing: StateFlow<Boolean> = _syncing.asStateFlow()

    fun article(id: String?): Article? = id?.let { i -> _articles.value.firstOrNull { it.id == i } }

    private fun load(): List<Article> = try {
        if (file.exists()) json.decodeFromString<List<Article>>(file.readText()) else emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    /** Pulls the full list from the server. Returns the number of new articles. */
    suspend fun sync(): Result<Int> = withContext(Dispatchers.IO) {
        mutex.withLock {
            _syncing.value = true
            try {
                val req = Request.Builder().url(settings.apiBase + "threads").build()
                val body = http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw IOException("El servidor respondió ${r.code}")
                    r.body!!.string()
                }
                val list = json.decodeFromString<List<Article>>(body)
                val before = _articles.value.map { it.id }.toSet()
                val tmp = File(file.path + ".tmp")
                tmp.writeText(body)
                tmp.renameTo(file)
                _articles.value = list
                settings.lastSync = System.currentTimeMillis()
                // Drop audio of articles deleted on the server (e.g. from the PWA).
                // An empty list is more likely a server problem than "you deleted everything": keep the audio.
                if (list.isNotEmpty()) {
                    val ids = list.map { it.id }.toSet()
                    audio.metas.value.keys.filter { it !in ids }.forEach { audio.delete(it) }
                }
                prefetchImages(list)
                Result.success(list.count { it.id !in before })
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                _syncing.value = false
            }
        }
    }

    /** Asks the server to fetch and store a new X/Twitter URL. */
    /** Saves a link on the server. With [replies] the server pages through the whole conversation (slow). */
    suspend fun save(url: String, replies: Boolean = false): Result<SaveResult> = withContext(Dispatchers.IO) {
        try {
            val payload = buildJsonObject { put("url", url); put("replies", replies) }.toString()
            val req = Request.Builder().url(settings.apiBase + "save")
                .post(payload.toRequestBody("application/json".toMediaType())).build()
            val client = if (replies) http.newBuilder().readTimeout(150, TimeUnit.SECONDS).build() else http
            val text = client.newCall(req).execute().use { r ->
                val b = r.body?.string().orEmpty()
                if (!r.isSuccessful) {
                    val msg = runCatching { json.parseToJsonElement(b).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
                    throw IOException(msg ?: "Error ${r.code}")
                }
                b
            }
            val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            val name = obj?.get("authorName")?.jsonPrimitive?.content.orEmpty()
            val count = obj?.get("replyCount")?.jsonPrimitive?.content?.toIntOrNull() ?: 0
            sync()
            Result.success(SaveResult(name, count))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun delete(a: Article): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(settings.apiBase + "threads/" + URLEncoder.encode(a.filename, "UTF-8").replace("+", "%20"))
                .delete().build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful && r.code != 404) throw IOException("Error ${r.code}")
            }
            audio.delete(a.id)
            mutex.withLock {
                val list = _articles.value.filterNot { it.id == a.id }
                _articles.value = list
                file.writeText(json.encodeToString(list))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Warms Coil's persistent disk cache so covers and inline images work offline. */
    private fun prefetchImages(list: List<Article>) {
        val loader = SingletonImageLoader.get(context)
        list.flatMap { it.imageUrls }.forEach { u ->
            loader.enqueue(
                ImageRequest.Builder(context).data(u)
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .build()
            )
        }
    }
}

data class SaveResult(val authorName: String, val replyCount: Int) {
    val message: String
        get() = buildString {
            append(if (authorName.isBlank()) "Guardado" else "Guardado: $authorName")
            if (replyCount > 0) append(" con $replyCount respuestas")
        }
}
