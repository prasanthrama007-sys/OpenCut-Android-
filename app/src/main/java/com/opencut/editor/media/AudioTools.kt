package com.opencut.editor.media

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Decodes the audio of a media file to mono 16-bit PCM at a chosen sample rate, in chunks. */
object AudioDecoder {

    /**
     * Calls [onChunk] with mono samples at [targetRate] for the range [startMs, endMs) of the file.
     * Returns false if the file has no decodable audio. Blocking.
     */
    fun decode(
        context: Context,
        uri: String,
        startMs: Long,
        endMs: Long,
        targetRate: Int,
        onChunk: (ShortArray, Int) -> Unit,
        isCancelled: () -> Boolean = { false },
    ): Boolean {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(context, Uri.parse(uri), null)
            var track = -1
            for (i in 0 until ex.trackCount) {
                val mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    track = i
                    break
                }
            }
            if (track < 0) return false
            ex.selectTrack(track)
            val fmt = ex.getTrackFormat(track)
            val mime = fmt.getString(MediaFormat.KEY_MIME)!!
            val startUs = startMs * 1000
            val endUs = endMs * 1000
            ex.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            val c = MediaCodec.createDecoderByType(mime)
            codec = c
            c.configure(fmt, null, null, 0)
            c.start()
            var channels = fmt.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 1)
            var rate = fmt.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 44100)
            var floatPcm = false
            val resampler = Resampler(targetRate)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var idle = 0
            while (!outputDone && !isCancelled()) {
                if (!inputDone) {
                    val inIdx = c.dequeueInputBuffer(5000)
                    if (inIdx >= 0) {
                        val buf = c.getInputBuffer(inIdx)!!
                        val size = ex.readSampleData(buf, 0)
                        val t = ex.sampleTime
                        if (size < 0 || t > endUs) {
                            c.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            c.queueInputBuffer(inIdx, 0, size, t, 0)
                            ex.advance()
                        }
                    }
                }
                val outIdx = c.dequeueOutputBuffer(info, 5000)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val of = c.outputFormat
                        channels = of.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, channels)
                        rate = of.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, rate)
                        floatPcm = of.getIntegerOrDefault(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT) ==
                            AudioFormat.ENCODING_PCM_FLOAT
                    }
                    outIdx >= 0 -> {
                        idle = 0
                        if (info.size > 0) {
                            val buf = c.getOutputBuffer(outIdx)!!
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            buf.order(ByteOrder.nativeOrder())
                            val bytesPerSample = if (floatPcm) 4 else 2
                            val frames = info.size / (bytesPerSample * channels.coerceAtLeast(1))
                            val mono = ShortArray(frames)
                            for (f in 0 until frames) {
                                var sum = 0f
                                for (ch in 0 until channels) {
                                    sum += if (floatPcm) buf.float * 32767f else buf.short.toFloat()
                                }
                                mono[f] = (sum / channels).toInt().coerceIn(-32768, 32767).toShort()
                            }
                            // Drop samples before the requested start (decoding starts at a sync frame).
                            val chunkStartUs = info.presentationTimeUs
                            var from = 0
                            if (chunkStartUs < startUs) {
                                from = ((startUs - chunkStartUs) * rate / 1_000_000).toInt().coerceIn(0, frames)
                            }
                            var to = frames
                            val chunkEndUs = chunkStartUs + frames * 1_000_000L / rate
                            if (chunkEndUs > endUs) {
                                to = (frames - ((chunkEndUs - endUs) * rate / 1_000_000).toInt()).coerceIn(from, frames)
                            }
                            if (to > from) {
                                val out = resampler.process(mono.copyOfRange(from, to), rate)
                                if (out.isNotEmpty()) onChunk(out, targetRate)
                            }
                        }
                        c.releaseOutputBuffer(outIdx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                    else -> {
                        if (inputDone && ++idle > 400) outputDone = true
                    }
                }
            }
            return true
        } catch (_: Exception) {
            return false
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            try { ex.release() } catch (_: Exception) {}
        }
    }

    private fun MediaFormat.getIntegerOrDefault(key: String, def: Int): Int =
        if (containsKey(key)) getInteger(key) else def
}

