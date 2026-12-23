package dev.sinnick.threadpocket.playback

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dev.sinnick.threadpocket.App
import dev.sinnick.threadpocket.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.guava.future

/**
 * Background playback. Media3 gives us the media notification, lock-screen and Bluetooth controls,
 * audio focus, and the MediaLibraryService that Android Auto browses.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {
    private val app get() = application as App
    private lateinit var catalog: MediaCatalog
    private var session: MediaLibrarySession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())
    private var currentId: String? = null

    private val saver = object : Runnable {
        override fun run() {
            savePosition()
            handler.postDelayed(this, 5_000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        catalog = MediaCatalog(app)

        val extractors = DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(this), extractors))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // pause when headphones/car BT disconnect
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(15_000)
            .setSeekForwardIncrementMs(30_000)
            .build()
        player.playbackParameters = PlaybackParameters(app.settings.speed)
        player.addListener(PlayerListener(player))

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(open)
            .setBitmapLoader(CacheBitmapLoader(CoilBitmapLoader()))
            .setMediaButtonPreferences(
                ImmutableList.of(
                    CommandButton.Builder(CommandButton.ICON_SKIP_BACK_15)
                        .setDisplayName("Atrás 15 s").setPlayerCommand(Player.COMMAND_SEEK_BACK)
                        .setSlots(CommandButton.SLOT_BACK).build(),
                    CommandButton.Builder(CommandButton.ICON_SKIP_FORWARD_30)
                        .setDisplayName("Adelante 30 s").setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
                        .setSlots(CommandButton.SLOT_FORWARD).build(),
                )
            )
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            savePosition(); stopSelf()
        }
    }

    override fun onDestroy() {
        savePosition()
        handler.removeCallbacks(saver)
        scope.cancel()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }

    private fun savePosition() {
        val p = session?.player ?: return
        val id = p.currentMediaItem?.mediaId ?: return
        if (p.playbackState == Player.STATE_ENDED) return
        if (p.currentPosition > 0) app.settings.setPosition(id, p.currentPosition)
        app.settings.lastPlayedId = id
    }

    private inner class PlayerListener(private val player: Player) : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            handler.removeCallbacks(saver)
            savePosition()
            if (isPlaying) handler.postDelayed(saver, 5_000)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val prev = currentId
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && prev != null) app.settings.markDone(prev, true)
            currentId = mediaItem?.mediaId
            currentId?.let { app.settings.lastPlayedId = it }
        }

        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_ENDED) player.currentMediaItem?.mediaId?.let { app.settings.markDone(it, true) }
        }

        override fun onPlaybackParametersChanged(params: PlaybackParameters) {
            app.settings.speed = params.speed
        }
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(LibraryResult.ofItem(catalog.root, params))

        override fun onGetChildren(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String,
            page: Int, pageSize: Int, params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val items = when (parentId) {
                MediaCatalog.ROOT -> listOf(catalog.downloadsFolder)
                MediaCatalog.DOWNLOADS -> catalog.downloaded()
                else -> emptyList()
            }
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))
        }

        override fun onGetItem(
            session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val item = when (mediaId) {
                MediaCatalog.ROOT -> catalog.root
                MediaCatalog.DOWNLOADS -> catalog.downloadsFolder
                else -> catalog.item(mediaId)
            }
            return Futures.immediateFuture(
                if (item != null) LibraryResult.ofItem(item, null) else LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
            )
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.mapNotNull { catalog.item(it.mediaId) }.toMutableList())

        /** Picking one article (from the app or the car) queues the rest of the downloads after it. */
        override fun onSetMediaItems(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>,
            startIndex: Int, startPositionMs: Long,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val picked = mediaItems.getOrNull(if (startIndex == C.INDEX_UNSET) 0 else startIndex)
                ?: return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0))
            return Futures.immediateFuture(resumeAt(picked.mediaId, startPositionMs))
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession, controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val id = app.settings.lastPlayedId ?: catalog.downloaded().firstOrNull()?.mediaId
            return Futures.immediateFuture(
                if (id == null) MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0) else resumeAt(id, C.TIME_UNSET)
            )
        }
    }

    private fun resumeAt(id: String, positionMs: Long): MediaSession.MediaItemsWithStartPosition {
        val (queue, idx) = catalog.queueFrom(id)
        val pos = if (positionMs == C.TIME_UNSET || positionMs <= 0) app.settings.position(id) else positionMs
        if (app.settings.isDone(id)) app.settings.markDone(id, false)
        return MediaSession.MediaItemsWithStartPosition(queue, idx, pos)
    }

    /** Loads artwork through Coil, so covers cached for offline reading also show on the lock screen and in the car. */
    private inner class CoilBitmapLoader : BitmapLoader {
        override fun supportsMimeType(mimeType: String) = mimeType.startsWith("image/")

        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
            scope.future(Dispatchers.IO) {
                BitmapFactory.decodeByteArray(data, 0, data.size) ?: error("No se pudo decodificar la imagen")
            }

        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> = scope.future(Dispatchers.IO) {
            val req = ImageRequest.Builder(this@PlaybackService).data(uri.toString()).size(512).allowHardware(false).build()
            val res = SingletonImageLoader.get(this@PlaybackService).execute(req)
            (res as? SuccessResult)?.image?.toBitmap() ?: error("Sin carátula")
        }
    }
}
