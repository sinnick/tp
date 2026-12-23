package dev.sinnick.threadpocket.audio

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.sinnick.threadpocket.data.TextCleaner
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.RandomAccessFile
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/** Free, fully offline synthesis with the phone's TTS engine, rendered to an .m4a file. */
class DeviceTts(private val context: Context) {

    suspend fun synthesize(text: String, out: File, onProgress: suspend (Float) -> Unit): String {
        val tts = init()
        val tmp = File(context.cacheDir, "tts_${System.nanoTime()}").apply { mkdirs() }
        var encoder: AacEncoder? = null
        try {
            val locale = if (TextCleaner.looksSpanish(text)) Locale.forLanguageTag("es-US") else Locale.US
            val r = tts.setLanguage(locale)
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts.language = Locale.getDefault()
            val voiceLabel = tts.voice?.name ?: tts.defaultEngine

            val pending = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) {}
                override fun onDone(id: String) { pending[id]?.complete(Unit) }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String) { pending[id]?.completeExceptionally(IllegalStateException("Error del motor de voz")) }
                override fun onError(id: String, code: Int) { pending[id]?.completeExceptionally(IllegalStateException("Error del motor de voz ($code)")) }
            })

            val max = (TextToSpeech.getMaxSpeechInputLength() - 200).coerceIn(500, 3800)
            val chunks = TextCleaner.chunks(text, max)
            val buf = ByteArray(64 * 1024)
            for ((i, chunk) in chunks.withIndex()) {
                coroutineContext.ensureActive()
                val wav = File(tmp, "$i.wav")
                val uid = "u$i"
                val done = CompletableDeferred<Unit>().also { pending[uid] = it }
                if (tts.synthesizeToFile(chunk, Bundle(), wav, uid) != TextToSpeech.SUCCESS) error("El motor de voz rechazó el texto")
                withTimeout(240_000) { done.await() }

                val w = WavInfo.read(wav)
                require(w.bits == 16) { "Formato de audio no soportado (${w.bits} bits)" }
                val enc = encoder ?: AacEncoder(out, w.sampleRate, w.channels).also { encoder = it }
                RandomAccessFile(wav, "r").use { raf ->
                    raf.seek(w.dataOffset)
                    var left = w.dataSize
                    while (left > 0) {
                        val n = raf.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (n <= 0) break
                        enc.write(buf, n); left -= n
                    }
                }
                enc.silence(350)
                wav.delete()
                onProgress((i + 1f) / chunks.size)
            }
            encoder?.finish() ?: error("No hay texto para leer")
            encoder = null
            return voiceLabel
        } catch (e: Throwable) {
            encoder?.release()
            out.delete()
            throw e
        } finally {
            tts.shutdown()
            tmp.deleteRecursively()
        }
    }

    private suspend fun init(): TextToSpeech {
        val status = CompletableDeferred<Int>()
        val tts = TextToSpeech(context.applicationContext) { status.complete(it) }
        try {
            if (withTimeout(15_000) { status.await() } != TextToSpeech.SUCCESS) error("No hay motor de voz disponible en el teléfono")
        } catch (e: Throwable) {
            tts.shutdown(); throw e
        }
        return tts
    }
}
