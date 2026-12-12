@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.opencut.editor.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.Project
import com.opencut.editor.model.TextItem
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
            else -> onBack()
        }
    }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        vm.addMedia(uris)
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.setMusic(uri)
            vm.openPanel(Panel.AUDIO)
        }
    }
    val addMedia = { mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
    val addAudio = { audioPicker.launch(arrayOf("audio/*")) }

    Box(Modifier.fillMaxSize().background(Color(0xFF0E0E10))) {
        Column(Modifier.fillMaxSize()) {
            // Top bar
            Row(
                Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
                Text(
                    p.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 15.sp,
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

            // Preview
            PreviewArea(vm, p, position, Modifier.weight(1f).fillMaxWidth())

            // Transport
            Row(
                Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${formatTimePrecise(position)} / ${formatTimePrecise(p.durationMs)}",
                    fontSize = 12.sp,
                    color = Color.LightGray,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Color(0xFF26262B)).clickable { vm.togglePlay() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (playing) Text("❚❚", fontSize = 14.sp, color = Color.White)
                    else Icon(Icons.Filled.PlayArrow, contentDescription = "Play")
                }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { dpPerSecond = (dpPerSecond / 1.5f).coerceAtLeast(8f) }) { Text("−", fontSize = 20.sp) }
                    TextButton(onClick = { dpPerSecond = (dpPerSecond * 1.5f).coerceAtMost(400f) }) { Text("+", fontSize = 20.sp) }
                }
            }

            // Timeline
            Timeline(
                project = p,
                positionMs = position,
                selectedId = selectedId,
                dpPerSecond = dpPerSecond,
                onSelect = { vm.select(it) },
                onSeek = { ms ->
                    vm.pause()
                    vm.seekGlobal(ms)
                },
                onAddMedia = addMedia,
                onMusicClick = { if (p.music == null) addAudio() else vm.openPanel(Panel.AUDIO) },
                modifier = Modifier.height(if (p.clips.any { it.texts.isNotEmpty() }) 160.dp else 136.dp),
            )

            // Panel
            panel?.let { PanelHost(vm, it, p, selected, onPickAudio = addAudio) }

            // Tools
            Toolbar(vm, p, selected, onAddMedia = addMedia, onAddAudio = addAudio)
        }

        if (busy) {
            Box(Modifier.fillMaxSize().background(Color(0x88000000)), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Accent)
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
}

@Composable
private fun PreviewArea(vm: EditorViewModel, p: Project, positionMs: Long, modifier: Modifier) {
    val loc = p.locate(positionMs) ?: if (p.clips.isNotEmpty()) Pair(p.clips.lastIndex, 0L) else null
    val current: Clip? = loc?.let { p.clips[it.first] }
    val selectedId by vm.selectedClipId.collectAsState()
    val editingTextId by vm.editingTextId.collectAsState()

    BoxWithConstraints(modifier.background(Color.Black).padding(8.dp), contentAlignment = Alignment.Center) {
        val ratio = p.aspect.w.toFloat() / p.aspect.h
        val boxRatio = maxWidth.value / maxHeight.value.coerceAtLeast(1f)
        val canvasModifier = if (ratio > boxRatio) Modifier.fillMaxWidth().aspectRatio(ratio)
        else Modifier.fillMaxHeight().aspectRatio(ratio)

        BoxWithConstraints(canvasModifier.background(Color(0xFF050505)).clipToBounds()) {
            val wPx = constraints.maxWidth.toFloat()
            val hPx = constraints.maxHeight.toFloat()
            val fill = current?.fill == true

            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        player = vm.preview.player
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setKeepContentOnPlayerReset(true)
                    }
                },
                update = { view ->
                    view.resizeMode = if (fill) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize(),
            )

            // Photos are drawn by Compose for a crisp, reliable preview.
            if (current != null && current.type == ClipType.IMAGE) {
                ClipThumb(
                    uri = current.uri,
                    type = current.type,
                    timeMs = 0,
                    maxSize = 1280,
                    contentScale = if (fill) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF050505))
                        .graphicsLayer {
                            rotationZ = current.rotation.toFloat()
                            scaleX = if (current.flipH) -1f else 1f
                            scaleY = if (current.flipV) -1f else 1f
                        },
                )
            }

            if (current != null) {
                current.texts.forEach { t ->
                    DraggableText(
                        vm = vm,
                        clipId = current.id,
                        t = t,
                        wPx = wPx,
                        hPx = hPx,
                        highlighted = selectedId == current.id && editingTextId == t.id,
                    )
                }
            }

            if (p.clips.isEmpty()) {
                Text(
                    "Tap + on the timeline to add videos or photos",
                    color = Color.Gray,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                )
            }
        }
    }
}

