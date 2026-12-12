@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.opencut.editor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opencut.editor.EditorViewModel
import com.opencut.editor.Panel
import com.opencut.editor.media.VideoEffects
import com.opencut.editor.model.Aspect
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.Project

private val sliderColors
    @Composable get() = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Accent)

@Composable
fun ToolButton(icon: String, label: String, enabled: Boolean = true, highlighted: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier
            .width(62.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(icon, fontSize = 20.sp, color = if (enabled) Color.White else Color.DarkGray)
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            fontSize = 11.sp,
            maxLines = 1,
            color = when {
                !enabled -> Color.DarkGray
                highlighted -> Accent
                else -> Color(0xFFDDDDDD)
            },
        )
    }
}

@Composable
fun Toolbar(
    vm: EditorViewModel,
    project: Project,
    selected: Clip?,
    onAddMedia: () -> Unit,
    onAddAudio: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color(0xFF121214))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        if (selected == null) {
            ToolButton("✂️", "Split", enabled = project.clips.isNotEmpty()) { vm.split() }
            ToolButton("➕", "Media", onClick = onAddMedia)
            ToolButton("🎵", "Audio") { if (project.music == null) onAddAudio() else vm.openPanel(Panel.AUDIO) }
            ToolButton("T", "Text", enabled = project.clips.isNotEmpty()) {
                vm.addText()
                vm.openPanel(Panel.TEXT)
            }
            ToolButton("😀", "Stickers", enabled = project.clips.isNotEmpty()) {
                vm.ensureSelection()
                vm.openPanel(Panel.STICKERS)
            }
            ToolButton("🎨", "Filters", enabled = project.clips.isNotEmpty()) {
                vm.ensureSelection()
                vm.openPanel(Panel.FILTERS)
            }
            ToolButton("☀️", "Adjust", enabled = project.clips.isNotEmpty()) {
                vm.ensureSelection()
                vm.openPanel(Panel.ADJUST)
            }
            ToolButton("⬛", "Canvas") { vm.openPanel(Panel.CANVAS) }
            ToolButton("❄️", "Freeze", enabled = project.clips.isNotEmpty()) { vm.freezeFrame() }
        } else {
            val isVideo = selected.type == ClipType.VIDEO
            ToolButton("✂️", "Split") { vm.split() }
            ToolButton("↔️", if (isVideo) "Trim" else "Duration") { vm.openPanel(Panel.TRIM) }
            ToolButton("⏩", "Speed", enabled = isVideo) { vm.openPanel(Panel.SPEED) }
            ToolButton("🔊", "Volume", enabled = isVideo) { vm.openPanel(Panel.VOLUME) }
            ToolButton("🎨", "Filters", highlighted = selected.filter != "none") { vm.openPanel(Panel.FILTERS) }
            ToolButton("☀️", "Adjust") { vm.openPanel(Panel.ADJUST) }
            ToolButton("T", "Text", highlighted = selected.texts.isNotEmpty()) { vm.openPanel(Panel.TEXT) }
            ToolButton("😀", "Stickers") { vm.openPanel(Panel.STICKERS) }
            ToolButton("🔄", "Rotate") { vm.rotateSelected() }
            ToolButton("⇋", "Mirror", highlighted = selected.flipH) {
                vm.updateClip(selected.id) { it.copy(flipH = !it.flipH) }
            }
            ToolButton("⇵", "Flip", highlighted = selected.flipV) {
                vm.updateClip(selected.id) { it.copy(flipV = !it.flipV) }
            }
            ToolButton("⛶", if (selected.fill) "Fill" else "Fit", highlighted = selected.fill) {
                vm.updateClip(selected.id) { it.copy(fill = !it.fill) }
            }
            ToolButton("❄️", "Freeze", enabled = isVideo) { vm.freezeFrame() }
            ToolButton("⧉", "Duplicate") { vm.duplicateSelected() }
            ToolButton("◀", "Move") { vm.moveSelected(-1) }
            ToolButton("▶", "Move") { vm.moveSelected(1) }
            ToolButton("🗑", "Delete") { vm.deleteSelected() }
        }
    }
}

@Composable
private fun PanelFrame(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Panel2)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("✓ Done", color = Accent) }
        }
        content()
    }
}

