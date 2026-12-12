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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.opencut.editor.EditorViewModel
import com.opencut.editor.Panel
import com.opencut.editor.media.Anim
import com.opencut.editor.media.Captions
import com.opencut.editor.media.Preset
import com.opencut.editor.media.ShaderFx
import com.opencut.editor.media.SoundFx
import com.opencut.editor.media.VideoEffects
import com.opencut.editor.model.Aspect
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.Project
import com.opencut.editor.model.SpeedCurves
import com.opencut.editor.model.Templates
import com.opencut.editor.model.TextItem

private val sliderColors
    @Composable get() = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Accent)

private val chipColors
    @Composable get() = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent, selectedLabelColor = Color.Black)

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
        Text(icon, fontSize = 20.sp, color = if (enabled) Color.White else Color.DarkGray, maxLines = 1)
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

class PanelActions(
    val addMedia: () -> Unit,
    val addAudio: (String) -> Unit,
    val addOverlay: () -> Unit,
    val record: () -> Unit,
    /** Opens the colour picker on a frame; the callback receives the picked ARGB colour. */
    val pickColor: (uri: String, type: ClipType, timeMs: Long, onPicked: (Int) -> Unit) -> Unit,
)

@Composable
fun Toolbar(vm: EditorViewModel, project: Project, selected: Clip?, actions: PanelActions) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Color(0xFF121214))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 4.dp),
    ) {
        val has = project.clips.isNotEmpty()
        if (selected == null) {
            ToolButton("✂️", "Split", enabled = has) { vm.split() }
            ToolButton("➕", "Media", onClick = actions.addMedia)
            ToolButton("📑", "Templates", enabled = has) { vm.openPanel(Panel.TEMPLATES) }
            ToolButton("🎵", "Audio") { vm.openPanel(Panel.AUDIO) }
            ToolButton("T", "Text", enabled = has) { vm.addText() }
            ToolButton("💬", "Captions", enabled = has) { vm.openPanel(Panel.CAPTIONS) }
            ToolButton("😀", "Stickers", enabled = has) { vm.openPanel(Panel.STICKERS) }
            ToolButton("🖼", "Overlay", enabled = has) { actions.addOverlay() }
            ToolButton("🟩", "Chroma key", enabled = has) { vm.ensureSelection(); vm.openPanel(Panel.CHROMA) }
            ToolButton("✨", "Effects", enabled = has) { vm.ensureSelection(); vm.openPanel(Panel.EFFECTS) }
            ToolButton("🎨", "Filters", enabled = has) { vm.ensureSelection(); vm.openPanel(Panel.FILTERS) }
            ToolButton("⬛", "Canvas") { vm.openPanel(Panel.CANVAS) }
            ToolButton("❄️", "Freeze", enabled = has) { vm.freezeFrame() }
        } else {
            val isVideo = selected.type == ClipType.VIDEO
            ToolButton("✂️", "Split") { vm.split() }
            ToolButton("↔️", if (isVideo) "Trim" else "Duration") { vm.openPanel(Panel.TRIM) }
            ToolButton("⏩", "Speed", enabled = isVideo, highlighted = selected.speed != 1f || selected.speedCurve != "none") { vm.openPanel(Panel.SPEED) }
            ToolButton("🔊", "Volume", highlighted = selected.fadeInMs > 0 || selected.fadeOutMs > 0) { vm.openPanel(Panel.VOLUME) }
            ToolButton("✦", "Animation", highlighted = selected.animIn != "none" || selected.animOut != "none" || selected.motion != "none") { vm.openPanel(Panel.ANIMATION) }
            ToolButton("⧓", "Transition", highlighted = selected.transitionIn != "none") { vm.openPanel(Panel.TRANSITION) }
            ToolButton("🎨", "Filters", highlighted = selected.filter != "none") { vm.openPanel(Panel.FILTERS) }
            ToolButton("☀️", "Adjust") { vm.openPanel(Panel.ADJUST) }
            ToolButton("✨", "Effects", highlighted = selected.effect != "none") { vm.openPanel(Panel.EFFECTS) }
            ToolButton("🟩", "Chroma key", highlighted = selected.chroma) { vm.openPanel(Panel.CHROMA) }
            ToolButton("T", "Text") { vm.addText() }
            ToolButton("😀", "Stickers") { vm.openPanel(Panel.STICKERS) }
            ToolButton("🖼", "Overlay") { actions.addOverlay() }
            ToolButton("⧉🖼", "To overlay") { vm.clipToOverlay() }
            ToolButton("🔄", "Rotate") { vm.rotateSelected() }
            ToolButton("⇋", "Mirror", highlighted = selected.flipH) { vm.updateClip(selected.id) { it.copy(flipH = !it.flipH) } }
            ToolButton("⇵", "Flip", highlighted = selected.flipV) { vm.updateClip(selected.id) { it.copy(flipV = !it.flipV) } }
            ToolButton("⛶", if (selected.fill) "Fill" else "Fit", highlighted = selected.fill) { vm.updateClip(selected.id) { it.copy(fill = !it.fill) } }
            ToolButton("⏪", "Reverse", enabled = isVideo, highlighted = selected.reversed) { vm.reverseSelected() }
            ToolButton("🎞", "Extract", enabled = isVideo && !selected.muted) { vm.extractAudio() }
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
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("✓ Done", color = Accent) }
        }
        Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) { content() }
    }
}