@Composable
private fun DraggableText(vm: EditorViewModel, clipId: String, t: TextItem, wPx: Float, hPx: Float, highlighted: Boolean) {
    val density = LocalDensity.current
    var size by remember(t.id) { mutableStateOf(IntSize.Zero) }
    val fontSize = with(density) { (t.size * hPx).toSp() }
    Text(
        text = t.text,
        color = Color(t.color),
        fontSize = fontSize,
        lineHeight = fontSize * 1.15f,
        fontWeight = if (t.bold) FontWeight.Bold else FontWeight.Normal,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .offset {
                IntOffset(
                    ((t.x + 1f) / 2f * wPx - size.width / 2f).roundToInt(),
                    ((1f - t.y) / 2f * hPx - size.height / 2f).roundToInt(),
                )
            }
            .onSizeChanged { size = it }
            .then(if (t.background) Modifier.background(Color(0x99000000)) else Modifier)
            .then(if (highlighted) Modifier.border(1.dp, Accent) else Modifier)
            .pointerInput(t.id, clipId, wPx, hPx) {
                detectDragGestures(
                    onDragStart = {
                        vm.pause()
                        if (vm.selectedClipId.value != clipId) vm.select(clipId)
                        vm.startEditingText(t.id)
                    },
                    onDragEnd = { vm.commit() },
                    onDragCancel = { vm.commit() },
                ) { change, drag ->
                    change.consume()
                    vm.updateText(clipId, t.id, record = false) {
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
private fun ExportDialog(vm: EditorViewModel, p: Project, state: ExportState) {
    val context = LocalContext.current
    var shortSide by remember { mutableIntStateOf(1080) }
    AlertDialog(
        onDismissRequest = { if (state !is ExportState.Running) vm.dismissExport() },
        title = {
            Text(
                when (state) {
                    is ExportState.Running -> "Exporting…"
                    is ExportState.Done -> "Saved to gallery ✓"
                    is ExportState.Failed -> "Export failed"
                    else -> "Export video"
                }
            )
        },
        text = {
            Column {
                when (state) {
                    is ExportState.Idle -> {
                        Text("Resolution", fontSize = 13.sp, color = Color.LightGray)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(480 to "480p", 720 to "720p", 1080 to "1080p", 1440 to "2K", 2160 to "4K").forEach { (v, l) ->
                                FilterChip(
                                    selected = shortSide == v,
                                    onClick = { shortSide = v },
                                    label = { Text(l, fontSize = 12.sp) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Accent,
                                        selectedLabelColor = Color.Black,
                                    ),
                                )
                            }
                        }
                        val (w, h) = p.aspect.outputSize(shortSide)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "${w}×${h} · H.264 MP4 · ${formatTime(p.durationMs)} · no watermark",
                            fontSize = 12.sp,
                            color = Color.Gray,
                        )
                        if (shortSide >= 1440) {
                            Text("2K/4K needs a phone whose encoder supports it.", fontSize = 11.sp, color = AccentPink)
                        }
                    }
                    is ExportState.Running -> {
                        LinearProgressIndicator(
                            progress = { state.progress / 100f },
                            modifier = Modifier.fillMaxWidth(),
                            color = Accent,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("${state.progress}% — keep the app open", fontSize = 12.sp, color = Color.LightGray)
                    }
                    is ExportState.Done -> Text("Your video is in Movies/OpenCut.", fontSize = 13.sp)
                    is ExportState.Failed -> Text(state.message, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            when (state) {
                is ExportState.Idle -> Button(
                    onClick = { vm.export(shortSide) },
                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
                ) { Text("Export") }
                is ExportState.Done -> Row {
                    TextButton(onClick = {
                        val i = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(state.uri, "video/mp4")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { context.startActivity(i) }
                    }) { Text("Play") }
                    TextButton(onClick = {
                        val i = Intent(Intent.ACTION_SEND).apply {
                            type = "video/mp4"
                            putExtra(Intent.EXTRA_STREAM, state.uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        runCatching { context.startActivity(Intent.createChooser(i, "Share video")) }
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
