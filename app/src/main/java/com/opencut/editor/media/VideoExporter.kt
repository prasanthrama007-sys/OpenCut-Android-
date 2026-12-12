package com.opencut.editor.media

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.google.common.collect.ImmutableList
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.MusicTrack
import com.opencut.editor.model.Project
import java.io.File

/** Renders a project to an H.264/AAC MP4 with Media3 Transformer and saves it to Movies/OpenCut. */
class VideoExporter(private val context: Context) {

    private var transformer: Transformer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var progressRunnable: Runnable? = null

    val isRunning: Boolean get() = transformer != null

    fun start(
        project: Project,
        shortSide: Int,
        onProgress: (Int) -> Unit,
        onDone: (Uri) -> Unit,
        onFail: (String) -> Unit,
    ) {
        cancel()
        if (project.clips.isEmpty()) {
            onFail("Add at least one clip before exporting")
            return
        }
        val size = project.aspect.outputSize(shortSide)
        val outFile = File(context.cacheDir, "export_${System.currentTimeMillis()}.mp4")
        val composition = try {
            buildComposition(project, size.first, size.second)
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
                        saveToGallery(outFile, project.name)
                    } catch (e: Exception) {
                        null
                    }
                    outFile.delete()
                    handler.post {
                        if (uri != null) onDone(uri) else onFail("Video rendered but could not be saved to the gallery")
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
                val reason = exportException.errorCodeName
                onFail("Export failed ($reason). Try a lower resolution.\n${exportException.message ?: ""}")
            }
        }

        val t = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(listener)
            .build()
        transformer = t
        try {
            t.start(composition, outFile.absolutePath)
        } catch (e: Exception) {
            transformer = null
            onFail(e.message ?: "Export could not start")
            return
        }

        val holder = ProgressHolder()
        val r = object : Runnable {
            override fun run() {
                val tr = transformer ?: return
                if (tr.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    onProgress(holder.progress)
                }
                handler.postDelayed(this, 250)
            }
        }
        progressRunnable = r
        handler.post(r)
    }

    fun cancel() {
        stopProgress()
        transformer?.cancel()
        transformer = null
    }

    private fun stopProgress() {
        progressRunnable?.let { handler.removeCallbacks(it) }
        progressRunnable = null
    }

    private fun volumeProcessor(volume: Float): AudioProcessor {
        val p = ChannelMixingAudioProcessor()
        p.putChannelMixingMatrix(ChannelMixingMatrix.create(1, 1).scaleBy(volume))
        p.putChannelMixingMatrix(ChannelMixingMatrix.create(2, 2).scaleBy(volume))
        return p
    }

    private fun clipToEditedItem(clip: Clip, width: Int, height: Int): EditedMediaItem {
        val mediaItem = if (clip.type == ClipType.IMAGE) {
            MediaItem.Builder()
                .setUri(clip.uri)
                .setImageDurationMs(clip.mediaDurationMs)
                .build()
        } else {
            MediaItem.Builder()
                .setUri(clip.uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.trimStartMs)
                        .setEndPositionMs(clip.trimEndMs)
                        .build()
                )
                .build()
        }

        val video = ArrayList<Effect>()
        if (clip.type == ClipType.VIDEO && clip.speed != 1f) video.add(SpeedChangeEffect(clip.speed))
        video.addAll(VideoEffects.colorEffects(clip))
        video.addAll(VideoEffects.transformEffects(clip))
        video.add(
            Presentation.createForWidthAndHeight(
                width,
                height,
                if (clip.fill) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT,
            )
        )
        if (clip.texts.isNotEmpty()) {
            val overlays: List<TextureOverlay> = clip.texts.map { VideoEffects.textOverlay(it, height) }
            video.add(OverlayEffect(ImmutableList.copyOf(overlays)))
        }

        val audio = ArrayList<AudioProcessor>()
        if (clip.type == ClipType.VIDEO && clip.speed != 1f) {
            val sonic = SonicAudioProcessor()
            sonic.setSpeed(clip.speed)
            audio.add(sonic)
        }
        if (clip.type == ClipType.VIDEO && !clip.muted && clip.volume != 1f) audio.add(volumeProcessor(clip.volume))

        val builder = EditedMediaItem.Builder(mediaItem).setEffects(Effects(audio, video))
        if (clip.type == ClipType.IMAGE) {
            builder.setDurationUs(clip.mediaDurationMs * 1000)
            builder.setFrameRate(30)
        } else if (clip.muted) {
            builder.setRemoveAudio(true)
        }
        return builder.build()
    }

    private fun musicItem(m: MusicTrack): EditedMediaItem {
        val audio = ArrayList<AudioProcessor>()
        if (m.volume != 1f) audio.add(volumeProcessor(m.volume))
        return EditedMediaItem.Builder(MediaItem.fromUri(m.uri))
            .setRemoveVideo(true)
            .setEffects(Effects(audio, emptyList()))
            .build()
    }

    private fun buildComposition(project: Project, width: Int, height: Int): Composition {
        val items = project.clips.map { clipToEditedItem(it, width, height) }
        val sequences = ArrayList<EditedMediaItemSequence>()
        sequences.add(EditedMediaItemSequence(items, false))
        project.music?.let { sequences.add(EditedMediaItemSequence(listOf(musicItem(it)), true)) }
        return Composition.Builder(sequences)
            .experimentalSetForceAudioTrack(true)
            .build()
    }

    private fun saveToGallery(file: File, projectName: String): Uri {
        val resolver = context.contentResolver
        val safe = projectName.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifEmpty { "OpenCut" }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "${safe}_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/OpenCut")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: throw IllegalStateException("insert failed")
        resolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { it.copyTo(out) }
        } ?: throw IllegalStateException("open failed")
        values.clear()
        values.put(MediaStore.Video.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }
}