@Composable
fun PanelHost(vm: EditorViewModel, panel: Panel, project: Project, selected: Clip?, actions: PanelActions) {
    val close = { vm.closePanel() }
    when (panel) {
        Panel.CANVAS -> PanelFrame("Canvas", close) { CanvasPanel(vm, project) }
        Panel.AUDIO -> PanelFrame("Audio", close) { AudioPanel(vm, project, actions) }
        Panel.SFX -> PanelFrame("Sound effects", close) { SfxPanel(vm) }
        Panel.CAPTIONS -> PanelFrame("Auto captions", close) { CaptionsPanel(vm, project) }
        Panel.TEMPLATES -> PanelFrame("Templates", close) { TemplatesPanel(vm) }
        Panel.TEXT -> PanelFrame("Text", close) { TextPanel(vm, project) }
        Panel.STICKERS -> PanelFrame("Stickers", close) { StickersPanel(vm) }
        Panel.OVERLAY -> PanelFrame("Overlay (picture in picture)", close) { OverlayPanel(vm, project, actions) }
        else -> {
            if (selected == null) return
            val index = project.clips.indexOfFirst { it.id == selected.id }
            when (panel) {
                Panel.TRIM -> PanelFrame(if (selected.type == ClipType.VIDEO) "Trim" else "Duration", close) { TrimPanel(vm, selected) }
                Panel.SPEED -> PanelFrame("Speed", close) { SpeedPanel(vm, selected) }
                Panel.VOLUME -> PanelFrame("Volume & fades", close) { VolumePanel(vm, selected) }
                Panel.FILTERS -> PanelFrame("Filters", close) { FiltersPanel(vm, selected) }
                Panel.ADJUST -> PanelFrame("Adjust", close) { AdjustPanel(vm, selected) }
                Panel.EFFECTS -> PanelFrame("Video effects", close) { EffectsPanel(vm, selected) }
                Panel.ANIMATION -> PanelFrame("Animation", close) { AnimationPanel(vm, selected) }
                Panel.TRANSITION -> PanelFrame(if (index <= 0) "Transition (opening)" else "Transition into clip ${index + 1}", close) { TransitionPanel(vm, selected, index) }
                Panel.CHROMA -> PanelFrame("Chroma key", close) { ChromaPanel(vm, selected, actions) }
                else -> {}
            }
        }
    }
}

@Composable
private fun PresetRow(presets: List<Preset>, selected: String, onPick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.forEach { p ->
            val sel = p.id == selected
            Column(
                Modifier
                    .width(66.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (sel) Accent.copy(alpha = 0.2f) else Panel3)
                    .then(if (sel) Modifier.border(2.dp, Accent, RoundedCornerShape(8.dp)) else Modifier)
                    .clickable { onPick(p.id) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(p.icon, fontSize = 20.sp, maxLines = 1)
                Text(p.name, fontSize = 10.sp, maxLines = 1, color = if (sel) Accent else Color.White)
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    display: String,
    enabled: Boolean = true,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, modifier = Modifier.width(78.dp))
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            onValueChangeFinished = onDone,
            valueRange = range,
            enabled = enabled,
            colors = sliderColors,
            modifier = Modifier.weight(1f),
        )
        Text(display, fontSize = 11.sp, modifier = Modifier.width(44.dp), color = Color.LightGray)
    }
}

private fun secs(ms: Long) = "%.1fs".format(ms / 1000f)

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
        Text("Tip: drag the white handles on the timeline to trim too.", fontSize = 11.sp, color = Color.Gray)
    } else {
        LabeledSlider(
            "Duration", clip.mediaDurationMs.toFloat(), 500f..15000f, secs(clip.mediaDurationMs),
            onChange = { v -> vm.updateClip(clip.id, record = false) { it.copy(trimStartMs = 0, trimEndMs = (v / 100).toLong() * 100) } },
            onDone = { vm.commit() },
        )
        TextButton(onClick = { vm.updateAllClips { if (it.type == ClipType.IMAGE) it.copy(trimStartMs = 0, trimEndMs = clip.mediaDurationMs) else it } }) {
            Text("Use for all photos", color = Accent)
        }
    }
}

