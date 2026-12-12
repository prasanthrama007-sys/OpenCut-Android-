package com.opencut.editor.media

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.GaussianBlurWithFrameOverlaid
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.common.collect.ImmutableList
import com.opencut.editor.model.AudioTrack
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.Project
import java.io.File
import kotlin.math.min

enum class ExportFormat { VIDEO, GIF, AUDIO }

data class ExportOptions(
    val shortSide: Int = 1080,
    val fps: Int = 0,
    val quality: Int = 1,
    val format: ExportFormat = ExportFormat.VIDEO,
)

/** Renders a project with Media3 Transformer and saves it to the gallery. */
class VideoExporter(private val context: Context) {

    private var transformer: Transformer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var progressRunnable: Runnable? = null
    @Volatile private var cancelled = false

    fun start(
        project: Project,
        options: ExportOptions,
        onProgress: (Int) -> Unit,
        onDone: (Uri) -> Unit,
        onFail: (String) -> Unit,
    ) {
        cancel()
        cancelled = false
        if (project.clips.isEmpty()) {
            onFail("Add at least one clip before exporting")
            return
        }
        val shortSide = if (options.format == ExportFormat.GIF) min(options.shortSide, 720) else options.shortSide
        val size = project.aspect.outputSize(shortSide)
        val audioOnly = options.format == ExportFormat.AUDIO
        val outFile = File(context.cacheDir, "export_${System.currentTimeMillis()}." + if (audioOnly) "m4a" else "mp4")
        val composition = try {
            buildComposition(project, size.first, size.second, options, audioOnly)
        } catch (e: Exception) {
            onFail(e.message ?: "Could not prepare export")
            return
        }

        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                stopProgress()
                transformer = null
                Thread {
                    val uri = try {
                        when (options.format) {
                            ExportFormat.VIDEO -> saveToGallery(outFile, project.name, "video")
                            ExportFormat.AUDIO -> saveToGallery(outFile, project.name, "audio")
                            ExportFormat.GIF -> {
                                val gif = makeGif(outFile, size.first, size.second) { p -> handler.post { onProgress(80 + p / 5) } }
                                saveToGallery(gif, project.name, "gif").also { gif.delete() }
                            }
                        }
                    } catch (e: Exception) {
                        null
                    }
                    outFile.delete()
                    handler.post {
                        if (uri != null) onDone(uri) else onFail("Rendered, but the file could not be saved")
                    }
                }.start()
            }

