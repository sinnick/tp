package dev.sinnick.threadpocket.playback

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import dev.sinnick.threadpocket.App
import dev.sinnick.threadpocket.data.Article

/** Maps downloaded articles to Media3 items (shared by the app UI, notification and Android Auto). */
class MediaCatalog(private val app: App) {

    fun item(a: Article): MediaItem? {
        val f = app.audio.file(a.id) ?: return null
        return MediaItem.Builder()
            .setMediaId(a.id)
            .setUri(Uri.fromFile(f))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(a.displayTitle)
                    .setArtist(a.byline)
                    .setAlbumTitle("Thread Pocket")
                    .setArtworkUri(a.coverImage?.toUri())
                    .setIsPlayable(true)
                    .setIsBrowsable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_PODCAST_EPISODE)
                    .build()
            )
            .build()
    }

    fun item(id: String): MediaItem? = app.repo.article(id)?.let { item(it) }

    /** Every downloaded article, newest first, unfinished before finished. */
    fun downloaded(): List<MediaItem> =
        app.repo.articles.value
            .sortedBy { app.settings.isDone(it.id) }
            .mapNotNull { item(it) }

    /** A queue that starts at [id] and continues with the rest of the downloads. */
    fun queueFrom(id: String): Pair<List<MediaItem>, Int> {
        val all = downloaded()
        val idx = all.indexOfFirst { it.mediaId == id }
        return if (idx < 0) (listOfNotNull(item(id)) to 0) else (all to idx)
    }

    val root: MediaItem = folder(ROOT, "Thread Pocket")
    val downloadsFolder: MediaItem = folder(DOWNLOADS, "Descargados")

    private fun folder(id: String, title: String) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_PODCASTS).build()
        ).build()

    companion object {
        const val ROOT = "root"
        const val DOWNLOADS = "downloads"
    }
}
