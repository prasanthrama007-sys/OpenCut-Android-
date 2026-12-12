package com.opencut.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.opencut.editor.EditorViewModel
import com.opencut.editor.model.AudioTrack
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.Project
import kotlin.math.roundToInt

/**
 * CapCut-style timeline: the playhead stays fixed in the centre and the tracks scroll beneath it.
 * Drag to scrub, pinch to zoom, drag the white handles of the selected clip to trim it.
 */
@Composable
fun Timeline(
    vm: EditorViewModel,
    project: Project,
    positionMs: Long,
    selectedId: String?,
    selectedAudioId: String?,
    dpPerSecond: Float,
    onZoom: (Float) -> Unit,
    onSeek: (Long) -> Unit,
    onAddMedia: () -> Unit,
    onAddAudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val pxPerMs = with(density) { dpPerSecond.dp.toPx() } / 1000f
    val scroll = rememberScrollState()
    val currentSeek = rememberUpdatedState(onSeek)
    val currentPxPerMs = rememberUpdatedState(pxPerMs)
    val currentZoom = rememberUpdatedState(onZoom)

    LaunchedEffect(positionMs, pxPerMs) {
        if (!scroll.isScrollInProgress) scroll.scrollTo((positionMs * pxPerMs).roundToInt())
    }
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.value }.collect { v ->
            if (scroll.isScrollInProgress) currentSeek.value((v / currentPxPerMs.value).toLong())
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .background(Color(0xFF0B0B0D))
            .pointerInput(Unit) {
                // Two-finger pinch zooms the timeline; one finger is left to scrolling.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2) {
                            val zoom = event.calculateZoom()
                            if (zoom != 1f) currentZoom.value(zoom)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        val half = maxWidth / 2
        val total = project.durationMs
        val totalDp = (total / 1000f * dpPerSecond)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            Column(
                Modifier
                    .horizontalScroll(scroll)
                    .padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                // Ruler
                Row(Modifier.height(14.dp)) {
                    Spacer(Modifier.width(half))
                    val seconds = (total / 1000).toInt() + 1
                    val every = when {
                        dpPerSecond >= 30f -> 1
                        dpPerSecond >= 15f -> 2
                        dpPerSecond >= 6f -> 5
                        else -> 10
                    }
                    for (s in 0 until seconds) {
                        Box(Modifier.width(dpPerSecond.dp)) {
                            if (s % every == 0) Text(formatTime(s * 1000L), fontSize = 9.sp, color = Color.Gray, maxLines = 1, softWrap = false)
                        }
                    }
                    Spacer(Modifier.width(half))
                }

                // Video track
                Row(Modifier.height(58.dp), verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(half))
                    project.clips.forEachIndexed { i, c ->
                        ClipBlock(
                            vm = vm,
                            clip = c,
                            widthDp = c.durationMs / 1000f * dpPerSecond,
                            pxPerMs = pxPerMs,
                            selected = c.id == selectedId,
                            onClick = { vm.select(c.id) },
                        )
                        if (i < project.clips.lastIndex) {
                            val nextHas = project.clips[i + 1].transitionIn != "none"
                            Box(Modifier.width(0.dp).fillMaxHeight().zIndex(2f), contentAlignment = Alignment.Center) {
                                Box(
                                    Modifier
                                        .requiredSize(22.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(if (nextHas) Accent else Color.White)
                                        .clickable { vm.editTransition(i + 1) },
                                    contentAlignment = Alignment.Center,
                                ) { Text(if (nextHas) "⧓" else "|", fontSize = 11.sp, color = Color.Black, fontWeight = FontWeight.Bold) }
                            }
                        }
                    }
                    Box(
                        Modifier
                            .padding(start = 10.dp)
                            .width(46.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White)
                            .clickable(onClick = onAddMedia),
                        contentAlignment = Alignment.Center,
                    ) { Text("+", color = Color.Black, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(half))
                }

                // Text / overlay indicator track
                if (project.clips.any { it.texts.isNotEmpty() || it.overlays.isNotEmpty() }) {
                    Row(Modifier.height(18.dp)) {
                        Spacer(Modifier.width(half))
                        project.clips.forEach { c ->
                            Box(
                                Modifier
                                    .width((c.durationMs / 1000f * dpPerSecond).dp)
                                    .fillMaxHeight()
                                    .padding(horizontal = 1.dp)
                            ) {
                                if (c.texts.isNotEmpty() || c.overlays.isNotEmpty()) {
                                    val label = buildString {
                                        if (c.overlays.isNotEmpty()) append("🖼${c.overlays.size} ")
                                        if (c.texts.isNotEmpty()) append("T " + c.texts.joinToString(" · ") { it.text })
                                    }
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(Color(0xFFB98BFF))
                                            .clickable { vm.select(c.id) }
                                            .padding(horizontal = 4.dp),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        Text(label, fontSize = 10.sp, color = Color.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.width(half))
                    }
                }

                // Audio tracks
                project.audio.forEach { t ->
                    AudioLane(
                        vm = vm,
                        track = t,
                        projectMs = total,
                        dpPerSecond = dpPerSecond,
                        pxPerMs = pxPerMs,
                        half = half.value,
                        selected = t.id == selectedAudioId,
                    )
                }
                Row(Modifier.height(26.dp)) {
                    Spacer(Modifier.width(half))
                    Box(
                        Modifier
                            .width(130.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF222226))
                            .clickable(onClick = onAddAudio)
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) { Text("♪  + Add audio", fontSize = 11.sp, color = Color.White, maxLines = 1) }
                    Spacer(Modifier.width((totalDp - 130f).coerceAtLeast(0f).dp + half))
                }
            }
        }

        // Fixed playhead
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .width(2.dp)
                .fillMaxHeight()
                .background(Color.White)
        )
    }
}

@Composable
private fun AudioLane(
    vm: EditorViewModel,
    track: AudioTrack,
    projectMs: Long,
    dpPerSecond: Float,
    pxPerMs: Float,
    half: Float,
    selected: Boolean,
) {
    val end = track.endOnTimeline(projectMs)
    val visibleMs = (end - track.startAtMs).coerceAtLeast(300)
    val color = when (track.kind) {
        "voice" -> Color(0xFF8A4FFF)
        "sfx" -> Color(0xFFDB7B1F)
        "extracted" -> Color(0xFF2F7DD1)
        else -> Color(0xFF1F6F5C)
    }
    val icon = when (track.kind) {
        "voice" -> "🎙"
        "sfx" -> "🔊"
        "extracted" -> "🎞"
        else -> "♪"
    }
    val currentTrack = rememberUpdatedState(track)
    Row(Modifier.height(26.dp)) {
        Spacer(Modifier.width((half + track.startAtMs / 1000f * dpPerSecond).dp))
        Box(
            Modifier
                .width((visibleMs / 1000f * dpPerSecond).dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(6.dp))
                .background(color)
                .then(if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(6.dp)) else Modifier)
                .clickable { vm.selectAudio(track.id) }
                .pointerInput(track.id, pxPerMs) {
                    var acc = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { acc = 0f; vm.pause() },
                        onDragEnd = { vm.commit() },
                        onDragCancel = { vm.commit() },
                    ) { change, dx ->
                        change.consume()
                        acc += dx
                        val deltaMs = (acc / pxPerMs).toLong()
                        if (deltaMs != 0L) {
                            acc -= deltaMs * pxPerMs
                            val t = currentTrack.value
                            vm.updateAudio(t.id, record = false) {
                                it.copy(startAtMs = (it.startAtMs + deltaMs).coerceIn(0L, (projectMs - 100).coerceAtLeast(0L)))
                            }
                        }
                    }
                }
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            // Beat markers
            if (track.beats.isNotEmpty()) {
                val maxMs = visibleMs
                var loop = 0L
                Box(Modifier.fillMaxSize()) {
                    while (loop < maxMs) {
                        for (b in track.beats) {
                            if (b < track.trimStartMs || b >= track.trimEndMs) continue
                            val at = loop + (b - track.trimStartMs)
                            if (at >= maxMs) break
                            Box(
                                Modifier
                                    .offset(x = (at / 1000f * dpPerSecond).dp - 2.dp, y = 18.dp)
                                    .size(4.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFFFE600))
                            )
                        }
                        if (!track.loop) break
                        loop += track.lengthMs
                    }
                }
            }
            Text("$icon ${track.name}", fontSize = 11.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ClipBlock(
    vm: EditorViewModel,
    clip: Clip,
    widthDp: Float,
    pxPerMs: Float,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val currentClip = rememberUpdatedState(clip)
    Box(
        Modifier
            .width(widthDp.dp)
            .fillMaxHeight()
            .padding(horizontal = 1.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
    ) {
        val frames = (widthDp / 56f).toInt().coerceIn(1, 12)
        Row(Modifier.fillMaxSize()) {
            for (i in 0 until frames) {
                val t = if (clip.type == ClipType.IMAGE) 0L else clip.trimStartMs + clip.mediaDurationMs * i / frames
                ClipThumb(clip.uri, clip.type, t, Modifier.weight(1f).fillMaxHeight(), maxSize = 160)
            }
        }
        if (selected) Box(Modifier.fillMaxSize().border(2.dp, Color.White, RoundedCornerShape(6.dp)))
        Row(
            Modifier.align(Alignment.BottomStart).padding(start = if (selected) 14.dp else 3.dp, bottom = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Badge(formatTimePrecise(clip.durationMs))
            if (clip.type == ClipType.VIDEO && (clip.speed != 1f || clip.speedCurve != "none")) {
                Badge(if (clip.speedCurve != "none") "〰" else "${"%.2f".format(clip.speed).trimEnd('0').trimEnd('.')}x")
            }
            if (clip.muted) Badge("🔇")
            if (clip.reversed) Badge("⏪")
            if (clip.filter != "none" || clip.effect != "none") Badge("FX")
            if (clip.motion != "none" || clip.animIn != "none" || clip.animOut != "none") Badge("✦")
        }
        if (selected) {
            // Trim handles
            TrimHandle(Modifier.align(Alignment.CenterStart), onEnd = { vm.commit() }) { dx ->
                val c = currentClip.value
                val dMs = (dx / pxPerMs * (if (c.type == ClipType.VIDEO) c.speed else 1f)).toLong()
                vm.updateClip(c.id, record = false) {
                    if (it.type == ClipType.IMAGE) it.copy(trimStartMs = 0, trimEndMs = (it.mediaDurationMs - dMs).coerceIn(300, 60_000))
                    else it.copy(trimStartMs = (it.trimStartMs + dMs).coerceIn(0, it.trimEndMs - 100), speedCurve = "none")
                }
            }
            TrimHandle(Modifier.align(Alignment.CenterEnd), onEnd = { vm.commit() }) { dx ->
                val c = currentClip.value
                val dMs = (dx / pxPerMs * (if (c.type == ClipType.VIDEO) c.speed else 1f)).toLong()
                vm.updateClip(c.id, record = false) {
                    if (it.type == ClipType.IMAGE) it.copy(trimStartMs = 0, trimEndMs = (it.mediaDurationMs + dMs).coerceIn(300, 60_000))
                    else it.copy(trimEndMs = (it.trimEndMs + dMs).coerceIn(it.trimStartMs + 100, it.sourceDurationMs), speedCurve = "none")
                }
            }
        }
    }
}

@Composable
private fun TrimHandle(modifier: Modifier, onEnd: () -> Unit, onDrag: (Float) -> Unit) {
    val vmDrag = rememberUpdatedState(onDrag)
    val vmEnd = rememberUpdatedState(onEnd)
    Box(
        modifier
            .width(12.dp)
            .fillMaxHeight()
            .background(Color.White)
            .pointerInput(Unit) {
                var acc = 0f
                detectHorizontalDragGestures(
                    onDragStart = { acc = 0f },
                    onDragEnd = { vmEnd.value() },
                    onDragCancel = { vmEnd.value() },
                ) { change, dx ->
                    change.consume()
                    acc += dx
                    if (kotlin.math.abs(acc) >= 2f) {
                        vmDrag.value(acc)
                        acc = 0f
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.width(2.dp).height(18.dp).background(Color.Gray))
    }
}

@Composable
private fun Badge(text: String) {
    Text(
        text,
        fontSize = 9.sp,
        color = Color.White,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0xAA000000))
            .padding(horizontal = 3.dp, vertical = 1.dp),
    )
}
