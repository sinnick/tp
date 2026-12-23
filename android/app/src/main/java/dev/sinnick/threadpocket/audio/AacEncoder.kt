package dev.sinnick.threadpocket.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.RandomAccessFile

/** Streams 16-bit PCM into an AAC-LC .m4a file (~64 kbps mono: ~30 MB per hour). */
class AacEncoder(out: File, private val sampleRate: Int, private val channels: Int) {
    private val codec: MediaCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    private val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val info = MediaCodec.BufferInfo()
    private var track = -1
    private var muxing = false
    private var frames = 0L
    private val bytesPerFrame = 2 * channels

    init {
        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channels).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 64_000 * channels)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16 * 1024)
        }
        codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
    }

    fun write(pcm: ByteArray, length: Int = pcm.size) {
        var off = 0
        while (off < length) {
            val idx = codec.dequeueInputBuffer(10_000)
            if (idx < 0) { drain(false); continue }
            val buf = codec.getInputBuffer(idx)!!
            buf.clear()
            var n = minOf(buf.remaining(), length - off)
            n -= n % bytesPerFrame
            buf.put(pcm, off, n)
            codec.queueInputBuffer(idx, 0, n, frames * 1_000_000L / sampleRate, 0)
            frames += n / bytesPerFrame
            off += n
            drain(false)
        }
    }

    fun silence(ms: Int) {
        val bytes = sampleRate * ms / 1000 * bytesPerFrame
        write(ByteArray(bytes))
    }

    fun finish() {
        while (true) {
            val idx = codec.dequeueInputBuffer(10_000)
            if (idx >= 0) {
                codec.queueInputBuffer(idx, 0, 0, frames * 1_000_000L / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                break
            }
            drain(false)
        }
        drain(true)
        release()
    }

    fun release() {
        runCatching { codec.stop() }
        runCatching { codec.release() }
        if (muxing) runCatching { muxer.stop() }
        runCatching { muxer.release() }
    }

    private fun drain(eos: Boolean) {
        while (true) {
            val idx = codec.dequeueOutputBuffer(info, 10_000)
            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!eos) return
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start(); muxing = true
                }
                idx >= 0 -> {
                    val buf = codec.getOutputBuffer(idx)!!
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                    if (info.size > 0 && muxing) {
                        buf.position(info.offset); buf.limit(info.offset + info.size)
                        muxer.writeSampleData(track, buf, info)
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }
}

/** Minimal RIFF/WAVE reader: finds the fmt and data chunks. */
class WavInfo(val sampleRate: Int, val channels: Int, val bits: Int, val dataOffset: Long, val dataSize: Long) {
    companion object {
        fun read(f: File): WavInfo = RandomAccessFile(f, "r").use { r ->
            fun le32(): Long { val b = ByteArray(4); r.readFully(b); return (b[0].toLong() and 0xff) or ((b[1].toLong() and 0xff) shl 8) or ((b[2].toLong() and 0xff) shl 16) or ((b[3].toLong() and 0xff) shl 24) }
            fun le16(): Int { val b = ByteArray(2); r.readFully(b); return (b[0].toInt() and 0xff) or ((b[1].toInt() and 0xff) shl 8) }
            fun tag(): String { val b = ByteArray(4); r.readFully(b); return String(b, Charsets.US_ASCII) }
            require(tag() == "RIFF") { "WAV inválido" }; le32(); require(tag() == "WAVE") { "WAV inválido" }
            var rate = 0; var ch = 0; var bits = 0
            while (r.filePointer + 8 <= r.length()) {
                val id = tag(); val size = le32()
                val start = r.filePointer
                if (id == "fmt ") {
                    le16(); ch = le16(); rate = le32().toInt(); le32(); le16(); bits = le16()
                } else if (id == "data") {
                    val avail = r.length() - start
                    val ds = if (size <= 0 || size > avail) avail else size
                    return WavInfo(rate, ch, bits, start, ds)
                }
                r.seek(start + size + (size and 1))
            }
            error("WAV sin datos")
        }
    }
}
