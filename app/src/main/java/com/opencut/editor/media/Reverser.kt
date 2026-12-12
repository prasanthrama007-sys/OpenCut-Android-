package com.opencut.editor.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import com.opencut.editor.model.Clip
import java.io.File
import java.io.OutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Renders a clip backwards into a new silent MP4 file. */
object Reverser {

    /** Blocking. Returns a file:// uri and the new duration, or null on failure. */
    fun reverse(context: Context, clip: Clip, onProgress: (Int) -> Unit): Pair<String, Long>? {
        val r = MediaMetadataRetriever()
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        try {
            r.setDataSource(context, Uri.parse(clip.uri))
            val frameCount = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull() ?: return null
            val srcDur = clip.sourceDurationMs.coerceAtLeast(1)
            val fps = (frameCount * 1000f / srcDur).coerceIn(1f, 120f)
            val first = (clip.trimStartMs * fps / 1000).toInt().coerceIn(0, frameCount - 1)
            val last = ((clip.trimEndMs * fps / 1000).toInt() - 1).coerceIn(first, frameCount - 1)
            val vw = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 1280
            val vh = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 720
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val dispW = if (rot == 90 || rot == 270) vh else vw
            val dispH = if (rot == 90 || rot == 270) vw else vh
            val scale = min(1f, 1280f / max(dispW, dispH))
            val outW = ((dispW * scale).roundToInt()) and 1.inv()
            val outH = ((dispH * scale).roundToInt()) and 1.inv()
            val outFps = fps.roundToInt().coerceIn(15, 60)
            val frameDurUs = 1_000_000L / outFps

            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, outW, outH).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, (outW * outH * outFps * 0.15f).toInt())
                setInteger(MediaFormat.KEY_FRAME_RATE, outFps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            val enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            encoder = enc
            enc.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = enc.createInputSurface()
            enc.start()
            val dir = File(context.filesDir, "reversed").apply { mkdirs() }
            val outFile = File(dir, "reverse_${System.currentTimeMillis()}.mp4")
            val mux = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mux
            val info = MediaCodec.BufferInfo()
            var track = -1
            var started = false
            var written = 0L
            var posted = 0L

            fun drain(endOfStream: Boolean) {
                var tries = 0
                while (true) {
                    val idx = enc.dequeueOutputBuffer(info, if (endOfStream) 10_000 else 0)
                    if (idx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        if (!endOfStream || ++tries > 300) return
                    } else if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        track = mux.addTrack(enc.outputFormat)
                        mux.start()
                        started = true
                    } else if (idx >= 0) {
                        val buf = enc.getOutputBuffer(idx)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (buf != null && info.size > 0 && started) {
                            info.presentationTimeUs = written * frameDurUs
                            written++
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            mux.writeSampleData(track, buf, info)
                        }
                        enc.releaseOutputBuffer(idx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }

            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            val total = (last - first + 1).coerceAtLeast(1)
            var idx = last
            while (idx >= first) {
                val start = max(first, idx - 3)
                val frames: List<Bitmap> = r.getFramesAtIndex(start, idx - start + 1)
                for (k in frames.indices.reversed()) {
                    val bmp = frames[k]
                    // Some devices return unrotated frames; rotate them to the display orientation.
                    val needsRotate = rot != 0 && ((bmp.width > bmp.height) != (dispW > dispH)) && dispW != dispH
                    val canvas: Canvas = surface.lockHardwareCanvas()
                    canvas.drawColor(Color.BLACK)
                    val m = Matrix()
                    m.postTranslate(-bmp.width / 2f, -bmp.height / 2f)
                    if (needsRotate) m.postRotate(rot.toFloat())
                    val rw = if (needsRotate) bmp.height else bmp.width
                    val rh = if (needsRotate) bmp.width else bmp.height
                    m.postScale(outW.toFloat() / rw, outH.toFloat() / rh)
                    m.postTranslate(outW / 2f, outH / 2f)
                    canvas.drawBitmap(bmp, m, paint)
                    surface.unlockCanvasAndPost(canvas)
                    bmp.recycle()
                    posted++
                    drain(false)
                    var guard = 0
                    while (posted - written > 4 && guard++ < 50) {
                        Thread.sleep(5)
                        drain(false)
                    }
                }
                onProgress(((last - start + 1) * 100 / total).coerceIn(0, 99))
                idx = start - 1
            }
            enc.signalEndOfInputStream()
            drain(true)
            if (!started || written == 0L) return null
            mux.stop()
            onProgress(100)
            return Pair(android.net.Uri.fromFile(outFile).toString(), written * frameDurUs / 1000)
        } catch (_: Exception) {
            return null
        } finally {
            try { encoder?.stop() } catch (_: Exception) {}
            try { encoder?.release() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
            try { r.release() } catch (_: Exception) {}
        }
    }
}

/** Minimal animated-GIF encoder (fixed 252-colour palette + LZW). */
class GifEncoder(private val out: OutputStream, private val width: Int, private val height: Int, private val delayCs: Int) {

    private val palette = ByteArray(256 * 3)

    init {
        var i = 0
        for (r in 0 until 6) for (g in 0 until 7) for (b in 0 until 6) {
            palette[i * 3] = (r * 255 / 5).toByte()
            palette[i * 3 + 1] = (g * 255 / 6).toByte()
            palette[i * 3 + 2] = (b * 255 / 5).toByte()
            i++
        }
        out.write("GIF89a".toByteArray())
        le16(width); le16(height)
        out.write(0xF7); out.write(0); out.write(0)
        out.write(palette)
        // Loop forever.
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B))
        out.write("NETSCAPE2.0".toByteArray())
        out.write(byteArrayOf(3, 1, 0, 0, 0))
    }