@Composable
private fun SpeedPanel(vm: EditorViewModel, clip: Clip) {
    Text("Curve", fontSize = 12.sp, color = Color.LightGray)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SpeedCurves.presets.forEach { (id, name) ->
            FilterChip(
                selected = clip.speedCurve == id,
                onClick = { vm.updateClip(clip.id) { it.copy(speedCurve = id) } },
                label = { Text(name) },
                colors = chipColors,
            )
        }
    }
    if (clip.speedCurve != "none" && clip.mediaDurationMs < 1200) {
        Text("Clip is too short for a curve — it plays at constant speed.", fontSize = 11.sp, color = AccentPink)
    }
    LabeledSlider(
        if (clip.speedCurve == "none") "Speed" else "Base speed", clip.speed, 0.25f..4f, "${"%.2f".format(clip.speed)}x",
        onChange = { v -> vm.updateClip(clip.id, record = false) { it.copy(speed = (v * 20).toInt() / 20f) } },
        onDone = { vm.commit() },
    )
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0.25f, 0.5f, 1f, 1.5f, 2f, 3f, 4f).forEach { s ->
            FilterChip(
                selected = clip.speed == s,
                onClick = { vm.updateClip(clip.id) { it.copy(speed = s) } },
                label = { Text("${s}x") },
                colors = chipColors,
            )
        }
    }
    Text("New length ${formatTimePrecise(clip.durationMs)} · pitch is preserved", fontSize = 11.sp, color = Color.Gray)
}

@Composable
private fun VolumePanel(vm: EditorViewModel, clip: Clip) {
    if (clip.type == ClipType.VIDEO) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Mute clip", modifier = Modifier.weight(1f))
            Switch(checked = clip.muted, onCheckedChange = { m -> vm.updateClip(clip.id) { it.copy(muted = m) } })
        }
        LabeledSlider(
            "Volume", clip.volume, 0f..2f, "${(clip.volume * 100).toInt()}%", enabled = !clip.muted,
            onChange = { v -> vm.updateClip(clip.id, record = false) { it.copy(volume = (v * 20).toInt() / 20f) } },
            onDone = { vm.commit() },
        )
    }
    val maxFade = (clip.durationMs / 2).coerceIn(500, 5000).toFloat()
    LabeledSlider(
        "Fade in", clip.fadeInMs.toFloat(), 0f..maxFade, secs(clip.fadeInMs),
        onChange = { v -> vm.updateClip(clip.id, record = false) { it.copy(fadeInMs = (v / 100).toLong() * 100) } },
        onDone = { vm.commit() },
    )
    LabeledSlider(
        "Fade out", clip.fadeOutMs.toFloat(), 0f..maxFade, secs(clip.fadeOutMs),
        onChange = { v -> vm.updateClip(clip.id, record = false) { it.copy(fadeOutMs = (v / 100).toLong() * 100) } },
        onDone = { vm.commit() },
    )
    Text("Fades apply to both picture (from/to black) and sound.", fontSize = 11.sp, color = Color.Gray)
}