@Composable
fun PanelHost(vm: EditorViewModel, panel: Panel, project: Project, selected: Clip?, onPickAudio: () -> Unit) {
    val close = { vm.closePanel() }
    when (panel) {
        Panel.CANVAS -> PanelFrame("Canvas", close) { CanvasPanel(vm, project) }
        Panel.AUDIO -> PanelFrame("Audio", close) { AudioPanel(vm, project, onPickAudio) }
        else -> {
            if (selected == null) return
            when (panel) {
                Panel.TRIM -> PanelFrame(if (selected.type == ClipType.VIDEO) "Trim" else "Duration", close) { TrimPanel(vm, selected) }
                Panel.SPEED -> PanelFrame("Speed", close) { SpeedPanel(vm, selected) }
                Panel.VOLUME -> PanelFrame("Volume", close) { VolumePanel(vm, selected) }
                Panel.FILTERS -> PanelFrame("Filters", close) { FiltersPanel(vm, selected) }
                Panel.ADJUST -> PanelFrame("Adjust", close) { AdjustPanel(vm, selected) }
                Panel.TEXT -> PanelFrame("Text", close) { TextPanel(vm, selected) }
                Panel.STICKERS -> PanelFrame("Stickers", close) { StickersPanel(vm) }
                else -> {}
            }
        }
    }
}

@Composable
private fun TrimPanel(vm: EditorViewModel, clip: Clip) {
    if (clip.type == ClipType.VIDEO) {
        Text(
            "Start ${formatTimePrecise(clip.trimStartMs)}   End ${formatTimePrecise(clip.trimEndMs)}   Length ${formatTimePrecise(clip.mediaDurationMs)}",
            fontSize = 12.sp,
            color = Color.LightGray,
        )
        RangeSlider(
            value = clip.trimStartMs.toFloat()..clip.trimEndMs.toFloat(),
            onValueChange = { r ->
                val start = r.start.toLong()
                val end = r.endInclusive.toLong().coerceAtLeast(start + 100).coerceAtMost(clip.sourceDurationMs)
                vm.updateClip(clip.id, record = false) { it.copy(trimStartMs = start.coerceAtMost(end - 100), trimEndMs = end) }
            },
            onValueChangeFinished = { vm.commit() },
            valueRange = 0f..clip.sourceDurationMs.toFloat(),
            colors = sliderColors,
        )
    } else {
        Text("Show this photo for ${"%.1f".format(clip.mediaDurationMs / 1000f)} s", fontSize = 12.sp, color = Color.LightGray)
        Slider(
            value = clip.mediaDurationMs.toFloat(),
            onValueChange = { v ->
                vm.updateClip(clip.id, record = false) { it.copy(trimStartMs = 0, trimEndMs = (v / 100).toLong() * 100) }
            },
            onValueChangeFinished = { vm.commit() },
            valueRange = 500f..15000f,
            colors = sliderColors,
        )
    }
}

@Composable
private fun SpeedPanel(vm: EditorViewModel, clip: Clip) {
    Text("${"%.2f".format(clip.speed)}x  ·  new length ${formatTimePrecise(clip.durationMs)}", fontSize = 12.sp, color = Color.LightGray)
    Slider(
        value = clip.speed,
        onValueChange = { v -> vm.updateClip(clip.id, record = false) { it.copy(speed = (v * 20).toInt() / 20f) } },
        onValueChangeFinished = { vm.commit() },
        valueRange = 0.25f..4f,
        colors = sliderColors,
    )
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 3f, 4f).forEach { s ->
            FilterChip(
                selected = clip.speed == s,
                onClick = { vm.updateClip(clip.id) { it.copy(speed = s) } },
                label = { Text("${s}x") },
                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent, selectedLabelColor = Color.Black),
            )
        }
    }
}

@Composable
private fun VolumePanel(vm: EditorViewModel, clip: Clip) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Mute clip", modifier = Modifier.weight(1f))
        Switch(checked = clip.muted, onCheckedChange = { m -> vm.updateClip(clip.id) { it.copy(muted = m) } })
    }
    Text("Volume ${(clip.volume * 100).toInt()}%", fontSize = 12.sp, color = Color.LightGray)
    Slider(
        value = clip.volume,
        enabled = !clip.muted,
        onValueChange = { v -> vm.updateClip(clip.id, record = false) { it.copy(volume = (v * 20).toInt() / 20f) } },
        onValueChangeFinished = { vm.commit() },
        valueRange = 0f..2f,
        colors = sliderColors,
    )
    Text("Above 100% boosts the exported video (preview is capped at 100%).", fontSize = 11.sp, color = Color.Gray)
}

