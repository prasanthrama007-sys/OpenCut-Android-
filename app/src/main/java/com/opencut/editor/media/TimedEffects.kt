package com.opencut.editor.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.SpannableString
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.TextOverlay
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.Segmenter
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.OverlayItem
import com.opencut.editor.model.TextItem
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Converts frame timestamps into "milliseconds since the start of the clip on the timeline".
 * The first frame an effect sees is the first frame of its segment; [offsetMs] is where that segment
 * starts inside the clip (non-zero for later parts of a speed curve).
 */
class ClipClock(private val offsetMs: Long) {
    private var base = Long.MIN_VALUE
    fun localMs(presentationTimeUs: Long): Long {
        if (base == Long.MIN_VALUE) base = presentationTimeUs
        return (presentationTimeUs - base) / 1000 + offsetMs
    }
}

/** Zoom / pan / rotate animation for transitions, clip animations and Ken Burns motion. */
class AnimMatrix(
    private val clip: Clip,
    private val next: Clip?,
    private val clipDurMs: Long,
    offsetMs: Long,
    private val aspect: Float,
) : MatrixTransformation {
    private val clock = ClipClock(offsetMs)
    private val m = Matrix()

    override fun getMatrix(presentationTimeUs: Long): Matrix {
        val x = Anim.xformAt(clip, next, clock.localMs(presentationTimeUs), clipDurMs)
        m.reset()
        if (x.rot != 0f) {
            m.postScale(aspect, 1f)
            m.postRotate(x.rot)
            m.postScale(1f / aspect, 1f)
        }
        m.postScale(x.scale, x.scale)
        m.postTranslate(x.tx, x.ty)
        return m
    }
}

/** Fade to black / white for transitions and fades. Placed after text so text fades too. */
class AnimFade(
    private val clip: Clip,
    private val next: Clip?,
    private val clipDurMs: Long,
    offsetMs: Long,
) : RgbMatrix {
    private val clock = ClipClock(offsetMs)
    private val matrix = FloatArray(16)

    override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray {
        val x = Anim.xformAt(clip, next, clock.localMs(presentationTimeUs), clipDurMs)
        val w = x.white
        val k = (1f - x.dark - w).coerceIn(0f, 1f)
        java.util.Arrays.fill(matrix, 0f)
        matrix[0] = k; matrix[5] = k; matrix[10] = k; matrix[15] = 1f
        matrix[12] = w; matrix[13] = w; matrix[14] = w
        return matrix
    }
}

/** Text layer with start/end time and animation. */
class TimedTextOverlay(
    private val item: TextItem,
    private val outputHeight: Int,
    private val clipDurMs: Long,
    offsetMs: Long,
) : TextOverlay() {
    private val clock = ClipClock(offsetMs)
    private var lastT = 0L

    override fun getText(presentationTimeUs: Long): SpannableString {
        lastT = clock.localMs(presentationTimeUs)
        val f = Anim.textAt(item, lastT, clipDurMs)
        if (f == null || f.text.isEmpty() || f.alpha <= 0.01f) return SpannableString(" ")
        return VideoEffects.spannable(item, f.text, f.alpha, outputHeight)
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val t = clock.localMs(presentationTimeUs)
        val f = Anim.textAt(item, t, clipDurMs)
        val s = f?.scale ?: 1f
        val dy = f?.dy ?: 0f
        return OverlaySettings.Builder()
            .setBackgroundFrameAnchor(item.x.coerceIn(-1f, 1f), (item.y + dy).coerceIn(-1f, 1f))
            .setScale(s, s)
            .setAlphaScale(if (f == null) 0f else 1f)
            .build()
    }
}

/** Chroma key and AI background removal for overlay bitmaps. */
object Keying {

