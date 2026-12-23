package dev.sinnick.threadpocket.ui

import android.content.ComponentName
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dev.sinnick.threadpocket.playback.PlaybackService

/** Compose-observable view of the MediaController connected to [PlaybackService]. */
class PlayerState(private val context: Context) {
    private var future: ListenableFuture<MediaController>? = null
    var controller by mutableStateOf<MediaController?>(null); private set

    var currentId by mutableStateOf<String?>(null); private set
    var title by mutableStateOf(""); private set
    var artist by mutableStateOf(""); private set
    var isPlaying by mutableStateOf(false); private set
    var isBuffering by mutableStateOf(false); private set
    var position by mutableLongStateOf(0L); private set
    var duration by mutableLongStateOf(0L); private set
    var speed by mutableFloatStateOf(1f); private set

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    fun connect() {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val f = MediaController.Builder(context, token).buildAsync()
        future = f
        f.addListener({
            runCatching { f.get() }.getOrNull()?.let {
                controller = it
                it.addListener(listener)
                refresh()
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun release() {
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
    }

    fun refresh() {
        val c = controller ?: return
        currentId = c.currentMediaItem?.mediaId
        title = c.mediaMetadata.title?.toString().orEmpty()
        artist = c.mediaMetadata.artist?.toString().orEmpty()
        isPlaying = c.isPlaying
        isBuffering = c.playbackState == Player.STATE_BUFFERING
        position = c.currentPosition.coerceAtLeast(0)
        duration = c.duration.takeIf { it > 0 } ?: 0L
        speed = c.playbackParameters.speed
    }

    /** Plays [id] from its saved position (the service builds the queue), or toggles if it is current. */
    fun playOrToggle(id: String) {
        val c = controller ?: return
        if (currentId == id && c.playbackState != Player.STATE_ENDED && c.playbackState != Player.STATE_IDLE) {
            if (c.isPlaying) c.pause() else c.play()
            return
        }
        c.setMediaItem(MediaItem.Builder().setMediaId(id).build())
        c.prepare()
        c.play()
    }

    fun toggle() = controller?.let { if (it.isPlaying) it.pause() else it.play() }
    fun seekBack() = controller?.seekBack()
    fun seekForward() = controller?.seekForward()
    fun seekTo(ms: Long) = controller?.seekTo(ms)
    fun next() = controller?.seekToNextMediaItem()

    fun changeSpeed(v: Float) {
        controller?.setPlaybackSpeed(v)
        speed = v
    }

    fun stopIfPlaying(id: String) {
        val c = controller ?: return
        if (c.currentMediaItem?.mediaId == id) { c.stop(); c.clearMediaItems() }
    }
}