@Composable
private fun FiltersPanel(vm: EditorViewModel, clip: Clip) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        VideoEffects.filters.forEach { f ->
            val sel = clip.filter == f.id
            Column(
                Modifier.width(64.dp).clickable { vm.updateClip(clip.id) { it.copy(filter = f.id) } },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(60.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .then(if (sel) Modifier.border(2.dp, Accent, RoundedCornerShape(8.dp)) else Modifier),
                ) {
                    ClipThumb(clip.uri, clip.type, clip.trimStartMs, Modifier.fillMaxSize(), maxSize = 160)
                    if (f.id != "none") Box(Modifier.fillMaxSize().background(filterTint(f.id)))
                }
                Text(f.name, fontSize = 11.sp, color = if (sel) Accent else Color.White)
            }
        }
    }
    TextButton(onClick = { vm.updateAllClips { it.copy(filter = clip.filter) }; vm.toast("Filter applied to all clips") }) {
        Text("Apply to all clips", color = Accent)
    }
}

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
private fun AdjustPanel(vm: EditorViewModel, clip: Clip) {
    LabeledSlider("Brightness", clip.brightness, -1f..1f, "${(clip.brightness * 100).toInt()}",
        onChange = { v -> vm.updateClip(clip.id, false) { it.copy(brightness = v) } }, onDone = { vm.commit() })
    LabeledSlider("Contrast", clip.contrast, -1f..1f, "${(clip.contrast * 100).toInt()}",
        onChange = { v -> vm.updateClip(clip.id, false) { it.copy(contrast = v) } }, onDone = { vm.commit() })
    LabeledSlider("Saturation", clip.saturation, -1f..1f, "${(clip.saturation * 100).toInt()}",
        onChange = { v -> vm.updateClip(clip.id, false) { it.copy(saturation = v) } }, onDone = { vm.commit() })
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

@Composable
private fun EffectsPanel(vm: EditorViewModel, clip: Clip) {
    PresetRow(ShaderFx.effects, clip.effect) { id -> vm.updateClip(clip.id) { it.copy(effect = id) } }
    if (clip.effect != "none") {
        LabeledSlider("Intensity", clip.effectAmount, 0.05f..1f, "${(clip.effectAmount * 100).toInt()}%",
            onChange = { v -> vm.updateClip(clip.id, false) { it.copy(effectAmount = v) } }, onDone = { vm.commit() })
    }
    TextButton(onClick = {
        vm.updateAllClips { it.copy(effect = clip.effect, effectAmount = clip.effectAmount) }
        vm.toast("Effect applied to all clips")
    }) { Text("Apply to all clips", color = Accent) }
}

@Composable
private fun AnimationPanel(vm: EditorViewModel, clip: Clip) {
    var tab by remember { mutableIntStateOf(0) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("In", "Out", "Motion").forEachIndexed { i, l ->
            FilterChip(selected = tab == i, onClick = { tab = i }, label = { Text(l) }, colors = chipColors)
        }
    }
    when (tab) {
        0 -> {
            PresetRow(Anim.animsIn, clip.animIn) { id -> vm.updateClip(clip.id) { it.copy(animIn = id) } }
            LabeledSlider("Duration", clip.animMs.toFloat(), 200f..2000f, secs(clip.animMs),
                onChange = { v -> vm.updateClip(clip.id, false) { it.copy(animMs = (v / 50).toLong() * 50) } }, onDone = { vm.commit() })
        }
        1 -> {
            PresetRow(Anim.animsOut, clip.animOut) { id -> vm.updateClip(clip.id) { it.copy(animOut = id) } }
            LabeledSlider("Duration", clip.animMs.toFloat(), 200f..2000f, secs(clip.animMs),
                onChange = { v -> vm.updateClip(clip.id, false) { it.copy(animMs = (v / 50).toLong() * 50) } }, onDone = { vm.commit() })
        }
        else -> {
            PresetRow(Anim.motions, clip.motion) { id -> vm.updateClip(clip.id) { it.copy(motion = id) } }
            LabeledSlider("Amount", clip.motionAmount, 0.02f..0.5f, "${(clip.motionAmount * 100).toInt()}%",
                onChange = { v -> vm.updateClip(clip.id, false) { it.copy(motionAmount = v) } }, onDone = { vm.commit() })
            Text("Motion runs across the whole clip — Ken Burns keyframes from start to end.", fontSize = 11.sp, color = Color.Gray)
        }
    }
}

@Composable
private fun TransitionPanel(vm: EditorViewModel, clip: Clip, index: Int) {
    PresetRow(Anim.transitions, clip.transitionIn) { id -> vm.updateClip(clip.id) { it.copy(transitionIn = id) } }
    LabeledSlider("Duration", clip.transitionMs.toFloat(), 200f..2000f, secs(clip.transitionMs),
        onChange = { v -> vm.updateClip(clip.id, false) { it.copy(transitionMs = (v / 50).toLong() * 50) } }, onDone = { vm.commit() })
    if (index == 0) Text("On the first clip the transition plays as an opening.", fontSize = 11.sp, color = Color.Gray)
    TextButton(onClick = {
        vm.updateAllClips { it.copy(transitionIn = clip.transitionIn, transitionMs = clip.transitionMs) }
        vm.toast("Transition applied to every cut")
    }) { Text("Apply to all cuts", color = Accent) }
}

private val textColors = listOf(
    0xFFFFFFFF, 0xFF000000, 0xFFFFE600, 0xFFFF4D8D, 0xFF00E5D4, 0xFF4D7CFF, 0xFFFF7A00, 0xFF7CFF4D, 0xFFB98BFF, 0xFFFF3B30,
).map { it.toInt() }

@Composable
private fun TextPanel(vm: EditorViewModel, project: Project) {
    val editingId by vm.editingTextId.collectAsState()
    val editing = project.texts.firstOrNull { it.id == editingId }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = { vm.addText() },
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
        ) { Text("+ Add text") }
        project.texts.filter { it.kind != "caption" }.forEach { t ->
            FilterChip(
                selected = t.id == editingId,
                onClick = { vm.selectText(t.id) },
                label = { Text(t.text.take(14), maxLines = 1) },
            )
        }
    }
    if (editing == null) {
        Text(
            "Text lives on its own track: drag it on the timeline to move it, drag its edges to change how long it shows, and drag it on the preview to place it.",
            fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(vertical = 8.dp),
        )
        return
    }
    OutlinedTextField(
        value = editing.text,
        onValueChange = { v -> vm.updateText(editing.id, record = false) { it.copy(text = v) } },
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { vm.commit() }),
        label = { Text(if (editing.kind == "sticker") "Sticker" else if (editing.kind == "caption") "Caption" else "Text") },
    )
    Text("Font", fontSize = 12.sp, color = Color.LightGray, modifier = Modifier.padding(top = 4.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        VideoEffects.fonts.forEach { (id, name) ->
            FilterChip(
                selected = editing.font == id,
                onClick = { vm.updateText(editing.id) { it.copy(font = id) } },
                label = { Text(name, fontFamily = FontFamily(VideoEffects.typeface(id))) },
                colors = chipColors,
            )
        }
    }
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
                    .clickable { vm.updateText(editing.id) { it.copy(color = c) } },
            )
        }
    }
    LabeledSlider("Size", editing.size, 0.02f..0.2f, "${(editing.size * 100).toInt()}",
        onChange = { v -> vm.updateText(editing.id, record = false) { it.copy(size = v) } }, onDone = { vm.commit() })
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = editing.bold, onClick = { vm.updateText(editing.id) { it.copy(bold = !it.bold) } }, label = { Text("Bold") }, colors = chipColors)
        FilterChip(selected = editing.outline, onClick = { vm.updateText(editing.id) { it.copy(outline = !it.outline, shadow = false) } }, label = { Text("Outline") }, colors = chipColors)
        FilterChip(selected = editing.shadow, onClick = { vm.updateText(editing.id) { it.copy(shadow = !it.shadow, outline = false) } }, label = { Text("Shadow") }, colors = chipColors)
        FilterChip(selected = editing.background, onClick = { vm.updateText(editing.id) { it.copy(background = !it.background) } }, label = { Text("Box") }, colors = chipColors)
    }
    Text("Animation", fontSize = 12.sp, color = Color.LightGray, modifier = Modifier.padding(top = 4.dp))
    PresetRow(Anim.textAnims, editing.anim) { id -> vm.updateText(editing.id) { it.copy(anim = id) } }
    val total = project.durationMs.toFloat().coerceAtLeast(300f)
    val end = (if (editing.endMs < 0) total else editing.endMs.toFloat()).coerceIn(0f, total)
    Text("On screen ${formatTimePrecise(editing.startMs)} – ${formatTimePrecise(end.toLong())}", fontSize = 12.sp, color = Color.LightGray, modifier = Modifier.padding(top = 4.dp))
    RangeSlider(
        value = editing.startMs.toFloat().coerceIn(0f, end)..end,
        onValueChange = { r ->
            val a = r.start.toLong()
            val b = r.endInclusive.toLong().coerceAtLeast(a + 200)
            vm.updateText(editing.id, record = false) { it.copy(startMs = a, endMs = b) }
        },
        onValueChangeFinished = { vm.commit() },
        valueRange = 0f..total,
        colors = sliderColors,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        OutlinedButton(onClick = { vm.updateText(editing.id) { it.copy(x = 0f, y = 0f) } }) { Text("Center") }
        OutlinedButton(onClick = { vm.updateText(editing.id) { it.copy(x = 0f, y = -0.75f) } }) { Text("Bottom") }
        OutlinedButton(onClick = { vm.updateText(editing.id) { it.copy(x = 0f, y = 0.75f) } }) { Text("Top") }
        OutlinedButton(onClick = { vm.textWholeVideo(editing.id) }) { Text("Whole video") }
        OutlinedButton(onClick = { vm.duplicateText(editing.id) }) { Text("Duplicate") }
        OutlinedButton(onClick = { vm.textStyleToAll(editing) }) { Text("Style → all") }
        OutlinedButton(onClick = { vm.deleteText(editing.id) }) { Text("Delete", color = AccentPink) }
    }
}

