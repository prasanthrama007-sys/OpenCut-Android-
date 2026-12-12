package com.opencut.editor.media

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.opencut.editor.model.AudioTrack
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.Project
import kotlin.math.abs

/**
 * Real-time preview: an ExoPlayer playlist of clip segments (per-segment speed, per-clip volume and
 * colour/shader effects) plus one player per audio track, kept in sync with the timeline.
 */
class PreviewController(private val context: Context) {

    val player: ExoPlayer = ExoPlayer.Builder(context).build()
    private val handler = Handler(Looper.getMainLooper())

    private class PlayItem(
        val clipId: String,
        val type: ClipType,
        val uri: String,
        val trimStart: Long,
        val trimEnd: Long,
        val speed: Float,
    ) {
        val durationMs: Long get() = ((trimEnd - trimStart) / speed).toLong()
    }

    private var project: Project? = null
    private var items: List<PlayItem> = emptyList()
    private var playlistKey = ""
    private var appliedEffectsKey = ""
    private val audioPlayers = HashMap<String, ExoPlayer>()
    private val audioUris = HashMap<String, String>()
    private val syncRunnable = Runnable { sync() }
    var muted = false

    init {
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                applyPerItem()
            }
        })
    }

    fun update(p: Project, immediate: Boolean = false) {
        project = p
        handler.removeCallbacks(syncRunnable)
        if (immediate) sync() else handler.postDelayed(syncRunnable, 150)
    }

    fun clear() {
        handler.removeCallbacks(syncRunnable)
        player.stop()
        player.clearMediaItems()
        audioPlayers.values.forEach { it.release() }
        audioPlayers.clear()
        audioUris.clear()
        project = null
        items = emptyList()
        playlistKey = ""
        appliedEffectsKey = ""
    }

    private fun clipById(id: String): Clip? = project?.clips?.firstOrNull { it.id == id }

    private fun toMediaItem(it: PlayItem): MediaItem =
        if (it.type == ClipType.IMAGE) {
            MediaItem.Builder().setUri(it.uri).setImageDurationMs(it.trimEnd - it.trimStart).build()
        } else {
            MediaItem.Builder()
                .setUri(it.uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(it.trimStart)
                        .setEndPositionMs(it.trimEnd)
                        .build()
                )
                .build()
        }

    private fun sync() {
        val p = project ?: return
        val newItems = p.clips.flatMap { c ->
            c.segments().map { s -> PlayItem(c.id, c.type, c.uri, s.trimStartMs, s.trimEndMs, s.speed) }
        }
        val key = newItems.joinToString(";") { "${it.clipId}|${it.uri}|${it.trimStart}|${it.trimEnd}|${it.speed}" }
        if (key != playlistKey) {
            val global = currentGlobalMs()
            playlistKey = key
            items = newItems
            if (items.isEmpty()) {
                player.stop()
                player.clearMediaItems()
            } else {
                val (idx, local) = locate(global)
                val playing = player.playWhenReady
                player.setMediaItems(items.map { toMediaItem(it) }, idx, local)
                player.prepare()
                player.playWhenReady = playing
            }
        }
        applyPerItem()
        syncAudioPlayers(p.audio)
    }

    private fun syncAudioPlayers(tracks: List<AudioTrack>) {
        val ids = tracks.map { it.id }.toSet()
        val gone = audioPlayers.keys.filter { it !in ids }
        gone.forEach { id ->
            audioPlayers.remove(id)?.release()
            audioUris.remove(id)
        }
        for (t in tracks) {
            val existing = audioPlayers[t.id]
            if (existing == null || audioUris[t.id] != t.uri) {
                existing?.release()
                val ap = ExoPlayer.Builder(context).build()
                ap.setMediaItem(MediaItem.fromUri(t.uri))
                ap.prepare()
                audioPlayers[t.id] = ap
                audioUris[t.id] = t.uri
            }
        }
    }

    private fun applyPerItem() {
        if (items.isEmpty()) return
        val idx = player.currentMediaItemIndex
        if (idx < 0 || idx >= items.size) return
        val item = items[idx]
        val clip = clipById(item.clipId) ?: return
        player.playbackParameters = PlaybackParameters(if (item.type == ClipType.VIDEO) item.speed else 1f)
        val key = clip.effectsKey
        if (key != appliedEffectsKey) {
            appliedEffectsKey = key
            val pos = player.currentPosition
            val playing = player.playWhenReady
            try {
                player.stop()
                player.setVideoEffects(VideoEffects.previewEffects(clip))
                player.prepare()
                player.seekTo(idx, pos)
                player.playWhenReady = playing
            } catch (_: Exception) {
                // Effects preview not supported on this device; export still applies them.
            }
        }
    }

    private fun locate(globalMs: Long): Pair<Int, Long> {
        if (items.isEmpty()) return Pair(0, 0L)
        var start = 0L
        for (i in items.indices) {
            val d = items[i].durationMs
            if (globalMs < start + d) {
                return Pair(i, ((globalMs - start).coerceAtLeast(0) * items[i].speed).toLong())
            }
            start += d
        }
        val last = items.lastIndex
        return Pair(last, items[last].trimEnd - items[last].trimStart)
    }

    fun currentGlobalMs(): Long {
        if (items.isEmpty()) return 0L
        val idx = player.currentMediaItemIndex.coerceIn(0, items.lastIndex)
        var start = 0L
        for (i in 0 until idx) start += items[i].durationMs
        return start + (player.currentPosition.coerceAtLeast(0) / items[idx].speed).toLong()
    }

    fun seekGlobal(ms: Long) {
        if (items.isEmpty()) return
        val (idx, local) = locate(ms.coerceAtLeast(0))
        player.seekTo(idx, local)
        tick(ms, force = true)
    }

    /** Called ~25×/s: clip volume envelopes and audio-track sync. */
    fun tick(globalMs: Long = currentGlobalMs(), force: Boolean = false) {
        val p = project ?: return
        val playing = player.isPlaying || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)
        val pos = p.locate(globalMs)
        if (pos != null) {
            val clip = p.clips[pos.index]
            val g = Anim.clipGain(clip, pos.localMs, clip.durationMs)
            player.volume = if (muted) 0f else g.coerceIn(0f, 1f)
        }
        val total = p.durationMs
        for (t in p.audio) {
            val ap = audioPlayers[t.id] ?: continue
            val rel = globalMs - t.startAtMs
            val active = rel >= 0 && globalMs < total && (t.loop || rel < t.lengthMs)
            if (active && (playing || force)) {
                val target = t.trimStartMs + (rel % t.lengthMs)
                val drift = abs(ap.currentPosition - target)
                if (force || (ap.playbackState == Player.STATE_READY && drift > 350) || ap.playbackState == Player.STATE_ENDED) {
                    ap.seekTo(target)
                }
                var g = t.volume
                val end = t.endOnTimeline(total) - t.startAtMs
                if (t.fadeInMs > 0 && rel < t.fadeInMs) g *= rel.toFloat() / t.fadeInMs
                if (t.fadeOutMs > 0 && rel > end - t.fadeOutMs) g *= ((end - rel).toFloat() / t.fadeOutMs).coerceIn(0f, 1f)
                ap.volume = if (muted) 0f else g.coerceIn(0f, 1f)
                if (playing && !ap.playWhenReady) ap.play()
                if (!playing && ap.playWhenReady) ap.pause()
            } else if (ap.playWhenReady) {
                ap.pause()
            }
        }
    }

    fun play() {
        if (items.isEmpty()) return
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0, 0)
        player.play()
    }

    fun pause() {
        player.pause()
        audioPlayers.values.forEach { it.pause() }
    }

    fun release() {
        handler.removeCallbacks(syncRunnable)
        player.release()
        audioPlayers.values.forEach { it.release() }
        audioPlayers.clear()
    }
}
