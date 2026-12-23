package dev.sinnick.threadpocket.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One saved thread/article, exactly as the server's GET /threads returns it. */
@Serializable
data class Article(
    val filename: String,
    val author: String? = null,
    @SerialName("author_name") val authorName: String? = null,
    @SerialName("tweet_id") val tweetId: String? = null,
    val url: String? = null,
    val type: String? = null,
    val title: String? = null,
    @SerialName("cover_image") val coverImage: String? = null,
    @SerialName("saved_at") val savedAt: String? = null,
    /** Number of replies saved with the thread (only when saved "con respuestas"). */
    val replies: String? = null,
    val content: String = "",
) {
    val id: String get() = tweetId?.takeIf { it.isNotBlank() } ?: filename.removeSuffix(".md")

    val isArticle: Boolean get() = type == "article"

    val replyCount: Int get() = replies?.toIntOrNull() ?: 0

    val byline: String get() = authorName?.takeIf { it.isNotBlank() } ?: author ?: ""

    val displayTitle: String
        get() {
            title?.takeIf { it.isNotBlank() }?.let { return it }
            // Threads: first tweet's first line (content = header, ---, tweet, ---, tweet...)
            val firstTweet = content.split("\n---\n").getOrNull(1)?.trim().orEmpty()
            val line = firstTweet.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                .replace(Regex("https?://\\S+"), "").trim()
            return if (line.isBlank()) "Hilo de $byline" else line.take(110)
        }

    /** Characters that will actually be spoken (roughly). */
    val speechChars: Int by lazy { TextCleaner.forSpeech(this).length }

    /** ~150 wpm, ~6 chars per word. */
    val listenMinutes: Int get() = (speechChars / 900).coerceAtLeast(1)

    val imageUrls: List<String>
        get() = buildList {
            coverImage?.let { add(it) }
            Regex("!\\[[^]]*]\\(([^)\\s]+)\\)").findAll(content).forEach { add(it.groupValues[1]) }
        }.distinct()
}

@Serializable
data class AudioMeta(
    val engine: String,            // "eleven" | "device"
    val voice: String,
    val file: String,
    val chars: Int,
    val credits: Int = 0,
    val createdAt: Long,
) {
    val engineLabel: String get() = if (engine == ENGINE_ELEVEN) "ElevenLabs" else "Voz del teléfono"

    companion object {
        const val ENGINE_ELEVEN = "eleven"
        const val ENGINE_DEVICE = "device"
    }
}
