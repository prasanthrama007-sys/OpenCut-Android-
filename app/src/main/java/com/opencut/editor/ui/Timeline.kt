package com.opencut.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.Project
import kotlin.math.roundToInt

/**
 * CapCut-style timeline: the playhead stays fixed in the centre and the tracks scroll beneath it.
 * Scrolling by hand scrubs the preview.
 */
@Composable
fun Timeline(
    project: Project,
    positionMs: Long,
    selectedId: String?,
    dpPerSecond: Float,
    onSelect: (String?) -> Unit,
    onSeek: (Long) -> Unit,
    onAddMedia: () -> Unit,
    onMusicClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val pxPerMs = with(density) { dpPerSecond.dp.toPx() } / 1000f
    val scroll = rememberScrollState()
    val currentSeek = rememberUpdatedState(onSeek)
    val currentPxPerMs = rememberUpdatedState(pxPerMs)

    // Follow the playhead when not dragging.
    LaunchedEffect(positionMs, pxPerMs) {
        if (!scroll.isScrollInProgress) {
            scroll.scrollTo((positionMs * pxPerMs).roundToInt())
        }
    }
    // Scrub when the user drags the timeline.
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.value }.collect { v ->
            if (scroll.isScrollInProgress) currentSeek.value((v / currentPxPerMs.value).toLong())
        }
    }

    BoxWithConstraints(modifier.fillMaxWidth().background(Color(0xFF0B0B0D))) {
        val half = maxWidth / 2
        Column(
            Modifier
                .fillMaxSize()
                .horizontalScroll(scroll)
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Time ruler
            Row(Modifier.height(14.dp)) {
                Spacer(Modifier.width(half))
                val seconds = (project.durationMs / 1000).toInt() + 1
                for (s in 0 until seconds) {
                    Box(Modifier.width(dpPerSecond.dp)) {
                        if (dpPerSecond >= 30f || s % 2 == 0) {
                            Text(formatTime(s * 1000L), fontSize = 9.sp, color = Color.Gray)
                        }
                    }
                }
                Spacer(Modifier.width(half))
            }

            // Video track
            Row(Modifier.height(60.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(half))
                project.clips.forEach { c ->
                    ClipBlock(
                        clip = c,
                        widthDp = c.durationMs / 1000f * dpPerSecond,
                        selected = c.id == selectedId,
                        onClick = { onSelect(c.id) },
                    )
                }
                Box(
                    Modifier
                        .padding(start = 8.dp)
                        .width(48.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White)
                        .clickable(onClick = onAddMedia),
                    contentAlignment = Alignment.Center,
                ) { Text("+", color = Color.Black, fontSize = 26.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(half))
            }

            // Text indicator track
            if (project.clips.any { it.texts.isNotEmpty() }) {
                Row(Modifier.height(18.dp)) {
                    Spacer(Modifier.width(half))
                    project.clips.forEach { c ->
                        Box(Modifier.width((c.durationMs / 1000f * dpPerSecond).dp).fillMaxHeight().padding(horizontal = 1.dp)) {
                            if (c.texts.isNotEmpty()) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFFB98BFF))
                                        .clickable { onSelect(c.id) }
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Text(
                                        "T " + c.texts.joinToString(" · ") { it.text },
                                        fontSize = 10.sp,
                                        color = Color.Black,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.width(half))
                }
            }

            // Music track
            Row(Modifier.height(26.dp)) {
                Spacer(Modifier.width(half))
                val music = project.music
                val w = if (music != null) (project.durationMs / 1000f * dpPerSecond).coerceAtLeast(80f) else 130f
                Box(
                    Modifier
                        .width(w.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (music != null) Color(0xFF1F6F5C) else Color(0xFF222226))
                        .clickable(onClick = onMusicClick)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        if (music != null) "♪ ${music.name}" else "♪  + Add audio",
                        fontSize = 11.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(half))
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
private fun ClipBlock(clip: Clip, widthDp: Float, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .width(widthDp.dp)
            .fillMaxHeight()
            .padding(horizontal = 1.dp)
            .clip(RoundedCornerShape(6.dp))
            .then(if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(6.dp)) else Modifier)
            .clickable(onClick = onClick),
    ) {
        // Film-strip of thumbnails
        val frames = (widthDp / 56f).toInt().coerceIn(1, 12)
        Row(Modifier.fillMaxSize()) {
            for (i in 0 until frames) {
                val t = if (clip.type == ClipType.IMAGE) 0L
                else clip.trimStartMs + clip.mediaDurationMs * i / frames
                ClipThumb(clip.uri, clip.type, t, Modifier.weight(1f).fillMaxHeight(), maxSize = 160)
            }
        }
        if (selected) Box(Modifier.fillMaxSize().border(2.dp, Accent, RoundedCornerShape(6.dp)))
        Row(
            Modifier.align(Alignment.BottomStart).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Badge(formatTimePrecise(clip.durationMs))
            if (clip.type == ClipType.VIDEO && clip.speed != 1f) Badge("${"%.2f".format(clip.speed).trimEnd('0').trimEnd('.')}x")
            if (clip.muted) Badge("🔇")
            if (clip.filter != "none") Badge("FX")
        }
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