@Composable
private fun FiltersPanel(vm: EditorViewModel, clip: Clip) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        VideoEffects.filters.forEach { f ->
            val sel = clip.filter == f.id
            Column(
                Modifier
                    .width(64.dp)
                    .clickable { vm.updateClip(clip.id) { it.copy(filter = f.id) } },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .then(if (sel) Modifier.border(2.dp, Accent, RoundedCornerShape(8.dp)) else Modifier),
                ) {
                    ClipThumb(clip.uri, clip.type, clip.trimStartMs, Modifier.fillMaxSize(), maxSize = 160)
                    if (f.id != "none") {
                        Box(Modifier.fillMaxSize().background(filterTint(f.id)))
                    }
                }
                Text(f.name, fontSize = 11.sp, color = if (sel) Accent else Color.White)
            }
        }
    }
    TextButton(onClick = { vm.updateAllClips { it.copy(filter = clip.filter) }; vm.toast("Filter applied to all clips") }) {
        Text("Apply to all clips", color = Accent)
    }
}

/** Rough tint so filter swatches look different from each other. */
private fun filterTint(id: String): Color = when (id) {
    "vivid", "pop" -> Color(0x22FF2D95)
    "warm", "golden" -> Color(0x33FF9A00)
    "cool", "teal" -> Color(0x3300A3FF)
    "film", "vintage", "sepia" -> Color(0x44A0703A)
    "fade" -> Color(0x55FFFFFF)
    "dramatic" -> Color(0x55000000)
    "mono", "noir" -> Color(0x88808080)
    "invert" -> Color(0x66FFFFFF)
    else -> Color.Transparent
}

@Composable
private fun AdjustSlider(label: String, value: Float, onChange: (Float) -> Unit, onDone: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, modifier = Modifier.width(78.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            onValueChangeFinished = onDone,
            valueRange = -1f..1f,
            colors = sliderColors,
            modifier = Modifier.weight(1f),
        )
        Text("${(value * 100).toInt()}", fontSize = 11.sp, modifier = Modifier.width(34.dp), color = Color.LightGray)
    }
}

@Composable
private fun AdjustPanel(vm: EditorViewModel, clip: Clip) {
    AdjustSlider("Brightness", clip.brightness, { v -> vm.updateClip(clip.id, false) { it.copy(brightness = v) } }, { vm.commit() })
    AdjustSlider("Contrast", clip.contrast, { v -> vm.updateClip(clip.id, false) { it.copy(contrast = v) } }, { vm.commit() })
    AdjustSlider("Saturation", clip.saturation, { v -> vm.updateClip(clip.id, false) { it.copy(saturation = v) } }, { vm.commit() })
    Row {
        TextButton(onClick = { vm.updateClip(clip.id) { it.copy(brightness = 0f, contrast = 0f, saturation = 0f) } }) {
            Text("Reset", color = Color.LightGray)
        }
        TextButton(onClick = {
            vm.updateAllClips { it.copy(brightness = clip.brightness, contrast = clip.contrast, saturation = clip.saturation) }
            vm.toast("Adjustments applied to all clips")
        }) { Text("Apply to all clips", color = Accent) }
    }
}

private val textColors = listOf(
    0xFFFFFFFF, 0xFF000000, 0xFFFFE600, 0xFFFF4D8D, 0xFF00E5D4, 0xFF4D7CFF, 0xFFFF7A00, 0xFF7CFF4D, 0xFFB98BFF,
).map { it.toInt() }

@Composable
private fun TextPanel(vm: EditorViewModel, clip: Clip) {
    val editingId by vm.editingTextId.collectAsState()
    val editing = clip.texts.firstOrNull { it.id == editingId }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = { vm.addText() },
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
            ) { Text("+ Add text") }
            clip.texts.forEach { t ->
                FilterChip(
                    selected = t.id == editingId,
                    onClick = { vm.startEditingText(t.id) },
                    label = { Text(t.text.take(14), maxLines = 1) },
                )
            }
        }
        if (editing == null) {
            Text(
                if (clip.texts.isEmpty()) "Add a text layer to this clip. Drag it on the preview to move it."
                else "Tap a text layer above to edit it. Drag text on the preview to move it.",
                fontSize = 12.sp,
                color = Color.Gray,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            OutlinedTextField(
                value = editing.text,
                onValueChange = { v -> vm.updateText(clip.id, editing.id, record = false) { it.copy(text = v) } },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { vm.commit() }),
                label = { Text("Text") },
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                textColors.forEach { c ->
                    Box(
                        Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(c))
                            .border(if (editing.color == c) 3.dp else 1.dp, if (editing.color == c) Accent else Color.Gray, CircleShape)
                            .clickable { vm.updateText(clip.id, editing.id) { it.copy(color = c) } },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Size", fontSize = 12.sp, modifier = Modifier.width(40.dp))
                Slider(
                    value = editing.size,
                    onValueChange = { v -> vm.updateText(clip.id, editing.id, record = false) { it.copy(size = v) } },
                    onValueChangeFinished = { vm.commit() },
                    valueRange = 0.02f..0.2f,
                    colors = sliderColors,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                FilterChip(
                    selected = editing.bold,
                    onClick = { vm.updateText(clip.id, editing.id) { it.copy(bold = !it.bold) } },
                    label = { Text("Bold") },
                )
                FilterChip(
                    selected = editing.background,
                    onClick = { vm.updateText(clip.id, editing.id) { it.copy(background = !it.background) } },
                    label = { Text("Background") },
                )
                OutlinedButton(onClick = { vm.updateText(clip.id, editing.id) { it.copy(x = 0f, y = 0f) } }) { Text("Center") }
                OutlinedButton(onClick = { vm.updateText(clip.id, editing.id) { it.copy(x = 0f, y = -0.75f) } }) { Text("Caption") }
                OutlinedButton(onClick = { vm.textToAllClips(clip.id, editing.id) }) { Text("All clips") }
                OutlinedButton(onClick = { vm.deleteText(clip.id, editing.id) }) { Text("Delete", color = AccentPink) }
            }
        }
    }
}