private val stickers = listOf(
    "😀", "😂", "🤣", "😍", "🥰", "😎", "🤩", "🥳", "😭", "😱", "🤔", "🙄", "😴", "🤯", "😡", "👍",
    "👏", "🙌", "🙏", "💪", "👀", "✌️", "🤙", "👋", "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "💔",
    "🔥", "✨", "⭐", "🌟", "💥", "💯", "🎉", "🎊", "🎁", "🎂", "🎵", "🎶", "📸", "🎬", "🏆", "⚡",
    "☀️", "🌙", "🌈", "☁️", "❄️", "🌸", "🌹", "🍕", "🍔", "☕", "🚀", "✈️", "🏖️", "📍", "➡️", "⬆️",
    "🇮🇳", "🪔", "🏏", "🙈", "💸", "🤑", "👑", "💎",
)

@Composable
private fun StickersPanel(vm: EditorViewModel) {
    stickers.chunked(8).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            row.forEach { e ->
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).clickable { vm.addSticker(e) },
                    contentAlignment = Alignment.Center,
                ) { Text(e, fontSize = 24.sp) }
            }
        }
    }
    Text("Stickers are added at the playhead on their own track. Drag them on the preview or timeline; tap one to edit or delete it.", fontSize = 11.sp, color = Color.Gray)
}

private val keyColors = listOf(0xFF00FF00.toInt(), 0xFF00B140.toInt(), 0xFF0047BB.toInt(), 0xFF000000.toInt(), 0xFFFFFFFF.toInt())

@Composable
private fun KeyColorRow(current: Int, onPick: (Int) -> Unit, onEyedropper: () -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Key colour", fontSize = 12.sp)
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(6.dp)).background(Color(current)).border(2.dp, Accent, RoundedCornerShape(6.dp)))
        OutlinedButton(onClick = onEyedropper) { Text("🎯 Pick from video") }
        keyColors.forEach { c ->
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(Color(c))
                    .border(if (current == c) 3.dp else 1.dp, if (current == c) Accent else Color.Gray, CircleShape)
                    .clickable { onPick(c) },
            )
        }
    }
}