            override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException,
            ) {
                stopProgress()
                transformer = null
                outFile.delete()
                onFail("Export failed (${exportException.errorCodeName}). Try a lower resolution or frame rate.\n${exportException.message ?: ""}")
            }
        }

        val builder = Transformer.Builder(context)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(listener)
        if (!audioOnly) {
            builder.setVideoMimeType(MimeTypes.VIDEO_H264)
            val fps = if (options.fps > 0) options.fps else 30
            val bpp = when (options.quality) { 0 -> 0.06f; 2 -> 0.18f; else -> 0.1f }
            val bitrate = (size.first.toLong() * size.second * fps * bpp).toLong().coerceIn(500_000L, 80_000_000L).toInt()
            builder.setEncoderFactory(
                DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
                    .build()
            )
        }
        val t = builder.build()
        transformer = t
        try {
            t.start(composition, outFile.absolutePath)
        } catch (e: Exception) {
            transformer = null
            onFail(e.message ?: "Export could not start")
            return
        }

        val holder = ProgressHolder()
        val gifScale = if (options.format == ExportFormat.GIF) 80 else 100
        val r = object : Runnable {
            override fun run() {
                val tr = transformer ?: return
                if (tr.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(holder.progress * gifScale / 100)
                }
                handler.postDelayed(this, 250)
            }
        }
        progressRunnable = r
        handler.post(r)
    }

    fun cancel() {
        cancelled = true
        stopProgress()
        transformer?.cancel()
        transformer = null
    }

    private fun stopProgress() {
        progressRunnable?.let { handler.removeCallbacks(it) }
        progressRunnable = null
    }

    // ------------------------------------------------------------------ composition

    private fun mediaItemFor(clip: Clip, start: Long, end: Long): MediaItem =
        if (clip.type == ClipType.IMAGE) {
            MediaItem.Builder().setUri(clip.uri).setImageDurationMs(end - start).build()
        } else {
            MediaItem.Builder()
                .setUri(clip.uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start).setEndPositionMs(end).build()
                )
                .build()
        }

    private fun canvasEffects(project: Project, clip: Clip, w: Int, h: Int): List<Effect> {
        val useBlur = project.background == "blur" && !clip.fill && clip.srcW > 0 && clip.srcH > 0
        if (!useBlur) {
            return listOf(
                Presentation.createForWidthAndHeight(
                    w, h,
                    if (clip.fill) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT,
                )
            )
        }
        val swap = clip.rotation == 90 || clip.rotation == 270
        val sw = (if (swap) clip.srcH else clip.srcW).toFloat()
        val sh = (if (swap) clip.srcW else clip.srcH).toFloat()
        val fit = min(w / sw, h / sh)
        val sx = (sw * fit / w).coerceIn(0.05f, 1f)
        val sy = (sh * fit / h).coerceIn(0.05f, 1f)
        val sigma = (6f + project.blur * 34f) * (min(w, h) / 1080f).coerceAtLeast(0.3f)
        return listOf(
            Presentation.createForWidthAndHeight(w, h, Presentation.LAYOUT_STRETCH_TO_FIT),
            GaussianBlurWithFrameOverlaid(sigma, sx, sy),
        )
    }

    private fun clipItems(
        project: Project,
        index: Int,
        w: Int,
        h: Int,
        options: ExportOptions,
        audioOnly: Boolean,
    ): List<EditedMediaItem> {
        val clip = project.clips[index]
        val next = project.clips.getOrNull(index + 1)
        val dur = clip.durationMs
        val segments = clip.segments()
        val items = ArrayList<EditedMediaItem>()
        var offset = 0L
        for (seg in segments) {
            val audio = ArrayList<AudioProcessor>()
            val video = ArrayList<Effect>()
            if (audioOnly && clip.type == ClipType.IMAGE) {
                // Images have no sound: keep the timing with silence.
                val silence = SoundFx.silence(context, seg.durationMs)
                items.add(EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(silence))).setRemoveVideo(true).build())
                offset += seg.durationMs
                continue
            }
            if (clip.type == ClipType.VIDEO && seg.speed != 1f) {
                video.add(SpeedChangeEffect(seg.speed))
                val sonic = SonicAudioProcessor()
                sonic.setSpeed(seg.speed)
                audio.add(sonic)
            }
            if (clip.type == ClipType.VIDEO && !clip.muted && !GainProcessor.isFlat(clip.volume, clip.fadeInMs, clip.fadeOutMs)) {
                audio.add(GainProcessor(GainProcessor.envelope(clip.volume, clip.fadeInMs, clip.fadeOutMs, dur), offset))
            }
            if (!audioOnly) {
                video.addAll(VideoEffects.chromaEffects(clip))
                video.addAll(VideoEffects.colorEffects(clip))
                video.addAll(VideoEffects.transformEffects(clip))
                video.addAll(canvasEffects(project, clip, w, h))
                video.addAll(VideoEffects.shaderEffects(clip))
                val animated = Anim.hasAnimation(clip, next)
                if (animated) video.add(AnimMatrix(clip, next, dur, offset, w.toFloat() / h))
                val overlays = ArrayList<TextureOverlay>()
                clip.overlays.forEach { overlays.add(PipOverlay(context, it, w, dur, offset)) }
                clip.texts.forEach { overlays.add(TimedTextOverlay(it, h, dur, offset)) }
                if (overlays.isNotEmpty()) video.add(OverlayEffect(ImmutableList.copyOf(overlays)))
                if (animated) video.add(AnimFade(clip, next, dur, offset))
                if (options.fps in 1..59) video.add(FrameDropEffect.createDefaultFrameDropEffect(options.fps.toFloat()))
            }
            val b = EditedMediaItem.Builder(mediaItemFor(clip, seg.trimStartMs, seg.trimEndMs))
                .setEffects(Effects(audio, video))
            if (clip.type == ClipType.IMAGE) {
                b.setDurationUs(seg.mediaMs * 1000)
                b.setFrameRate(30)
            } else {
                if (clip.muted) b.setRemoveAudio(true)
                if (audioOnly) b.setRemoveVideo(true)
            }
            items.add(b.build())
            offset += seg.durationMs
        }
        return items
    }

    private fun audioSequence(track: AudioTrack, projectMs: Long): EditedMediaItemSequence? {
        val start = track.startAtMs.coerceAtLeast(0)
        if (start >= projectMs) return null
        val items = ArrayList<EditedMediaItem>()
        if (start > 0) {
            items.add(EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(SoundFx.silence(context, start)))).build())
        }
        val available = projectMs - start
        val end = if (track.loop) available else min(track.lengthMs, available)
        var placed = 0L
        while (placed < end) {
            val len = min(track.lengthMs, end - placed)
            if (len < 50) break
            val partOffset = placed
            val item = MediaItem.Builder()
                .setUri(track.uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(track.trimStartMs)
                        .setEndPositionMs(track.trimStartMs + len)
                        .build()
                )
                .build()
            val processors = ArrayList<AudioProcessor>()
            processors.add(GainProcessor(GainProcessor.envelope(track.volume, track.fadeInMs, track.fadeOutMs, end), partOffset))
            items.add(
                EditedMediaItem.Builder(item)
                    .setRemoveVideo(true)
                    .setEffects(Effects(processors, emptyList()))
                    .build()
            )
            placed += len
            if (!track.loop) break
        }
        if (items.isEmpty() || (start > 0 && items.size == 1)) return null
        return EditedMediaItemSequence(items, false)
    }

    private fun buildComposition(source: Project, w: Int, h: Int, options: ExportOptions, audioOnly: Boolean): Composition {
        val project = source.withLayersInClips()
        val items = ArrayList<EditedMediaItem>()
        for (i in project.clips.indices) items.addAll(clipItems(project, i, w, h, options, audioOnly))
        val sequences = ArrayList<EditedMediaItemSequence>()
        sequences.add(EditedMediaItemSequence(items, false))
        val total = project.durationMs
        for (t in project.audio) audioSequence(t, total)?.let { sequences.add(it) }
        val b = Composition.Builder(sequences)
        if (!audioOnly) b.experimentalSetForceAudioTrack(true)
        return b.build()
    }

    // ------------------------------------------------------------------ GIF

    private fun makeGif(video: File, w: Int, h: Int, onProgress: (Int) -> Unit): File {
        val scale = min(1f, 480f / maxOf(w, h))
        val gw = (w * scale).toInt().coerceAtLeast(2)
        val gh = (h * scale).toInt().coerceAtLeast(2)
        val out = File(context.cacheDir, "export_${System.currentTimeMillis()}.gif")
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(video.absolutePath)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val step = 100L
            out.outputStream().buffered().use { os ->
                val enc = GifEncoder(os, gw, gh, (step / 10).toInt())
                var t = 0L
                while (t < dur && !cancelled) {
                    val f = r.getScaledFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST, gw, gh)
                    if (f != null) {
                        val scaled = if (f.width == gw && f.height == gh) f else Bitmap.createScaledBitmap(f, gw, gh, true)
                        enc.addFrame(scaled)
                    }
                    t += step
                    onProgress((t * 100 / dur.coerceAtLeast(1)).toInt().coerceIn(0, 100))
                }
                enc.finish()
            }
        } finally {
            try { r.release() } catch (_: Exception) {}
        }
        return out
    }

    // ------------------------------------------------------------------ saving

    private fun saveToGallery(file: File, projectName: String, kind: String): Uri {
        val resolver = context.contentResolver
        val safe = projectName.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifEmpty { "OpenCut" }
        val stamp = System.currentTimeMillis()
        val values = ContentValues()
        val collection: Uri
        when (kind) {
            "audio" -> {
                values.put(MediaStore.Audio.Media.DISPLAY_NAME, "${safe}_$stamp.m4a")
                values.put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                values.put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/OpenCut")
                values.put(MediaStore.Audio.Media.IS_PENDING, 1)
                collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            "gif" -> {
                values.put(MediaStore.Images.Media.DISPLAY_NAME, "${safe}_$stamp.gif")
                values.put(MediaStore.Images.Media.MIME_TYPE, "image/gif")
                values.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/OpenCut")
                values.put(MediaStore.Images.Media.IS_PENDING, 1)
                collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            else -> {
                values.put(MediaStore.Video.Media.DISPLAY_NAME, "${safe}_$stamp.mp4")
                values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                values.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/OpenCut")
                values.put(MediaStore.Video.Media.IS_PENDING, 1)
                collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
        }
        val uri = resolver.insert(collection, values) ?: throw IllegalStateException("insert failed")
        resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
            ?: throw IllegalStateException("open failed")
        val done = ContentValues()
        done.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, done, null, null)
        return uri
    }

    companion object {
        fun mimeFor(format: ExportFormat) = when (format) {
            ExportFormat.VIDEO -> "video/mp4"
            ExportFormat.AUDIO -> "audio/mp4"
            ExportFormat.GIF -> "image/gif"
        }
    }
}
