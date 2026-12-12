package com.opencut.editor.media

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.MusicTrack
import com.opencut.editor.model.Project

/**
 * Real-time preview of a project: an ExoPlayer playlist of the clips (with per-clip speed, volume
 * and colour/transform effects) and a second player for the background music.
 */
class PreviewController(context: Context) {

    val player: ExoPlayer = ExoPlayer.Builder(context).build()
    private val music: ExoPlayer = ExoPlayer.Builder(context).build().apply {
        repeatMode = Player.REPEAT_MODE_ALL
    }
    private val handler = Handler(Looper.getMainLooper())

    private var clips: List<Clip> = emptyList()
    private var playerClips: List<Clip> = emptyList()
    private var musicTrack: MusicTrack? = null
    private var playlistKey = ""
    private var appliedEffectsKey = ""
    private var musicKey = ""
    private val syncRunnable = Runnable { sync() }

    init {
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                applyPerClip()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                syncMusic(isPlaying)
            }
        })
    }

    fun update(project: Project, immediate: Boolean = false) {
        clips = project.clips
        musicTrack = project.music
        handler.removeCallbacks(syncRunnable)
        if (immediate) sync() else handler.postDelayed(syncRunnable, 150)
    }

    fun clear() {
        handler.removeCallbacks(syncRunnable)
        player.stop()
        player.clearMediaItems()
        music.stop()
        music.clearMediaItems()
        clips = emptyList()
        playerClips = emptyList()
        musicTrack = null
        playlistKey = ""
        musicKey = ""
        appliedEffectsKey = ""
    }

    private fun current(i: Int): Clip {
        val pc = playerClips[i]
        return clips.firstOrNull { it.id == pc.id } ?: pc
    }

    private fun toMediaItem(c: Clip): MediaItem {
        return if (c.type == ClipType.IMAGE) {
            MediaItem.Builder()
                .setUri(c.uri)
                .setMediaId(c.id)
                .setImageDurationMs(c.mediaDurationMs)
                .build()
        } else {
            MediaItem.Builder()
                .setUri(c.uri)
                .setMediaId(c.id)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(c.trimStartMs)
                        .setEndPositionMs(c.trimEndMs)
                        .build()
                )
                .build()
        }
    }

    private fun sync() {
        val key = clips.joinToString(";") { "${it.id}|${it.uri}|${it.trimStartMs}|${it.trimEndMs}" }
        if (key != playlistKey) {
            val global = currentGlobalMs()
            playlistKey = key
            playerClips = clips
            if (clips.isEmpty()) {
                player.stop()
                player.clearMediaItems()
            } else {
                val (idx, local) = locate(global)
                val playing = player.playWhenReady
                player.setMediaItems(clips.map { toMediaItem(it) }, idx, local)
                player.prepare()
                player.playWhenReady = playing
            }
        }
        applyPerClip()

        val m = musicTrack
        val mk = m?.uri ?: ""
        if (mk != musicKey) {
            musicKey = mk
            if (m == null) {
                music.stop()
                music.clearMediaItems()
            } else {
                music.setMediaItem(MediaItem.fromUri(m.uri))
                music.prepare()
            }
        }
        music.volume = (m?.volume ?: 0f).coerceIn(0f, 1f)
        syncMusic(player.isPlaying)
    }

    private fun applyPerClip() {
        if (playerClips.isEmpty()) return
        val idx = player.currentMediaItemIndex
        if (idx < 0 || idx >= playerClips.size) return
        val clip = current(idx)
        player.playbackParameters = PlaybackParameters(clip.effectiveSpeed)
        player.volume = if (clip.muted) 0f else clip.volume.coerceIn(0f, 1f)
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

    /** Maps a timeline position to (playlist index, position inside the clipped item). */
    private fun locate(globalMs: Long): Pair<Int, Long> {
        if (playerClips.isEmpty()) return Pair(0, 0L)
        var start = 0L
        for (i in playerClips.indices) {
            val c = current(i)
            val d = c.durationMs
            if (globalMs < start + d) {
                return Pair(i, ((globalMs - start).coerceAtLeast(0) * c.effectiveSpeed).toLong())
            }
            start += d
        }
        val last = playerClips.lastIndex
        return Pair(last, current(last).mediaDurationMs)
    }

    fun currentGlobalMs(): Long {
        if (playerClips.isEmpty()) return 0L
        val idx = player.currentMediaItemIndex.coerceIn(0, playerClips.lastIndex)
        var start = 0L
        for (i in 0 until idx) start += current(i).durationMs
        val c = current(idx)
        return start + (player.currentPosition.coerceAtLeast(0) / c.effectiveSpeed).toLong()
    }

    fun seekGlobal(ms: Long) {
        if (playerClips.isEmpty()) return
        val (idx, local) = locate(ms.coerceAtLeast(0))
        player.seekTo(idx, local)
        seekMusic(ms)
    }

    private fun seekMusic(globalMs: Long) {
        val m = musicTrack ?: return
        val d = if (music.duration != C.TIME_UNSET && music.duration > 0) music.duration else m.durationMs
        if (d > 0) music.seekTo(globalMs % d)
    }

    private fun syncMusic(isPlaying: Boolean) {
        if (musicTrack == null) return
        if (isPlaying) {
            seekMusic(currentGlobalMs())
            music.play()
        } else {
            music.pause()
        }
    }

    fun play() {
        if (playerClips.isEmpty()) return
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0, 0)
        player.play()
    }

    fun pause() {
        player.pause()
        music.pause()
    }

    fun release() {
        handler.removeCallbacks(syncRunnable)
        player.release()
        music.release()
    }
}