@Composable
private fun ChromaPanel(vm: EditorViewModel, clip: Clip, actions: PanelActions) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Chroma key", fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("Removes a green / blue screen from this clip.", fontSize = 11.sp, color = Color.Gray)
        }
        Switch(checked = clip.chroma, onCheckedChange = { c -> vm.updateClip(clip.id) { it.copy(chroma = c) } })
    }
    if (!clip.chroma) {
        Text("To show another video behind the keyed area, use “To overlay” on this clip (it goes on top of the previous clip), or add your green-screen video with Overlay.", fontSize = 12.sp, color = Color.Gray)
        return
    }
    KeyColorRow(
        clip.keyColor,
        onPick = { c -> vm.updateClip(clip.id) { it.copy(keyColor = c) } },
        onEyedropper = {
            val pos = vm.project.value?.locate(vm.position.value)
            val t = if (pos != null && vm.project.value?.clips?.getOrNull(pos.index)?.id == clip.id) pos.mediaMs else clip.trimStartMs
            actions.pickColor(clip.uri, clip.type, t) { c -> vm.updateClip(clip.id) { it.copy(keyColor = c) } }
        },
    )
    LabeledSlider("Strength", clip.keyStrength, 0.02f..0.5f, "${(clip.keyStrength * 200).toInt()}",
        onChange = { v -> vm.updateClip(clip.id, false) { it.copy(keyStrength = v) } }, onDone = { vm.commit() })
    LabeledSlider("Softness", clip.keySoft, 0.01f..0.4f, "${(clip.keySoft * 250).toInt()}",
        onChange = { v -> vm.updateClip(clip.id, false) { it.copy(keySoft = v) } }, onDone = { vm.commit() })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Fill keyed area with", fontSize = 12.sp)
        listOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF1E88E5.toInt(), 0xFFFF4D8D.toInt(), 0xFFFFE600.toInt()).forEach { c ->
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(Color(c))
                    .border(if (clip.keyBg == c) 3.dp else 1.dp, if (clip.keyBg == c) Accent else Color.Gray, CircleShape)
                    .clickable { vm.updateClip(clip.id) { it.copy(keyBg = c) } },
            )
        }
    }
    Row {
        TextButton(onClick = { vm.clipToOverlay() }) { Text("Put over previous clip", color = Accent) }
    }
}

@Composable
private fun OverlayPanel(vm: EditorViewModel, project: Project, actions: PanelActions) {
    val editingId by vm.editingOverlayId.collectAsState()
    val editing = project.overlays.firstOrNull { it.id == editingId }
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button(
            onClick = actions.addOverlay,
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
        ) { Text("+ Photo / video") }
        project.overlays.forEachIndexed { i, o ->
            FilterChip(
                selected = o.id == editing?.id,
                onClick = { vm.selectOverlay(o.id) },
                label = { Text((if (o.type == ClipType.VIDEO) "🎞 " else "🖼 ") + "Layer ${i + 1}") },
            )
        }
    }
    if (editing == null) {
        Text("Overlays sit on their own track above the video. Add one at the playhead, then drag it on the timeline or preview. Use chroma key or AI background removal to cut people out.", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(vertical = 8.dp))
        return
    }
    LabeledSlider("Size", editing.scale, 0.1f..1f, "${(editing.scale * 100).toInt()}%",
        onChange = { v -> vm.updateOverlay(editing.id, false) { it.copy(scale = v) } }, onDone = { vm.commit() })
    LabeledSlider("Opacity", editing.opacity, 0.1f..1f, "${(editing.opacity * 100).toInt()}%",
        onChange = { v -> vm.updateOverlay(editing.id, false) { it.copy(opacity = v) } }, onDone = { vm.commit() })
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("🟩 Chroma key (green screen)", modifier = Modifier.weight(1f), fontSize = 13.sp)
        Switch(checked = editing.chroma, onCheckedChange = { c -> vm.updateOverlay(editing.id) { it.copy(chroma = c) } })
    }
    if (editing.chroma) {
        KeyColorRow(
            editing.keyColor,
            onPick = { c -> vm.updateOverlay(editing.id) { it.copy(keyColor = c) } },
            onEyedropper = {
                val t = if (editing.type == ClipType.VIDEO) ((vm.position.value - editing.startMs).coerceAtLeast(0) % editing.srcDurationMs.coerceAtLeast(1)) else 0L
                actions.pickColor(editing.uri, editing.type, t) { c -> vm.updateOverlay(editing.id) { it.copy(keyColor = c) } }
            },
        )
        LabeledSlider("Strength", editing.keyStrength, 0.05f..0.8f, "${(editing.keyStrength * 100).toInt()}",
            onChange = { v -> vm.updateOverlay(editing.id, false) { it.copy(keyStrength = v) } }, onDone = { vm.commit() })
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Remove background (AI)", fontSize = 13.sp)
            Text("Cuts out people. Slower to export for videos.", fontSize = 11.sp, color = Color.Gray)
        }
        Switch(checked = editing.removeBg, onCheckedChange = { c -> vm.updateOverlay(editing.id) { it.copy(removeBg = c) } })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        OutlinedButton(onClick = { vm.updateOverlay(editing.id) { it.copy(x = 0f, y = 0f, scale = 1f) } }) { Text("Full") }
        OutlinedButton(onClick = { vm.updateOverlay(editing.id) { it.copy(x = 0.55f, y = 0.6f, scale = 0.35f) } }) { Text("Corner") }
        OutlinedButton(onClick = { vm.updateOverlay(editing.id) { it.copy(x = 0f, y = 0f) } }) { Text("Center") }
        OutlinedButton(onClick = { vm.deleteOverlay(editing.id) }) { Text("Delete", color = AccentPink) }
    }
}