private val stickers = listOf(
    "😀", "😂", "🤣", "😍", "🥰", "😎", "🤩", "🥳", "😭", "😱", "🤔", "🙄", "😴", "🤯", "😡", "👍",
    "👏", "🙌", "🙏", "💪", "👀", "✌️", "🤙", "👋", "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "💔",
    "🔥", "✨", "⭐", "🌟", "💥", "💯", "🎉", "🎊", "🎁", "🎂", "🎵", "🎶", "📸", "🎬", "🏆", "⚡",
    "☀️", "🌙", "🌈", "☁️", "❄️", "🌸", "🌹", "🍕", "🍔", "☕", "🚀", "✈️", "🏖️", "📍", "➡️", "⬆️",
)

@Composable
private fun StickersPanel(vm: EditorViewModel) {
    Column(Modifier.height(150.dp).verticalScroll(rememberScrollState())) {
        stickers.chunked(8).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { e ->
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { vm.addSticker(e) },
                        contentAlignment = Alignment.Center,
                    ) { Text(e, fontSize = 24.sp) }
                }
            }
        }
    }
    Text("Stickers can be dragged on the preview. Remove them from the Text panel.", fontSize = 11.sp, color = Color.Gray)
}

@Composable
private fun CanvasPanel(vm: EditorViewModel, project: Project) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Aspect.entries.forEach { a ->
            val sel = project.aspect == a
            Column(
                Modifier.clickable { vm.setAspect(a) }.padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val scale = 36f / maxOf(a.w, a.h)
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size((a.w * scale).dp, (a.h * scale).dp)
                            .border(2.dp, if (sel) Accent else Color.Gray, RoundedCornerShape(3.dp)),
                    )
                }
                Text(a.label, fontSize = 11.sp, color = if (sel) Accent else Color.White)
            }
        }
    }
    Row {
        TextButton(onClick = { vm.updateAllClips { it.copy(fill = false) } }) { Text("Fit all clips", color = Accent) }
        TextButton(onClick = { vm.updateAllClips { it.copy(fill = true) } }) { Text("Fill all clips", color = Accent) }
    }
}

@Composable
private fun AudioPanel(vm: EditorViewModel, project: Project, onPickAudio: () -> Unit) {
    val m = project.music
    if (m == null) {
        Text("Add a song or sound effect from your phone. It plays under the whole video and loops if shorter.", fontSize = 12.sp, color = Color.Gray)
        Button(
            onClick = onPickAudio,
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
        ) { Text("Choose audio file") }
    } else {
        Text("♪ ${m.name}  (${formatTime(m.durationMs)})", fontSize = 13.sp, maxLines = 1)
        Text("Music volume ${(m.volume * 100).toInt()}%", fontSize = 12.sp, color = Color.LightGray)
        Slider(
            value = m.volume,
            onValueChange = { v -> vm.updateMusic(record = false) { it.copy(volume = (v * 20).toInt() / 20f) } },
            onValueChangeFinished = { vm.commit() },
            valueRange = 0f..1f,
            colors = sliderColors,
        )
        Row {
            TextButton(onClick = onPickAudio) { Text("Replace", color = Accent) }
            TextButton(onClick = { vm.updateAllClips { it.copy(muted = true) }; vm.toast("Original sound muted on all clips") }) {
                Text("Mute original", color = Accent)
            }
            TextButton(onClick = { vm.removeMusic() }) { Text("Remove", color = AccentPink) }
        }
    }
}