/** Streaming linear-interpolation resampler. */
class Resampler(private val outRate: Int) {
    private var pos = 0.0
    private var prev: Short = 0

    fun process(input: ShortArray, inRate: Int): ShortArray {
        if (input.isEmpty()) return ShortArray(0)
        if (inRate == outRate) return input
        val step = inRate.toDouble() / outRate
        val out = ArrayList<Short>(((input.size / step) + 2).toInt())
        while (pos < input.size) {
            val i = pos.toInt()
            val frac = pos - i
            val a = if (i - 1 < 0) prev.toDouble() else input[i - 1].toDouble()
            val b = input[i].toDouble()
            out.add((a + (b - a) * frac).toInt().toShort())
            pos += step
        }
        pos -= input.size
        prev = input[input.size - 1]
        return out.toShortArray()
    }
}

/** Simple onset-based beat detection. */
object BeatDetector {
    /** Returns beat times in milliseconds from the start of the file. Blocking. */
    fun detect(context: Context, uri: String, durationMs: Long): List<Long> {
        val rate = 11025
        val hop = 256
        val energies = ArrayList<Float>()
        var acc = 0.0
        var count = 0
        AudioDecoder.decode(context, uri, 0, durationMs, rate, { chunk, _ ->
            for (s in chunk) {
                val v = s / 32768.0
                acc += v * v
                count++
                if (count == hop) {
                    energies.add(acc.toFloat())
                    acc = 0.0
                    count = 0
                }
            }
        })
        if (energies.size < 8) return emptyList()
        val hopMs = hop * 1000.0 / rate
        val onset = FloatArray(energies.size)
        for (i in 1 until energies.size) onset[i] = max(0f, energies[i] - energies[i - 1])
        val beats = ArrayList<Long>()
        val win = 16
        var lastBeat = -100000L
        for (i in 1 until onset.size - 1) {
            var sum = 0f
            var n = 0
            for (j in max(0, i - win) until min(onset.size, i + win)) { sum += onset[j]; n++ }
            val mean = sum / n
            val v = onset[i]
            if (v > mean * 1.6f && v > 1e-4f && v >= onset[i - 1] && v >= onset[i + 1]) {
                val t = (i * hopMs).toLong()
                if (t - lastBeat >= 280) {
                    beats.add(t)
                    lastBeat = t
                }
            }
        }
        return beats
    }
}

/** Generated sound effects and silence, written as WAV files. */
object SoundFx {
    val effects = listOf(
        Preset("whoosh", "Whoosh", "💨"),
        Preset("swipe", "Swipe", "👋"),
        Preset("pop", "Pop", "🫧"),
        Preset("click", "Click", "🖱"),
        Preset("ding", "Ding", "🔔"),
        Preset("beep", "Beep", "📟"),
        Preset("rise", "Riser", "📈"),
        Preset("drop", "Drop", "📉"),
        Preset("boom", "Boom", "💥"),
        Preset("camera", "Shutter", "📸"),
        Preset("heartbeat", "Heartbeat", "💓"),
        Preset("error", "Error", "❌"),
    )

    private const val RATE = 44100

