package dev.sinnick.threadpocket.audio

import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.sinnick.threadpocket.App
import dev.sinnick.threadpocket.R
import dev.sinnick.threadpocket.data.AudioMeta
import dev.sinnick.threadpocket.data.TextCleaner
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

/** Generates ("downloads") the audio of one article in the background. */
class AudioWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    private val app = ctx.applicationContext as App
    private val id = inputData.getString(KEY_ID)!!
    private val engine = inputData.getString(KEY_ENGINE)!!
    private val notifId = 1000 + id.hashCode().and(0xffff)

    override suspend fun getForegroundInfo() = foreground(0f)

    override suspend fun doWork(): Result {
        val article = app.repo.article(id) ?: return fail("El artículo ya no existe")
        runCatching { setForeground(foreground(0f)) }
        val text = TextCleaner.forSpeech(article)
        return try {
            if (engine == AudioMeta.ENGINE_ELEVEN) eleven(text) else device(text)
            Result.success()
        } catch (e: Exception) {
            if (isStopped) Result.failure() else fail(e.message ?: e.javaClass.simpleName)
        }
    }

    private suspend fun eleven(text: String) {
        val s = app.settings
        val key = s.elevenKey.ifBlank { throw IllegalStateException("Falta la API key de ElevenLabs (Ajustes)") }
        val model = s.model
        val chunks = TextCleaner.chunks(text, CHUNK)
        // Parts survive failures, so a retry never pays twice for the same chunk.
        val partsDir = File(app.filesDir, "parts/${id}_${s.voiceId}_$model").apply { mkdirs() }
        val needed = chunks.indices.filterNot { File(partsDir, "$it.mp3").exists() }.sumOf { chunks[it].length }
        val estimate = s.estimateCredits(needed, model)
        val sub = app.eleven.subscription(key)
        if (estimate > sub.remaining) {
            throw IllegalStateException("Necesitás ≈$estimate créditos y te quedan ${sub.remaining}")
        }

        var credits = 0
        for ((i, chunk) in chunks.withIndex()) {
            val part = File(partsDir, "$i.mp3")
            if (!part.exists()) {
                credits += app.eleven.synthesize(
                    key, s.voiceId, model, chunk,
                    previous = chunks.getOrNull(i - 1)?.takeLast(1000),
                    next = chunks.getOrNull(i + 1)?.take(500),
                    out = part,
                )
            }
            progress((i + 1f) / chunks.size)
        }
        val joined = File(app.filesDir, "audio/$id.mp3.tmp")
        joined.outputStream().use { o -> chunks.indices.forEach { File(partsDir, "$it.mp3").inputStream().use { i -> i.copyTo(o) } } }
        app.audio.commit(id, joined, "mp3", AudioMeta(AudioMeta.ENGINE_ELEVEN, s.voiceName, "", text.length, credits, System.currentTimeMillis()))
        partsDir.deleteRecursively()
        if (credits > 0 && needed > 0) s.setCostFactor(model, credits.toFloat() / needed)
    }

    private suspend fun device(text: String) {
        val out = File(app.filesDir, "audio/$id.m4a.tmp")
        val voice = DeviceTts(app).synthesize(text, out) { progress(it) }
        app.audio.commit(id, out, "m4a", AudioMeta(AudioMeta.ENGINE_DEVICE, voice, "", text.length, 0, System.currentTimeMillis()))
    }

    private suspend fun progress(p: Float) {
        setProgress(workDataOf(KEY_PROGRESS to p))
        app.getSystemService(NotificationManager::class.java).notify(notifId, notification(p))
    }

    private fun fail(msg: String) = Result.failure(workDataOf(KEY_ERROR to msg))

    private fun notification(p: Float) = NotificationCompat.Builder(app, App.CHANNEL_DOWNLOADS)
        .setSmallIcon(R.drawable.ic_stat_download)
        .setContentTitle(app.repo.article(id)?.displayTitle ?: "Generando audio")
        .setContentText(if (engine == AudioMeta.ENGINE_ELEVEN) "ElevenLabs" else "Voz del teléfono")
        .setProgress(100, (p * 100).toInt(), p == 0f)
        .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
        .build()

    private fun foreground(p: Float) = ForegroundInfo(notifId, notification(p), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    companion object {
        const val KEY_ID = "id"
        const val KEY_ENGINE = "engine"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"
        private const val TAG = "audio"
        private const val CHUNK = 4500

        private fun name(id: String) = "audio_$id"

        fun start(ctx: Context, id: String, engine: String) {
            val req = OneTimeWorkRequestBuilder<AudioWorker>()
                .setInputData(workDataOf(KEY_ID to id, KEY_ENGINE to engine))
                .addTag(TAG).addTag("id:$id").addTag("engine:$engine")
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .apply {
                    if (engine == AudioMeta.ENGINE_ELEVEN)
                        setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                }
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(name(id), ExistingWorkPolicy.REPLACE, req)
        }

        fun cancel(ctx: Context, id: String) {
            WorkManager.getInstance(ctx).cancelUniqueWork(name(id))
        }

        fun clearFinished(ctx: Context) = WorkManager.getInstance(ctx).pruneWork()

        /** id -> current job state, for the download badges. */
        fun jobs(ctx: Context): Flow<Map<String, Job>> =
            WorkManager.getInstance(ctx).getWorkInfosByTagFlow(TAG).map { infos ->
                infos.sortedBy { it.state == WorkInfo.State.SUCCEEDED }.mapNotNull { w ->
                    val id = w.tags.firstOrNull { it.startsWith("id:") }?.removePrefix("id:") ?: return@mapNotNull null
                    val engine = w.tags.firstOrNull { it.startsWith("engine:") }?.removePrefix("engine:") ?: ""
                    id to Job(w.state, w.progress.getFloat(KEY_PROGRESS, 0f), w.outputData.getString(KEY_ERROR), engine)
                }.toMap()
            }
    }

    data class Job(val state: WorkInfo.State, val progress: Float, val error: String?, val engine: String) {
        val active get() = state == WorkInfo.State.RUNNING || state == WorkInfo.State.ENQUEUED || state == WorkInfo.State.BLOCKED
        val waitingForNetwork get() = state == WorkInfo.State.ENQUEUED
    }
}