@Composable
private fun CaptionsPanel(vm: EditorViewModel, project: Project) {
    var lang by remember { mutableStateOf(Captions.languages[1]) }
    var styleIdx by remember { mutableIntStateOf(0) }
    var replace by remember { mutableStateOf(true) }
    val styles = listOf(
        "Classic" to TextItem(text = "", size = 0.05f, y = -0.72f, outline = true, bold = true),
        "Yellow" to TextItem(text = "", size = 0.055f, y = -0.72f, outline = true, bold = true, color = 0xFFFFE600.toInt()),
        "Boxed" to TextItem(text = "", size = 0.045f, y = -0.72f, outline = true, bold = false, background = true),
        "Big pop" to TextItem(text = "", size = 0.075f, y = -0.6f, outline = true, bold = true, font = "black", anim = "pop"),
    )
    Text("Speech is recognised on your phone — nothing is uploaded. Each language model downloads once.", fontSize = 12.sp, color = Color.Gray)
    Text("Language", fontSize = 12.sp, color = Color.LightGray, modifier = Modifier.padding(top = 6.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Captions.languages.forEach { l ->
            val installed = vm.isCaptionModelInstalled(l)
            FilterChip(
                selected = lang == l,
                onClick = { lang = l },
                label = { Text(l.name + if (installed) " ✓" else " · ${l.sizeMb} MB") },
                colors = chipColors,
            )
        }
    }
    Text("Style", fontSize = 12.sp, color = Color.LightGray, modifier = Modifier.padding(top = 6.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        styles.forEachIndexed { i, (name, _) ->
            FilterChip(selected = styleIdx == i, onClick = { styleIdx = i }, label = { Text(name) }, colors = chipColors)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Replace existing captions", modifier = Modifier.weight(1f), fontSize = 13.sp)
        Switch(checked = replace, onCheckedChange = { replace = it })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = { vm.autoCaptions(lang, styles[styleIdx].second, replace) },
            enabled = project.clips.any { it.type == ClipType.VIDEO },
            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
        ) { Text("Generate captions") }
        OutlinedButton(onClick = { vm.removeCaptions() }) { Text("Remove captions") }
    }
    Text("Edit any caption afterwards in the Text panel.", fontSize = 11.sp, color = Color.Gray)
}

@Composable
private fun CanvasPanel(vm: EditorViewModel, project: Project) {
    Text("Aspect ratio", fontSize = 12.sp, color = Color.LightGray)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Aspect.entries.forEach { a ->
            val sel = project.aspect == a
            Column(Modifier.clickable { vm.setAspect(a) }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val scale = 36f / maxOf(a.w, a.h)
                Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size((a.w * scale).dp, (a.h * scale).dp).border(2.dp, if (sel) Accent else Color.Gray, RoundedCornerShape(3.dp)))
                }
                Text(a.label, fontSize = 11.sp, color = if (sel) Accent else Color.White)
            }
        }
    }
    Text("Background", fontSize = 12.sp, color = Color.LightGray, modifier = Modifier.padding(top = 6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected = project.background == "black", onClick = { vm.setBackground("black") }, label = { Text("⬛ Black") }, colors = chipColors)
        FilterChip(selected = project.background == "blur", onClick = { vm.setBackground("blur") }, label = { Text("🌫 Blur") }, colors = chipColors)
    }
    if (project.background == "blur") {
        LabeledSlider("Blur", project.blur, 0f..1f, "${(project.blur * 100).toInt()}%",
            onChange = { v -> vm.setBlur(v, record = false) }, onDone = { vm.commit() })
    }
    Row {
        TextButton(onClick = { vm.updateAllClips { it.copy(fill = false) } }) { Text("Fit all clips", color = Accent) }
        TextButton(onClick = { vm.updateAllClips { it.copy(fill = true) } }) { Text("Fill all clips", color = Accent) }
    }
}