    private fun synth(id: String): FloatArray {
        val rnd = Random(42)
        fun buf(sec: Float) = FloatArray((sec * RATE).toInt())
        fun tone(out: FloatArray, from: Int, f0: Float, f1: Float, len: Int, amp: Float, decay: Float) {
            var phase = 0.0
            for (i in 0 until len) {
                if (from + i >= out.size) break
                val p = i.toFloat() / len
                val f = f0 + (f1 - f0) * p
                phase += 2 * PI * f / RATE
                out[from + i] += (sin(phase) * amp * exp(-decay * p)).toFloat()
            }
        }
        return when (id) {
            "whoosh", "swipe" -> {
                val sec = if (id == "whoosh") 0.7f else 0.3f
                val out = buf(sec)
                var lp = 0f
                for (i in out.indices) {
                    val p = i.toFloat() / out.size
                    val cutoff = 0.02f + 0.25f * sin(PI * p).toFloat()
                    lp += cutoff * ((rnd.nextFloat() * 2 - 1) - lp)
                    out[i] = lp * sin(PI * p).toFloat() * 1.8f
                }
                out
            }
            "pop" -> buf(0.12f).also { tone(it, 0, 700f, 180f, it.size, 0.9f, 4f) }
            "click" -> buf(0.03f).also { b -> for (i in b.indices) b[i] = (rnd.nextFloat() * 2 - 1) * (1 - i.toFloat() / b.size) * 0.8f }
            "ding" -> buf(1.2f).also { tone(it, 0, 1320f, 1320f, it.size, 0.5f, 5f); tone(it, 0, 2640f, 2640f, it.size, 0.25f, 7f) }
            "beep" -> buf(0.25f).also { tone(it, 0, 1000f, 1000f, it.size, 0.5f, 0.5f) }
            "rise" -> buf(1.6f).also { b ->
                tone(b, 0, 200f, 1400f, b.size, 0.35f, -1.2f)
                for (i in b.indices) b[i] += (rnd.nextFloat() * 2 - 1) * 0.08f * i / b.size
            }
            "drop" -> buf(1.0f).also { tone(it, 0, 1200f, 80f, it.size, 0.6f, 1.5f) }
            "boom" -> buf(1.4f).also { b ->
                tone(b, 0, 70f, 35f, b.size, 1.0f, 4f)
                var lp = 0f
                for (i in b.indices) {
                    lp += 0.05f * ((rnd.nextFloat() * 2 - 1) - lp)
                    b[i] += lp * 2.5f * exp(-6f * i / b.size)
                }
            }
            "camera" -> buf(0.25f).also { b ->
                for (i in b.indices) {
                    val env = if (i < b.size / 6) 1f else if (i in b.size / 2 until b.size / 2 + b.size / 8) 0.8f else 0.05f
                    b[i] = (rnd.nextFloat() * 2 - 1) * env * 0.6f
                }
            }
            "heartbeat" -> buf(1.0f).also { b ->
                tone(b, 0, 60f, 40f, RATE / 8, 1f, 3f)
                tone(b, RATE / 4, 55f, 38f, RATE / 8, 0.8f, 3f)
            }
            "error" -> buf(0.5f).also { b ->
                tone(b, 0, 220f, 220f, RATE / 5, 0.5f, 0.3f)
                tone(b, RATE / 4, 160f, 160f, RATE / 4, 0.5f, 0.3f)
            }
            else -> buf(0.2f)
        }
    }

    fun create(context: Context, id: String): File {
        val dir = File(context.filesDir, "sfx").apply { mkdirs() }
        val f = File(dir, "$id.wav")
        if (!f.exists()) {
            val s = synth(id)
            var peak = 0.0001f
            for (v in s) peak = max(peak, abs(v))
            val norm = if (peak > 0.95f) 0.95f / peak else 1f
            writeWav(f, ShortArray(s.size) { (s[it] * norm * 32767).toInt().coerceIn(-32768, 32767).toShort() }, RATE)
        }
        return f
    }

    fun silence(context: Context, ms: Long): File {
        val f = File(context.cacheDir, "silence_$ms.wav")
        if (!f.exists()) writeWav(f, ShortArray((ms * 22050 / 1000).toInt().coerceAtLeast(1)), 22050)
        return f
    }

    fun writeWav(file: File, samples: ShortArray, rate: Int) {
        DataOutputStream(FileOutputStream(file).buffered()).use { out ->
            val dataLen = samples.size * 2
            fun le32(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF); out.write((v shr 16) and 0xFF); out.write((v shr 24) and 0xFF) }
            fun le16(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF) }
            out.writeBytes("RIFF"); le32(36 + dataLen); out.writeBytes("WAVE")
            out.writeBytes("fmt "); le32(16); le16(1); le16(1); le32(rate); le32(rate * 2); le16(2); le16(16)
            out.writeBytes("data"); le32(dataLen)
            for (s in samples) le16(s.toInt())
        }
    }
}
