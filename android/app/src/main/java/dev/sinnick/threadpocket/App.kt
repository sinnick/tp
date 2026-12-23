package dev.sinnick.threadpocket

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import dev.sinnick.threadpocket.audio.ElevenLabs
import dev.sinnick.threadpocket.data.AudioStore
import dev.sinnick.threadpocket.data.Repository
import dev.sinnick.threadpocket.data.Settings
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath
import java.util.concurrent.TimeUnit

class App : Application(), SingletonImageLoader.Factory {
    val http: OkHttpClient by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }
    val settings by lazy { Settings(this) }
    val audio by lazy { AudioStore(this) }
    val repo by lazy { Repository(this, settings, audio, http) }
    val eleven by lazy { ElevenLabs(http) }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_DOWNLOADS, "Descargas de audio", NotificationManager.IMPORTANCE_LOW)
        )
    }

    // Images live in filesDir (not cacheDir) so Android doesn't evict them: offline reading keeps its pictures.
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { http })) }
            .diskCache {
                DiskCache.Builder()
                    .directory(filesDir.resolve("images").toOkioPath())
                    .maxSizeBytes(400L * 1024 * 1024)
                    .build()
            }
            .build()

    companion object {
        const val CHANNEL_DOWNLOADS = "downloads"
    }
}
