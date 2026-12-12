package com.opencut.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.opencut.editor.EditorViewModel
import com.opencut.editor.Panel
import com.opencut.editor.model.AudioTrack
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.Project
import kotlin.math.abs
import kotlin.math.roundToInt

/** Packs time ranges into as few rows as possible (greedy). */
private fun <T> packRows(items: List<T>, start: (T) -> Long, end: (T) -> Long): List<List<T>> {
    val rows = ArrayList<ArrayList<T>>()
    val rowEnds = ArrayList<Long>()
    for (it in items.sortedBy(start)) {
        val s = start(it)
        val i = rowEnds.indexOfFirst { e -> e <= s }
        if (i >= 0) {
            rows[i].add(it)
            rowEnds[i] = end(it)
        } else {
            rows.add(arrayListOf(it))
            rowEnds.add(end(it))
        }
    }
    return rows
}

/**
 * CapCut-style timeline: the playhead stays fixed in the centre and the tracks scroll beneath it.
 * Overlay tracks, the main video track, then free tracks for text/stickers and audio. Every layer can be
 * dragged to move it and (when selected) its edges dragged to change its length; "+" rows add a new layer
 * at the playhead.
 */
@Composable
fun Timeline(
    vm: EditorViewModel,
    project: Project,
    positionMs: Long,
    selectedId: String?,
    selectedAudioId: String?,
    selectedTextId: String?,
    selectedOverlayId: String?,
    dpPerSecond: Float,
    onZoom: (Float) -> Unit,
    onSeek: (Long) -> Unit,
    actions: PanelActions,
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
        val totalDp = total / 1000f * dpPerSecond
        val playheadDp = positionMs / 1000f * dpPerSecond
        val laneWidth = half * 2 + totalDp.dp + 60.dp
        fun dpOf(ms: Long): Dp = (ms / 1000f * dpPerSecond).dp

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(
                Modifier.horizontalScroll(scroll).padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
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

                // Overlay tracks (above the video, like CapCut)
                val ovRows = packRows(project.overlays, { it.startMs }, { if (it.endMs < 0) total else it.endMs })
                ovRows.forEach { row ->
                    Box(Modifier.height(30.dp).width(laneWidth)) {
                        row.forEach { o ->
                            val end = if (o.endMs < 0) total else o.endMs
                            LayerBlock(
                                startDp = half + dpOf(o.startMs),
                                widthDp = dpOf(end - o.startMs),
                                pxPerMs = pxPerMs,
                                color = Color(0xFFE0A030),
                                label = (if (o.type == ClipType.VIDEO) "🎞 " else "🖼 ") +
                                    (if (o.chroma) "Green screen" else if (o.removeBg) "Cut-out" else "Overlay"),
                                selected = o.id == selectedOverlayId,
                                thumbUri = o.uri,
                                thumbType = o.type,
                                onTap = { vm.selectOverlay(o.id) },
                                onMove = { ds, de -> vm.moveOverlayOnTimeline(o.id, ds, de) },
                                onEnd = { vm.commit() },
                            )
                        }
                    }
                }

                // Main video track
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
                            .clickable(onClick = actions.addMedia),
                        contentAlignment = Alignment.Center,
                    ) { Text("+", color = Color.Black, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
                    Spacer(Modifier.width(half))
                }

                // Text / sticker / caption tracks
                val textRows = packRows(project.texts, { it.startMs }, { if (it.endMs < 0) total else it.endMs })
                textRows.forEach { row ->
                    Box(Modifier.height(26.dp).width(laneWidth)) {
                        row.forEach { t ->
                            val end = if (t.endMs < 0) total else t.endMs
                            val color = when (t.kind) {
                                "sticker" -> Color(0xFFFF8FB8)
                                "caption" -> Color(0xFF7FD3FF)
                                else -> Color(0xFFB98BFF)
                            }
                            LayerBlock(
                                startDp = half + dpOf(t.startMs),
                                widthDp = dpOf(end - t.startMs),
                                pxPerMs = pxPerMs,
                                color = color,
                                label = (if (t.kind == "text") "T " else "") + t.text,
                                selected = t.id == selectedTextId,
                                onTap = { vm.selectText(t.id) },
                                onMove = { ds, de -> vm.moveTextOnTimeline(t.id, ds, de) },
                                onEnd = { vm.commit() },
                            )
                        }
                    }
                }

                // Audio tracks
                project.audio.forEach { t ->
                    val end = t.endOnTimeline(total)
                    Box(Modifier.height(28.dp).width(laneWidth)) {
                        LayerBlock(
                            startDp = half + dpOf(t.startAtMs),
                            widthDp = dpOf((end - t.startAtMs).coerceAtLeast(300)),
                            pxPerMs = pxPerMs,
                            color = audioColor(t),
                            label = audioIcon(t) + " " + t.name + if (t.loop) "  ⟲" else "",
                            selected = t.id == selectedAudioId,
                            onTap = { vm.selectAudio(t.id) },
                            onMove = { ds, de -> moveAudio(vm, t, ds, de, total) },
                            onEnd = { vm.commit() },
                        ) { BeatMarkers(t, end - t.startAtMs, dpPerSecond) }
                    }
                }

                // Add rows: the "+" button sits under the playhead so new layers start right there.
                val at = half + playheadDp.dp
                AddRow(at, laneWidth, "🖼  Overlay", Color(0xFF3A2E14), actions.addOverlay)
                AddRow(at, laneWidth, "T  Text", Color(0xFF2B2140)) { vm.addText() }
                AddRow(at, laneWidth, "😀  Sticker", Color(0xFF3A1E2A)) { vm.openPanel(Panel.STICKERS) }
                AddRow(at, laneWidth, "♪  Audio", Color(0xFF14302A)) { vm.openPanel(Panel.AUDIO) }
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

private fun moveAudio(vm: EditorViewModel, t: AudioTrack, ds: Long, de: Long, total: Long) {
    vm.updateAudio(t.id, record = false) { a ->
        if (ds == de) {
            a.copy(startAtMs = (a.startAtMs + ds).coerceIn(0L, (total - 100).coerceAtLeast(0L)))
        } else if (ds != 0L) {
            // Left edge: trim the start of the sound and keep the rest in place.
            val d = ds.coerceIn(-a.trimStartMs, maxOf(-a.trimStartMs, a.lengthMs - 200)).coerceAtLeast(-a.startAtMs)
            a.copy(trimStartMs = a.trimStartMs + d, startAtMs = a.startAtMs + d)
        } else {
            // Right edge: trim the end (turns looping off).
            val visible = a.endOnTimeline(total) - a.startAtMs
            val newLen = (visible + de).coerceIn(200L, (a.sourceDurationMs - a.trimStartMs).coerceAtLeast(200L))
            a.copy(loop = false, trimEndMs = a.trimStartMs + newLen)
        }
    }
}

private fun audioColor(t: AudioTrack) = when (t.kind) {
    "voice" -> Color(0xFF8A4FFF)
    "sfx" -> Color(0xFFDB7B1F)
    "extracted" -> Color(0xFF2F7DD1)
    else -> Color(0xFF1F9F80)
}

private fun audioIcon(t: AudioTrack) = when (t.kind) {
    "voice" -> "🎙"
    "sfx" -> "🔊"
    "extracted" -> "🎞"
    else -> "♪"
}

@Composable
private fun BeatMarkers(track: AudioTrack, visibleMs: Long, dpPerSecond: Float) {
    if (track.beats.isEmpty()) return
    Box(Modifier.fillMaxSize()) {
        var loop = 0L
        while (loop < visibleMs) {
            for (b in track.beats) {
                if (b < track.trimStartMs || b >= track.trimEndMs) continue
                val at = loop + (b - track.trimStartMs)
                if (at >= visibleMs) break
                Box(
                    Modifier
                        .offset(x = (at / 1000f * dpPerSecond).dp - 2.dp, y = 22.dp)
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

@Composable
private fun AddRow(atDp: Dp, totalWidth: Dp, label: String, color: Color, onClick: () -> Unit) {
    Box(Modifier.height(24.dp).width(totalWidth)) {
        Box(
            Modifier
                .offset(x = atDp + 4.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(color)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) { Text("+ $label", fontSize = 11.sp, color = Color.White, maxLines = 1) }
    }
}

/**
 * A movable, resizable block on a free track. [onMove] gets (deltaStartMs, deltaEndMs): equal values move
 * the whole block, otherwise one edge is being dragged.
 */
@Composable
private fun LayerBlock(
    startDp: Dp,
    widthDp: Dp,
    pxPerMs: Float,
    color: Color,
    label: String,
    selected: Boolean,
    onTap: () -> Unit,
    onMove: (Long, Long) -> Unit,
    onEnd: () -> Unit,
    thumbUri: String? = null,
    thumbType: ClipType = ClipType.IMAGE,
    extra: @Composable () -> Unit = {},
) {
    val move = rememberUpdatedState(onMove)
    val end = rememberUpdatedState(onEnd)
    val tap = rememberUpdatedState(onTap)
    val ppm = rememberUpdatedState(pxPerMs)
    fun dragModifier(kind: Int): Modifier = Modifier.pointerInput(kind) {
        var acc = 0f
        detectHorizontalDragGestures(
            onDragStart = { acc = 0f; tap.value() },
            onDragEnd = { end.value() },
            onDragCancel = { end.value() },
        ) { change, dx ->
            change.consume()
            acc += dx
            val d = (acc / ppm.value).toLong()
            if (abs(d) >= 10) {
                acc -= d * ppm.value
                when (kind) {
                    0 -> move.value(d, d)
                    1 -> move.value(d, 0L)
                    else -> move.value(0L, d)
                }
            }
        }
    }
    Box(
        Modifier
            .offset(x = startDp)
            .width(widthDp.coerceAtLeast(16.dp))
            .fillMaxHeight()
            .clip(RoundedCornerShape(6.dp))
            .background(color)
            .then(if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(6.dp)) else Modifier)
            .clickable { tap.value() }
            .then(dragModifier(0)),
    ) {
        extra()
        Row(
            Modifier.fillMaxSize().padding(horizontal = if (selected) 12.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (thumbUri != null) {
                ClipThumb(thumbUri, thumbType, 0, Modifier.size(22.dp).clip(RoundedCornerShape(3.dp)), maxSize = 96)
                Spacer(Modifier.width(4.dp))
            }
            Text(label, fontSize = 11.sp, color = Color.Black, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
        }
        if (selected) {
            Box(Modifier.align(Alignment.CenterStart).width(10.dp).fillMaxHeight().background(Color.White).then(dragModifier(1)))
            Box(Modifier.align(Alignment.CenterEnd).width(10.dp).fillMaxHeight().background(Color.White).then(dragModifier(2)))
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
    var dragging by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val swapPx = with(density) { 48.dp.toPx() }
    Box(
        Modifier
            .width(widthDp.dp)
            .fillMaxHeight()
            .padding(horizontal = 1.dp)
            .zIndex(if (dragging) 3f else 0f)
            .graphicsLayer {
                if (dragging) {
                    scaleY = 1.08f
                    alpha = 0.85f
                }
            }
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .pointerInput(clip.id) {
                // Long-press and drag sideways to reorder clips.
                var acc = 0f
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        acc = 0f
                        dragging = true
                        vm.pause()
                        if (vm.selectedClipId.value != currentClip.value.id) vm.select(currentClip.value.id)
                    },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                ) { change, drag ->
                    change.consume()
                    acc += drag.x
                    if (acc > swapPx) {
                        vm.moveSelected(1)
                        acc = 0f
                    }
                    if (acc < -swapPx) {
                        vm.moveSelected(-1)
                        acc = 0f
                    }
                }
            },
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
            if (clip.chroma) Badge("🟩")
            if (clip.filter != "none" || clip.effect != "none") Badge("FX")
            if (clip.motion != "none" || clip.animIn != "none" || clip.animOut != "none") Badge("✦")
        }
        if (selected) {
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
                    if (abs(acc) >= 2f) {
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
