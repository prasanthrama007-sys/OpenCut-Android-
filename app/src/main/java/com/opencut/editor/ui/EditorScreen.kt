@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.opencut.editor.ui

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.view.LayoutInflater
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.opencut.editor.EditorViewModel
import com.opencut.editor.ExportState
import com.opencut.editor.Panel
import com.opencut.editor.R
import com.opencut.editor.media.Anim
import com.opencut.editor.media.ExportFormat
import com.opencut.editor.media.ExportOptions
import com.opencut.editor.media.Keying
import com.opencut.editor.media.Thumbnails
import com.opencut.editor.media.VideoEffects
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.OverlayItem
import com.opencut.editor.model.Project
import com.opencut.editor.model.TextItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun EditorScreen(vm: EditorViewModel, onBack: () -> Unit) {
    val projectState by vm.project.collectAsState()
    val p = projectState
    if (p == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
        return
    }
    val context = LocalContext.current
    val position by vm.position.collectAsState()
    val playing by vm.playing.collectAsState()
    val selectedId by vm.selectedClipId.collectAsState()
    val selectedAudioId by vm.selectedAudioId.collectAsState()
    val selectedTextId by vm.editingTextId.collectAsState()
    val selectedOverlayId by vm.editingOverlayId.collectAsState()
    val panel by vm.panel.collectAsState()
    val canUndo by vm.canUndo.collectAsState()
    val canRedo by vm.canRedo.collectAsState()
    val busy by vm.busy.collectAsState()
    val message by vm.message.collectAsState()
    val showExport by vm.showExport.collectAsState()
    val exportState by vm.exportState.collectAsState()
    var dpPerSecond by remember { mutableFloatStateOf(60f) }
    var renaming by remember { mutableStateOf(false) }

    val selected = p.clips.firstOrNull { it.id == selectedId }

    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.clearMessage()
        }
    }

    BackHandler {
        when {
            panel != null -> vm.closePanel()
            selectedId != null -> vm.select(null)
            selectedAudioId != null -> vm.selectAudio(null)
            selectedTextId != null -> vm.selectText(null)
            selectedOverlayId != null -> vm.selectOverlay(null)
            else -> onBack()
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        vm.addMedia(uris)
    }
    val overlayPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.addOverlay(uri)
    }
    var audioKind by remember { mutableStateOf("music") }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.addAudio(uri, audioKind)
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.startRecording() else vm.toast("Microphone permission is needed for voiceovers")
    }
    var picker by remember { mutableStateOf<ColorPickRequest?>(null) }
    val actions = PanelActions(
        addMedia = { mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
        addAudio = { kind ->
            audioKind = kind
            audioPicker.launch(arrayOf("audio/*", "video/*"))
        },
        addOverlay = { overlayPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
        record = { micPermission.launch(Manifest.permission.RECORD_AUDIO) },
        pickColor = { uri, type, timeMs, onPicked -> vm.pause(); picker = ColorPickRequest(uri, type, timeMs, onPicked) },
    )

    Box(Modifier.fillMaxSize().background(Color(0xFF0E0E10))) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                Text(
                    p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp,
                    modifier = Modifier.weight(1f).clickable { renaming = true },
                )
                TextButton(onClick = { vm.undo() }, enabled = canUndo) { Text("↶", fontSize = 22.sp) }
                TextButton(onClick = { vm.redo() }, enabled = canRedo) { Text("↷", fontSize = 22.sp) }
                Button(
                    onClick = { vm.openExport() },
                    enabled = p.clips.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
                    shape = RoundedCornerShape(8.dp),
                ) { Text("Export", fontWeight = FontWeight.Bold) }
            }

            PreviewArea(vm, p, position, Modifier.weight(1f).fillMaxWidth())

            Row(
                Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${formatTimePrecise(position)} / ${formatTimePrecise(p.durationMs)}",
                    fontSize = 12.sp, color = Color.LightGray, modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF26262B)).clickable { vm.togglePlay() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (playing) Text("❚❚", fontSize = 14.sp, color = Color.White)
                    else Icon(Icons.Filled.PlayArrow, contentDescription = "Play")
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { dpPerSecond = (dpPerSecond / 1.5f).coerceAtLeast(4f) }) { Text("−", fontSize = 20.sp) }
                    TextButton(onClick = { dpPerSecond = (dpPerSecond * 1.5f).coerceAtMost(400f) }) { Text("+", fontSize = 20.sp) }
                }
            }

            Timeline(
                vm = vm,
                project = p,
                positionMs = position,
                selectedId = selectedId,
                selectedAudioId = selectedAudioId,
                selectedTextId = selectedTextId,
                selectedOverlayId = selectedOverlayId,
                dpPerSecond = dpPerSecond,
                onZoom = { z -> dpPerSecond = (dpPerSecond * z).coerceIn(4f, 400f) },
                onSeek = { ms -> vm.pause(); vm.seekGlobal(ms) },
                actions = actions,
                modifier = Modifier.height(if (panel == null) 250.dp else 170.dp),
            )

            panel?.let { PanelHost(vm, it, p, selected, actions) }

            Toolbar(vm, p, selected, actions)
        }

        busy?.let { label ->
            Box(Modifier.fillMaxSize().background(Color(0xAA000000)).clickable(enabled = true) {}, contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Accent)
                    Spacer(Modifier.height(12.dp))
                    Text(label, color = Color.White)
                }
            }
        }
    }

    if (renaming) {
        var name by remember { mutableStateOf(p.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename project") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.renameCurrent(name); renaming = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }

    if (showExport) ExportDialog(vm, p, exportState)

    picker?.let { req ->
        ColorPickerDialog(req, onDismiss = { picker = null }) { c ->
            req.onPicked(c)
            picker = null
        }
    }
}

class ColorPickRequest(val uri: String, val type: ClipType, val timeMs: Long, val onPicked: (Int) -> Unit)

/** Shows a frame; tapping it picks that pixel's colour (for chroma key). */
@Composable
private fun ColorPickerDialog(req: ColorPickRequest, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(null, req.uri, req.timeMs) {
        value = Thumbnails.load(context, req.uri, req.type, req.timeMs, 720)
    }
    var picked by remember { mutableStateOf<Int?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tap the colour to remove") },
        text = {
            Column {
                val b = bmp
                if (b == null) {
                    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
                } else {
                    var boxSize by remember { mutableStateOf(IntSize.Zero) }
                    Image(
                        bitmap = b.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(b.width.toFloat() / b.height.coerceAtLeast(1))
                            .onSizeChanged { boxSize = it }
                            .pointerInput(b) {
                                detectTapGestures { pos ->
                                    if (boxSize.width > 0 && boxSize.height > 0) {
                                        val x = (pos.x / boxSize.width * b.width).toInt().coerceIn(0, b.width - 1)
                                        val y = (pos.y / boxSize.height * b.height).toInt().coerceIn(0, b.height - 1)
                                        // Average a small area to avoid noise.
                                        var r = 0; var g = 0; var bl = 0; var n = 0
                                        for (dy in -2..2) for (dx in -2..2) {
                                            val px = b.getPixel((x + dx).coerceIn(0, b.width - 1), (y + dy).coerceIn(0, b.height - 1))
                                            r += (px shr 16) and 0xFF; g += (px shr 8) and 0xFF; bl += px and 0xFF; n++
                                        }
                                        picked = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (bl / n)
                                    }
                                }
                            },
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Picked: ", fontSize = 13.sp)
                    Box(Modifier.size(28.dp).clip(RoundedCornerShape(6.dp)).background(Color(picked ?: 0xFF00FF00.toInt())).border(1.dp, Color.Gray, RoundedCornerShape(6.dp)))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { picked?.let(onPick) }, enabled = picked != null) { Text("Use colour") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun PreviewArea(vm: EditorViewModel, p: Project, positionMs: Long, modifier: Modifier) {
    val loc = p.locate(positionMs)
    val index = loc?.index ?: (p.clips.size - 1)
    val current: Clip? = p.clips.getOrNull(index)
    val next: Clip? = p.clips.getOrNull(index + 1)
    val localMs = loc?.localMs ?: (current?.durationMs ?: 0L)
    val selectedId by vm.selectedClipId.collectAsState()
    val editingTextId by vm.editingTextId.collectAsState()
    val editingOverlayId by vm.editingOverlayId.collectAsState()

    BoxWithConstraints(modifier.background(Color.Black).padding(8.dp), contentAlignment = Alignment.Center) {
        val ratio = p.aspect.w.toFloat() / p.aspect.h
        val boxRatio = maxWidth.value / maxHeight.value.coerceAtLeast(1f)
        val canvasModifier = if (ratio > boxRatio) Modifier.fillMaxWidth().aspectRatio(ratio)
        else Modifier.fillMaxHeight().aspectRatio(ratio)

        BoxWithConstraints(canvasModifier.background(Color(0xFF050505)).clipToBounds()) {
            val wPx = constraints.maxWidth.toFloat()
            val hPx = constraints.maxHeight.toFloat()
            val fill = current?.fill == true
            val x = if (current != null) Anim.xformAt(current, next, localMs, current.durationMs) else com.opencut.editor.media.Xform()

            // Blurred background
            if (current != null && p.background == "blur" && !fill) {
                ClipThumb(
                    uri = current.uri, type = current.type,
                    timeMs = if (current.type == ClipType.IMAGE) 0 else current.trimStartMs,
                    maxSize = 360, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().blur((8 + p.blur * 30).dp),
                )
            }

            val layer = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = x.scale
                    scaleY = x.scale
                    translationX = x.tx / 2f * wPx
                    translationY = -x.ty / 2f * hPx
                    rotationZ = -x.rot
                }

            AndroidView(
                factory = { ctx ->
                    (LayoutInflater.from(ctx).inflate(R.layout.opencut_player_view, null) as PlayerView).apply {
                        useController = false
                        player = vm.preview.player
                        setKeepContentOnPlayerReset(true)
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    }
                },
                update = { view ->
                    view.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                },
                onRelease = { it.player = null },
                modifier = layer,
            )

            if (current != null && current.type == ClipType.IMAGE) {
                ClipThumb(
                    uri = current.uri, type = current.type, timeMs = 0, maxSize = 1280,
                    contentScale = if (fill) ContentScale.Crop else ContentScale.Fit,
                    modifier = layer.graphicsLayer {
                        rotationZ = current.rotation.toFloat()
                        scaleX = if (current.flipH) -1f else 1f
                        scaleY = if (current.flipV) -1f else 1f
                    },
                )
            }

            val total = p.durationMs
            p.overlays.forEach { o ->
                if (Anim.windowVisible(o.startMs, o.endMs, positionMs, total)) {
                    DraggableOverlay(vm, o, positionMs, wPx, hPx, highlighted = editingOverlayId == o.id)
                }
            }
            p.texts.forEach { t ->
                val f = Anim.textAt(t, positionMs, total)
                if (f != null) {
                    DraggableText(vm, t, f.text, f.alpha, f.scale, f.dy, wPx, hPx, highlighted = editingTextId == t.id)
                }
            }

            if (x.dark > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = x.dark)))
            if (x.white > 0f) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = x.white)))

            if (p.clips.isEmpty()) {
                Text(
                    "Tap + on the timeline to add videos or photos",
                    color = Color.Gray, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            }
        }
    }
}

@Composable
private fun DraggableText(
    vm: EditorViewModel,
    t: TextItem,
    text: String,
    alpha: Float,
    scale: Float,
    dy: Float,
    wPx: Float,
    hPx: Float,
    highlighted: Boolean,
) {
    val density = LocalDensity.current
    var size by remember(t.id) { mutableStateOf(IntSize.Zero) }
    val fontSize = with(density) { (t.size * hPx).toSp() }
    val shadow = when {
        t.outline -> Shadow(Color.Black, Offset.Zero, t.size * hPx * 0.25f)
        t.shadow -> Shadow(Color.Black.copy(alpha = 0.7f), Offset(t.size * hPx * 0.06f, t.size * hPx * 0.06f), t.size * hPx * 0.1f)
        else -> null
    }
    Text(
        text = text.ifEmpty { " " },
        style = TextStyle(
            color = Color(t.color),
            fontSize = fontSize,
            lineHeight = fontSize * 1.15f,
            fontWeight = if (t.bold) FontWeight.Bold else FontWeight.Normal,
            fontFamily = FontFamily(VideoEffects.typeface(t.font)),
            textAlign = TextAlign.Center,
            shadow = shadow,
        ),
        modifier = Modifier
            .offset {
                IntOffset(
                    ((t.x + 1f) / 2f * wPx - size.width / 2f).roundToInt(),
                    ((1f - (t.y + dy)) / 2f * hPx - size.height / 2f).roundToInt(),
                )
            }
            .onSizeChanged { size = it }
            .graphicsLayer { this.alpha = alpha; scaleX = scale; scaleY = scale }
            .then(if (t.background) Modifier.background(Color(0x99000000)) else Modifier)
            .then(if (highlighted) Modifier.border(1.dp, Accent) else Modifier)
            .pointerInput(t.id, wPx, hPx) {
                detectDragGestures(
                    onDragStart = {
                        vm.pause()
                        if (vm.editingTextId.value != t.id) vm.selectText(t.id)
                    },
                    onDragEnd = { vm.commit() },
                    onDragCancel = { vm.commit() },
                ) { change, drag ->
                    change.consume()
                    vm.updateText(t.id, record = false) {
                        it.copy(
                            x = (it.x + drag.x / wPx * 2f).coerceIn(-1f, 1f),
                            y = (it.y - drag.y / hPx * 2f).coerceIn(-1f, 1f),
                        )
                    }
                }
            },
    )
}

@Composable
private fun DraggableOverlay(
    vm: EditorViewModel,
    o: OverlayItem,
    localMs: Long,
    wPx: Float,
    hPx: Float,
    highlighted: Boolean,
) {
    val context = LocalContext.current
    val frameMs = if (o.type == ClipType.VIDEO) {
        val d = o.srcDurationMs.coerceAtLeast(1)
        ((localMs - o.startMs).coerceAtLeast(0) % d) / 250 * 250
    } else 0L
    val bmp by produceState<Bitmap?>(null, o.uri, frameMs, o.chroma, o.keyColor, o.keyStrength, o.removeBg) {
        val raw = Thumbnails.load(context, o.uri, o.type, frameMs, 480)
        value = if (raw == null) null else withContext(Dispatchers.Default) {
            var b: Bitmap = raw
            try {
                if (o.removeBg) {
                    val seg = Keying.newSegmenter(false)
                    b = try { Keying.removeBackground(b, seg) } finally { seg.close() }
                }
                if (o.chroma) b = Keying.chroma(b, o.keyColor, o.keyStrength)
            } catch (_: Exception) {
            }
            b
        }
    }
    val density = LocalDensity.current
    val wDp = with(density) { (o.scale * wPx).toDp() }
    val aspect = if (o.srcW > 0 && o.srcH > 0) o.srcW.toFloat() / o.srcH else 1f
    val hItemPx = o.scale * wPx / aspect
    Box(
        Modifier
            .offset {
                IntOffset(
                    ((o.x + 1f) / 2f * wPx - o.scale * wPx / 2f).roundToInt(),
                    ((1f - o.y) / 2f * hPx - hItemPx / 2f).roundToInt(),
                )
            }
            .size(wDp, wDp / aspect)
            .graphicsLayer { alpha = o.opacity }
            .then(if (highlighted) Modifier.border(1.dp, Accent) else Modifier)
            .pointerInput(o.id, wPx, hPx) {
                detectDragGestures(
                    onDragStart = {
                        vm.pause()
                        if (vm.editingOverlayId.value != o.id) vm.selectOverlay(o.id)
                    },
                    onDragEnd = { vm.commit() },
                    onDragCancel = { vm.commit() },
                ) { change, drag ->
                    change.consume()
                    vm.updateOverlay(o.id, record = false) {
                        it.copy(
                            x = (it.x + drag.x / wPx * 2f).coerceIn(-1f, 1f),
                            y = (it.y - drag.y / hPx * 2f).coerceIn(-1f, 1f),
                        )
                    }
                }
            },
    ) {
        val b = bmp
        if (b != null) {
            Image(b.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else {
            Box(Modifier.fillMaxSize().background(Color(0x33FFFFFF)))
        }
    }
}

@Composable
private fun ExportDialog(vm: EditorViewModel, p: Project, state: ExportState) {
    val context = LocalContext.current
    var shortSide by remember { mutableIntStateOf(vm.settings.exportResolution) }
    var fps by remember { mutableIntStateOf(0) }
    var quality by remember { mutableIntStateOf(vm.settings.exportQuality) }
    var format by remember { mutableStateOf(ExportFormat.VIDEO) }
    val chipColors = FilterChipDefaults.filterChipColors(selectedContainerColor = Accent, selectedLabelColor = Color.Black)
    AlertDialog(
        onDismissRequest = { if (state !is ExportState.Running) vm.dismissExport() },
        title = {
            Text(
                when (state) {
                    is ExportState.Running -> "Exporting…"
                    is ExportState.Done -> "Saved ✓"
                    is ExportState.Failed -> "Export failed"
                    else -> "Export"
                }
            )
        },
        text = {
            Column {
                when (state) {
                    is ExportState.Idle -> {
                        Text("Format", fontSize = 13.sp, color = Color.LightGray)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(ExportFormat.VIDEO to "Video", ExportFormat.GIF to "GIF", ExportFormat.AUDIO to "Audio").forEach { (f, l) ->
                                FilterChip(selected = format == f, onClick = { format = f }, label = { Text(l) }, colors = chipColors)
                            }
                        }
                        if (format != ExportFormat.AUDIO) {
                            Text("Resolution", fontSize = 13.sp, color = Color.LightGray)
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                val options = if (format == ExportFormat.GIF) listOf(240 to "240p", 360 to "360p", 480 to "480p")
                                else listOf(480 to "480p", 720 to "720p", 1080 to "1080p", 1440 to "2K", 2160 to "4K")
                                options.forEach { (v, l) ->
                                    FilterChip(selected = shortSide == v, onClick = { shortSide = v }, label = { Text(l, fontSize = 11.sp) }, colors = chipColors)
                                }
                            }
                        }
                        if (format == ExportFormat.VIDEO) {
                            Text("Frame rate", fontSize = 13.sp, color = Color.LightGray)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(0 to "Original", 24 to "24", 30 to "30").forEach { (v, l) ->
                                    FilterChip(selected = fps == v, onClick = { fps = v }, label = { Text(l) }, colors = chipColors)
                                }
                            }
                            Text("Quality", fontSize = 13.sp, color = Color.LightGray)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(0 to "Smaller", 1 to "Standard", 2 to "High").forEach { (v, l) ->
                                    FilterChip(selected = quality == v, onClick = { quality = v }, label = { Text(l) }, colors = chipColors)
                                }
                            }
                        }
                        val side = if (format == ExportFormat.GIF && shortSide > 480) 480 else shortSide
                        val (w, h) = p.aspect.outputSize(side)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            when (format) {
                                ExportFormat.VIDEO -> "${w}×${h} · MP4 · ${formatTime(p.durationMs)} · no watermark"
                                ExportFormat.GIF -> "Looping GIF, 10 fps · keep it short for a small file"
                                ExportFormat.AUDIO -> "AAC audio (.m4a) of the whole mix"
                            },
                            fontSize = 12.sp, color = Color.Gray,
                        )
                        if (format == ExportFormat.VIDEO && shortSide >= 1440) {
                            Text("2K/4K needs a phone whose encoder supports it.", fontSize = 11.sp, color = AccentPink)
                        }
                    }
                    is ExportState.Running -> {
                        LinearProgressIndicator(progress = { state.progress / 100f }, modifier = Modifier.fillMaxWidth(), color = Accent)
                        Spacer(Modifier.height(8.dp))
                        Text("${state.progress}% — keep the app open", fontSize = 12.sp, color = Color.LightGray)
                    }
                    is ExportState.Done -> Text(
                        when {
                            state.mime.startsWith("audio") -> "Saved to Music/OpenCut."
                            state.mime.startsWith("image") -> "Saved to Pictures/OpenCut."
                            else -> "Saved to Movies/OpenCut."
                        },
                        fontSize = 13.sp,
                    )
                    is ExportState.Failed -> Text(state.message, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            when (state) {
                is ExportState.Idle -> Button(
                    onClick = {
                        val side = if (format == ExportFormat.GIF && shortSide > 480) 480 else shortSide
                        vm.export(ExportOptions(shortSide = side, fps = fps, quality = quality, format = format))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
                ) { Text("Export") }
                is ExportState.Done -> Row {
                    TextButton(onClick = {
                        val i = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(state.uri, state.mime)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { context.startActivity(i) }
                    }) { Text("Open") }
                    TextButton(onClick = {
                        val i = Intent(Intent.ACTION_SEND).apply {
                            type = state.mime
                            putExtra(Intent.EXTRA_STREAM, state.uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { context.startActivity(Intent.createChooser(i, "Share")) }
                    }) { Text("Share") }
                }
                is ExportState.Failed -> TextButton(onClick = { vm.dismissExport(); vm.openExport() }) { Text("Try again") }
                is ExportState.Running -> {}
            }
        },
        dismissButton = {
            TextButton(onClick = { vm.dismissExport() }) {
                Text(if (state is ExportState.Running) "Cancel" else "Close")
            }
        },
    )
}