    private fun le16(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF) }

    fun addFrame(bmp: Bitmap) {
        val px = IntArray(width * height)
        bmp.getPixels(px, 0, width, 0, 0, width, height)
        val idx = ByteArray(px.size)
        // Ordered dithering (Bayer 4x4) towards the fixed palette.
        val bayer = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)
        for (y in 0 until height) for (x in 0 until width) {
            val p = px[y * width + x]
            val d = (bayer[(y and 3) * 4 + (x and 3)] - 7.5f) * 2.5f
            val r = (((p shr 16) and 0xFF) + d).coerceIn(0f, 255f)
            val g = (((p shr 8) and 0xFF) + d).coerceIn(0f, 255f)
            val b = ((p and 0xFF) + d).coerceIn(0f, 255f)
            val ri = (r * 5 / 255 + 0.5f).toInt()
            val gi = (g * 6 / 255 + 0.5f).toInt()
            val bi = (b * 5 / 255 + 0.5f).toInt()
            idx[y * width + x] = (ri * 42 + gi * 6 + bi).toByte()
        }
        // Graphic control extension
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 4, 0))
        le16(delayCs)
        out.write(0); out.write(0)
        // Image descriptor
        out.write(0x2C)
        le16(0); le16(0); le16(width); le16(height)
        out.write(0)
        Lzw(out).encode(idx)
    }

    fun finish() {
        out.write(0x3B)
        out.flush()
    }

    /** GIF LZW compressor (variable code size, 8-bit symbols). */
    private class Lzw(private val out: OutputStream) {
        private val block = ByteArray(256)
        private var blockLen = 0
        private var acc = 0
        private var bits = 0
        private var nBits = 9
        private var maxCode = (1 shl 9) - 1
        private var freeEnt = 258
        private var clearFlag = false
        private val clear = 256
        private val eoi = 257

        private fun charOut(c: Int) {
            block[blockLen++] = c.toByte()
            if (blockLen >= 254) flushBlock()
        }

        private fun flushBlock() {
            if (blockLen > 0) {
                out.write(blockLen)
                out.write(block, 0, blockLen)
                blockLen = 0
            }
        }

        private fun output(code: Int) {
            acc = acc or (code shl bits)
            bits += nBits
            while (bits >= 8) {
                charOut(acc and 0xFF)
                acc = acc ushr 8
                bits -= 8
            }
            if (freeEnt > maxCode || clearFlag) {
                if (clearFlag) {
                    nBits = 9
                    maxCode = (1 shl nBits) - 1
                    clearFlag = false
                } else {
                    nBits++
                    maxCode = if (nBits == 12) 4096 else (1 shl nBits) - 1
                }
            }
            if (code == eoi) {
                while (bits > 0) {
                    charOut(acc and 0xFF)
                    acc = acc ushr 8
                    bits -= 8
                }
                flushBlock()
            }
        }

        fun encode(data: ByteArray) {
            out.write(8)
            val table = HashMap<Int, Int>(8192)
            output(clear)
            var ent = data[0].toInt() and 0xFF
            for (i in 1 until data.size) {
                val c = data[i].toInt() and 0xFF
                val key = (ent shl 8) or c
                val code = table[key]
                if (code != null) {
                    ent = code
                    continue
                }
                output(ent)
                ent = c
                if (freeEnt < 4096) {
                    table[key] = freeEnt++
                } else {
                    table.clear()
                    freeEnt = 258
                    clearFlag = true
                    output(clear)
                }
            }
            output(ent)
            output(eoi)
            out.write(0)
        }
    }
}