@Composable
private fun AudioPanel(vm: EditorViewModel, project: Project, actions: PanelActions) {
    val selectedId by vm.selectedAudioId.collectAsState()
    val recording by vm.recording.collectAsState()
    val track = project.audio.firstOrNull { it.id == selectedId }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { actions.addAudio("music") }, colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black)) { Text("♪ Music") }
        OutlinedButton(onClick = { vm.openPanel(Panel.SFX) }) { Text("🔊 Sound FX") }
        if (recording) {
            Button(onClick = { vm.stopRecording() }, colors = ButtonDefaults.buttonColors(containerColor = AccentPink)) { Text("■ Stop") }
        } else {
            OutlinedButton(onClick = actions.record) { Text("🎙 Voiceover") }
        }
        OutlinedButton(onClick = { actions.addAudio("sfx") }) { Text("+ Audio file") }
    }
    if (recording) Text("● Recording from the playhead… tap Stop when done.", color = AccentPink, fontSize = 12.sp)
    if (project.audio.isNotEmpty()) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            project.audio.forEach { t ->
                FilterChip(selected = t.id == selectedId, onClick = { vm.selectAudio(t.id) }, label = { Text(t.name.take(16), maxLines = 1) })
            }
        }
    }
    if (track == null) {
        Text(
            if (project.audio.isEmpty()) "Add music, sound effects, a voiceover, or extract a clip's sound. Drag audio on the timeline to move it."
            else "Tap a track to edit it. Drag tracks on the timeline to move them.",
            fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(vertical = 6.dp),
        )
        return
    }
    Text("Starts at ${formatTimePrecise(track.startAtMs)} · ${formatTime(track.lengthMs)} long", fontSize = 12.sp, color = Color.LightGray, modifier = Modifier.padding(top = 4.dp))
    LabeledSlider("Volume", track.volume, 0f..1f, "${(track.volume * 100).toInt()}%",
        onChange = { v -> vm.updateAudio(track.id, false) { it.copy(volume = (v * 20).toInt() / 20f) } }, onDone = { vm.commit() })
    val maxFade = (track.lengthMs / 2).coerceIn(500, 8000).toFloat()
    LabeledSlider("Fade in", track.fadeInMs.toFloat(), 0f..maxFade, secs(track.fadeInMs),
        onChange = { v -> vm.updateAudio(track.id, false) { it.copy(fadeInMs = (v / 100).toLong() * 100) } }, onDone = { vm.commit() })
    LabeledSlider("Fade out", track.fadeOutMs.toFloat(), 0f..maxFade, secs(track.fadeOutMs),
        onChange = { v -> vm.updateAudio(track.id, false) { it.copy(fadeOutMs = (v / 100).toLong() * 100) } }, onDone = { vm.commit() })
    Text("Trim ${formatTimePrecise(track.trimStartMs)} – ${formatTimePrecise(track.trimEndMs)}", fontSize = 12.sp, color = Color.LightGray)
    RangeSlider(
        value = track.trimStartMs.toFloat()..track.trimEndMs.toFloat(),
        onValueChange = { r ->
            val s = r.start.toLong()
            val e = r.endInclusive.toLong().coerceAtLeast(s + 200).coerceAtMost(track.sourceDurationMs)
            vm.updateAudio(track.id, false) { it.copy(trimStartMs = s.coerceAtMost(e - 200), trimEndMs = e) }
        },
        onValueChangeFinished = { vm.commit() },
        valueRange = 0f..track.sourceDurationMs.toFloat().coerceAtLeast(1f),
        colors = sliderColors,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Loop until the end", modifier = Modifier.weight(1f), fontSize = 13.sp)
        Switch(checked = track.loop, onCheckedChange = { l -> vm.updateAudio(track.id) { it.copy(loop = l) } })
    }
    Text("Beat sync", fontSize = 12.sp, color = Color.LightGray, modifier = Modifier.padding(top = 4.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { vm.detectBeats(track.id) }) { Text(if (track.beats.isEmpty()) "Find beats" else "${track.beats.size} beats ↻") }
        if (track.beats.isNotEmpty()) {
            listOf(1 to "Cut every beat", 2 to "Every 2", 4 to "Every 4").forEach { (n, l) ->
                OutlinedButton(onClick = { vm.beatSync(track.id, n) }) { Text(l) }
            }
        }
    }
    Row {
        TextButton(onClick = { vm.updateAudio(track.id) { it.copy(startAtMs = vm.position.value) } }) { Text("Move to playhead", color = Accent) }
        TextButton(onClick = { vm.removeAudio(track.id) }) { Text("Delete track", color = AccentPink) }
    }
}

@Composable
private fun SfxPanel(vm: EditorViewModel) {
    Text("Tap to drop a sound at the playhead.", fontSize = 12.sp, color = Color.Gray)
    SoundFx.effects.chunked(4).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { e ->
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Panel3)
                        .clickable { vm.addSoundEffect(e.id) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(e.icon, fontSize = 20.sp)
                    Text(e.name, fontSize = 11.sp)
                }
            }
        }
    }
}

@Composable
private fun TemplatesPanel(vm: EditorViewModel) {
    Text("Restyles all clips at once. Undo (↶) to go back.", fontSize = 12.sp, color = Color.Gray)
    Templates.all.chunked(2).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            row.forEach { t ->
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Panel3)
                        .clickable { vm.applyTemplate(t.id) }
                        .padding(10.dp),
                ) {
                    Text("${t.icon}  ${t.name}", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(t.description, fontSize = 11.sp, color = Color.LightGray)
                }
            }
            if (row.size == 1) Spacer(Modifier.weight(1f))
        }
    }
}