    fun chroma(src: Bitmap, key: Int, strength: Float): Bitmap {
        val b = src.copy(Bitmap.Config.ARGB_8888, true)
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        val kr = Color.red(key) / 255f
        val kg = Color.green(key) / 255f
        val kb = Color.blue(key) / 255f
        val lo = strength.coerceIn(0.05f, 0.9f)
        val hi = lo + 0.12f
        for (i in px.indices) {
            val p = px[i]
            val r = ((p shr 16) and 0xFF) / 255f
            val g = ((p shr 8) and 0xFF) / 255f
            val bl = (p and 0xFF) / 255f
            val d = sqrt((r - kr) * (r - kr) + (g - kg) * (g - kg) + (bl - kb) * (bl - kb))
            val a = when {
                d < lo -> 0f
                d < hi -> (d - lo) / (hi - lo)
                else -> 1f
            }
            if (a < 1f) {
                // Remove green spill on the soft edge.
                val alpha = (a * ((p ushr 24) and 0xFF)).toInt()
                px[i] = (alpha shl 24) or (p and 0x00FFFFFF)
            }
        }
        b.setPixels(px, 0, w, 0, 0, w, h)
        return b
    }

    fun newSegmenter(stream: Boolean): Segmenter {
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(if (stream) SelfieSegmenterOptions.STREAM_MODE else SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .build()
        return Segmentation.getClient(options)
    }

    /** Blocking; call off the main thread. */
    fun removeBackground(src: Bitmap, segmenter: Segmenter): Bitmap {
        val b = src.copy(Bitmap.Config.ARGB_8888, true)
        val mask = Tasks.await(segmenter.process(InputImage.fromBitmap(b, 0)))
        val mw = mask.width
        val mh = mask.height
        val buf: ByteBuffer = mask.buffer
        buf.order(ByteOrder.nativeOrder())
        buf.rewind()
        val conf = FloatArray(mw * mh)
        buf.asFloatBuffer().get(conf)
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        for (y in 0 until h) {
            val my = (y * mh / h).coerceIn(0, mh - 1)
            for (x in 0 until w) {
                val mx = (x * mw / w).coerceIn(0, mw - 1)
                val c = conf[my * mw + mx]
                val a = ((c - 0.3f) / 0.4f).coerceIn(0f, 1f)
                val i = y * w + x
                val p = px[i]
                px[i] = ((a * ((p ushr 24) and 0xFF)).toInt() shl 24) or (p and 0x00FFFFFF)
            }
        }
        b.setPixels(px, 0, w, 0, 0, w, h)
        return b
    }
}

/** Picture-in-picture layer: photo or video drawn over the clip, with optional keying. */
class PipOverlay(
    private val context: Context,
    private val item: OverlayItem,
    private val canvasWidth: Int,
    private val clipDurMs: Long,
    offsetMs: Long,
) : BitmapOverlay() {
    private val clock = ClipClock(offsetMs)
    private var retriever: MediaMetadataRetriever? = null
    private var segmenter: Segmenter? = null
    private var still: Bitmap? = null
    private var last: Bitmap? = null
    private var lastKey = Long.MIN_VALUE
    private val empty: Bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
    private var currentWidth = 1

    private fun process(b: Bitmap): Bitmap {
        var out = b
        if (item.removeBg) {
            val seg = segmenter ?: Keying.newSegmenter(item.type == ClipType.VIDEO).also { segmenter = it }
            out = try { Keying.removeBackground(out, seg) } catch (_: Exception) { out }
        }
        if (item.chroma) out = Keying.chroma(out, item.keyColor, item.keyStrength)
        if (out.config != Bitmap.Config.ARGB_8888) out = out.copy(Bitmap.Config.ARGB_8888, false)
        return out
    }

    private fun loadImage(): Bitmap {
        val src = ImageDecoder.createSource(context.contentResolver, Uri.parse(item.uri))
        val b = ImageDecoder.decodeBitmap(src) { d, info, _ ->
            val s = max(1, max(info.size.width, info.size.height) / 1024)
            d.setTargetSize(info.size.width / s, info.size.height / s)
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.isMutableRequired = true
        }
        return process(b)
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val t = clock.localMs(presentationTimeUs)
        if (!Anim.windowVisible(item.startMs, item.endMs, t, clipDurMs)) return empty
        val bmp: Bitmap = try {
            if (item.type == ClipType.IMAGE) {
                still ?: loadImage().also { still = it }
            } else {
                val dur = item.srcDurationMs.coerceAtLeast(1)
                val frameMs = (t - item.startMs + item.leadMs).coerceAtLeast(0) % dur
                val key = frameMs / 33
                val prev = last
                if (key == lastKey && prev != null) prev else {
                    val r = retriever ?: MediaMetadataRetriever().also {
                        it.setDataSource(context, Uri.parse(item.uri))
                        retriever = it
                    }
                    val f = r.getScaledFrameAtTime(frameMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 720, 720)
                    val p = if (f != null) process(f) else (prev ?: empty)
                    lastKey = key
                    last = p
                    p
                }
            }
        } catch (_: Exception) {
            empty
        }
        currentWidth = bmp.width
        return bmp
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val t = clock.localMs(presentationTimeUs)
        val visible = Anim.windowVisible(item.startMs, item.endMs, t, clipDurMs)
        val expected = when {
            item.srcW <= 0 || item.srcH <= 0 -> 720
            item.type == ClipType.IMAGE -> {
                val s = max(1, max(item.srcW, item.srcH) / 1024)
                item.srcW / s
            }
            item.srcW >= item.srcH -> 720
            else -> 720 * item.srcW / item.srcH
        }
        val w = if (currentWidth > 2) currentWidth else expected
        val s = item.scale * canvasWidth / w.coerceAtLeast(1)
        return OverlaySettings.Builder()
            .setBackgroundFrameAnchor(item.x.coerceIn(-1f, 1f), item.y.coerceIn(-1f, 1f))
            .setScale(s, s)
            .setAlphaScale(if (visible) item.opacity.coerceIn(0f, 1f) else 0f)
            .build()
    }

    override fun release() {
        super.release()
        try { retriever?.release() } catch (_: Exception) {}
        try { segmenter?.close() } catch (_: Exception) {}
    }
}

/** Volume and fade-in / fade-out for one segment of audio. */
class GainProcessor(
    private val gainAt: (Long) -> Float,
    private val offsetMs: Long,
) : BaseAudioProcessor() {
    private var frames = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val fmt = inputAudioFormat
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val out = replaceOutputBuffer(remaining)
        val channels = fmt.channelCount.coerceAtLeast(1)
        val bytesPerFrame = fmt.bytesPerFrame.coerceAtLeast(1)
        val n = remaining / bytesPerFrame
        val rate = fmt.sampleRate.coerceAtLeast(1)
        val isFloat = fmt.encoding == C.ENCODING_PCM_FLOAT
        var g = gainAt(offsetMs + frames * 1000 / rate)
        for (f in 0 until n) {
            if (f % 256 == 0) g = gainAt(offsetMs + (frames + f) * 1000 / rate)
            for (c in 0 until channels) {
                if (isFloat) {
                    out.putFloat(inputBuffer.float * g)
                } else {
                    val v = (inputBuffer.short * g).toInt().coerceIn(-32768, 32767)
                    out.putShort(v.toShort())
                }
            }
        }
        // Copy any trailing partial frame unchanged.
        while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
        frames += n
        out.flip()
    }

    override fun onReset() {
        frames = 0
    }

    companion object {
        fun envelope(volume: Float, fadeInMs: Long, fadeOutMs: Long, totalMs: Long): (Long) -> Float = { t ->
            var g = volume
            if (fadeInMs > 0 && t < fadeInMs) g *= (t.toFloat() / fadeInMs).coerceIn(0f, 1f)
            if (fadeOutMs > 0 && t > totalMs - fadeOutMs) g *= ((totalMs - t).toFloat() / fadeOutMs).coerceIn(0f, 1f)
            g
        }

        fun isFlat(volume: Float, fadeInMs: Long, fadeOutMs: Long) =
            abs(volume - 1f) < 0.001f && fadeInMs <= 0 && fadeOutMs <= 0
    }
}
