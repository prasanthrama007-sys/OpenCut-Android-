package com.opencut.editor

import android.app.Application
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.opencut.editor.media.BeatDetector
import com.opencut.editor.media.Captions
import com.opencut.editor.media.ExportOptions
import com.opencut.editor.media.MediaProbe
import com.opencut.editor.media.PreviewController
import com.opencut.editor.media.Reverser
import com.opencut.editor.media.SoundFx
import com.opencut.editor.media.VideoExporter
import com.opencut.editor.model.Aspect
import com.opencut.editor.model.AudioTrack
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.OverlayItem
import com.opencut.editor.model.Project
import com.opencut.editor.model.ProjectRepository
import com.opencut.editor.model.Templates
import com.opencut.editor.model.TextItem
import com.opencut.editor.model.newId
import com.opencut.editor.update.AppSettings
import com.opencut.editor.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Panel {
    TRIM, SPEED, VOLUME, FILTERS, ADJUST, EFFECTS, ANIMATION, TRANSITION, TEXT, STICKERS, OVERLAY,
    CAPTIONS, CANVAS, AUDIO, SFX, TEMPLATES, CHROMA
}

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val latest: String) : UpdateState
    data class Available(val release: Updater.Release) : UpdateState
    data class Downloading(val release: Updater.Release, val progress: Int) : UpdateState
    data class Ready(val release: Updater.Release, val file: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val progress: Int) : ExportState
    data class Done(val uri: Uri, val mime: String) : ExportState
    data class Failed(val message: String) : ExportState
}

class EditorViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = ProjectRepository(app)
    val settings = AppSettings(app)

    private val _update = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _update.asStateFlow()
    @Volatile private var cancelDownload = false
    val preview = PreviewController(app)
    private val exporter = VideoExporter(app)

    private val _projects = MutableStateFlow<List<Project>>(emptyList())
    val projects: StateFlow<List<Project>> = _projects.asStateFlow()

    private val _project = MutableStateFlow<Project?>(null)
    val project: StateFlow<Project?> = _project.asStateFlow()

    private val _selected = MutableStateFlow<String?>(null)
    val selectedClipId: StateFlow<String?> = _selected.asStateFlow()

    private val _selectedAudio = MutableStateFlow<String?>(null)
    val selectedAudioId: StateFlow<String?> = _selectedAudio.asStateFlow()

    private val _panel = MutableStateFlow<Panel?>(null)
    val panel: StateFlow<Panel?> = _panel.asStateFlow()

    private val _editingTextId = MutableStateFlow<String?>(null)
    val editingTextId: StateFlow<String?> = _editingTextId.asStateFlow()

    private val _editingOverlayId = MutableStateFlow<String?>(null)
    val editingOverlayId: StateFlow<String?> = _editingOverlayId.asStateFlow()

    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()
    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private val _busy = MutableStateFlow<String?>(null)
    /** Non-null while a long task runs; the text describes it. */
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _showExport = MutableStateFlow(false)
    val showExport: StateFlow<Boolean> = _showExport.asStateFlow()

    private val _export = MutableStateFlow<ExportState>(ExportState.Idle)
    val exportState: StateFlow<ExportState> = _export.asStateFlow()

    private val _recording = MutableStateFlow(false)
    val recording: StateFlow<Boolean> = _recording.asStateFlow()

    private val undoStack = ArrayList<Project>()
    private val redoStack = ArrayList<Project>()
    private var pending: Project? = null
    private var saveJob: Job? = null
    private var ticker: Job? = null
    private var recorder: MediaRecorder? = null
    private var recordFile: File? = null
    private var recordStartMs = 0L

    // ---------------------------------------------------------------- projects

    private fun probe(uri: Uri): Clip? {
        val c = MediaProbe.toClip(getApplication(), uri) ?: return null
        return if (c.type == ClipType.IMAGE) c.copy(trimStartMs = 0, trimEndMs = settings.photoDurationMs) else c
    }

    // ---------------------------------------------------------------- updates

    /** Checks GitHub for a newer release. Silent checks respect the auto-check setting and a 6 h interval. */
    fun checkForUpdates(manual: Boolean) {
        if (!manual) {
            if (!settings.autoCheckUpdates) return
            if (System.currentTimeMillis() - settings.lastUpdateCheck < 6 * 3600_000L) return
        }
        val st = _update.value
        if (st is UpdateState.Checking || st is UpdateState.Downloading) return
        _update.value = UpdateState.Checking
        viewModelScope.launch {
            try {
                val r = withContext(Dispatchers.IO) { Updater.fetchLatest() }
                settings.lastUpdateCheck = System.currentTimeMillis()
                _update.value = when {
                    r == null -> UpdateState.Error("No downloadable release found")
                    Updater.isNewer(r) && (manual || settings.skippedVersion != r.versionCode) -> UpdateState.Available(r)
                    else -> UpdateState.UpToDate(r.tag)
                }
            } catch (e: Exception) {
                _update.value = if (manual) UpdateState.Error(e.message ?: "Could not reach GitHub") else UpdateState.Idle
            }
        }
    }

    fun skipUpdate(r: Updater.Release) {
        settings.skippedVersion = r.versionCode
        _update.value = UpdateState.Idle
    }

    fun downloadUpdate(r: Updater.Release) {
        cancelDownload = false
        _update.value = UpdateState.Downloading(r, 0)
        viewModelScope.launch {
            try {
                val f = withContext(Dispatchers.IO) {
                    Updater.download(getApplication(), r, { p ->
                        viewModelScope.launch(Dispatchers.Main) {
                            if (_update.value is UpdateState.Downloading) _update.value = UpdateState.Downloading(r, p)
                        }
                    }, { cancelDownload })
                }
                _update.value = UpdateState.Ready(r, f)
                installUpdate()
            } catch (e: Exception) {
                _update.value = if (cancelDownload) UpdateState.Available(r) else UpdateState.Error(e.message ?: "Download failed")
            }
        }
    }

    fun cancelUpdateDownload() {
        cancelDownload = true
    }

    /** Returns false when the user must first allow installs from OpenCut. */
    fun installUpdate(): Boolean {
        val st = _update.value as? UpdateState.Ready ?: return true
        val ctx = getApplication<Application>()
        if (!Updater.canInstall(ctx)) {
            toast("Allow OpenCut to install updates, then tap Install again")
            Updater.openInstallPermissionSettings(ctx)
            return false
        }
        return try {
            Updater.install(ctx, st.file)
            true
        } catch (e: Exception) {
            toast("Could not open the installer: ${e.message}")
            false
        }
    }

    fun refreshProjects() {
        viewModelScope.launch {
            _projects.value = withContext(Dispatchers.IO) { repo.list() }
        }
    }

    fun createProject(uris: List<Uri>, onCreated: (String) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _busy.value = "Importing…"
            val clips = withContext(Dispatchers.IO) { uris.mapNotNull { probe(it) } }
            _busy.value = null
            if (clips.isEmpty()) {
                toast("Could not read the selected media")
                return@launch
            }
            val name = "Project " + SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date())
            val aspect = runCatching { Aspect.valueOf(settings.defaultAspect) }.getOrDefault(Aspect.R9_16)
            val p = Project(name = name, clips = clips, aspect = aspect)
            withContext(Dispatchers.IO) { repo.save(p) }
            onCreated(p.id)
        }
    }

    fun deleteProject(id: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { repo.delete(id) }
            refreshProjects()
        }
    }

    fun renameProject(id: String, name: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                repo.load(id)?.let { repo.save(it.copy(name = name.ifBlank { it.name })) }
            }
            refreshProjects()
        }
    }

    fun renameCurrent(name: String) {
        if (name.isBlank()) return
        mutate { it.copy(name = name) }
    }

    fun open(id: String) {
        if (_project.value?.id == id) return
        viewModelScope.launch {
            val p = withContext(Dispatchers.IO) { repo.load(id) }
            if (p == null) {
                toast("Project not found")
                return@launch
            }
            undoStack.clear()
            redoStack.clear()
            pending = null
            updateUndoFlags()
            _selected.value = null
            _selectedAudio.value = null
            _panel.value = null
            _editingTextId.value = null
            _editingOverlayId.value = null
            _export.value = ExportState.Idle
            _project.value = p
            preview.update(p, immediate = true)
            preview.seekGlobal(0)
            startTicker()
        }
    }

    fun close() {
        if (_recording.value) stopRecording()
        ticker?.cancel()
        preview.pause()
        val p = _project.value
        if (p != null) {
            saveJob?.cancel()
            viewModelScope.launch(Dispatchers.IO) { repo.save(p) }
        }
        _project.value = null
        preview.clear()
        refreshProjects()
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = viewModelScope.launch {
            while (isActive) {
                val pos = preview.currentGlobalMs()
                _position.value = pos
                _playing.value = preview.player.isPlaying
                preview.tick(pos)
                delay(40)
            }
        }
    }

    // ---------------------------------------------------------------- editing core

    private fun mutate(record: Boolean = true, block: (Project) -> Project) {
        val cur = _project.value ?: return
        val next = block(cur).copy(updatedAt = System.currentTimeMillis())
        if (record) {
            undoStack.add(pending ?: cur)
            pending = null
            redoStack.clear()
        } else if (pending == null) {
            pending = cur
        }
        while (undoStack.size > 60) undoStack.removeAt(0)
        setProject(next)
    }

    /** Finishes a continuous edit (slider drag) as a single undo step. */
    fun commit() {
        val p = pending ?: return
        undoStack.add(p)
        pending = null
        redoStack.clear()
        updateUndoFlags()
    }

    private val clipPanels = setOf(
        Panel.TRIM, Panel.SPEED, Panel.VOLUME, Panel.FILTERS, Panel.ADJUST, Panel.EFFECTS, Panel.ANIMATION,
        Panel.TRANSITION, Panel.CHROMA, Panel.TEXT, Panel.OVERLAY,
    )

    private fun setProject(p: Project) {
        _project.value = p
        if (_selected.value != null && p.clips.none { it.id == _selected.value }) {
            _selected.value = null
            if (_panel.value in clipPanels) _panel.value = null
        }
        if (_selectedAudio.value != null && p.audio.none { it.id == _selectedAudio.value }) _selectedAudio.value = null
        if (_editingTextId.value != null && p.texts.none { it.id == _editingTextId.value }) {
            _editingTextId.value = null
            if (_panel.value == Panel.TEXT) _panel.value = null
        }
        if (_editingOverlayId.value != null && p.overlays.none { it.id == _editingOverlayId.value }) _editingOverlayId.value = null
        preview.update(p)
        persist(p)
        updateUndoFlags()
    }

    private fun persist(p: Project) {
        saveJob?.cancel()
        saveJob = viewModelScope.launch(Dispatchers.IO) {
            delay(400)
            repo.save(p)
        }
    }

    private fun updateUndoFlags() {
        _canUndo.value = undoStack.isNotEmpty() || pending != null
        _canRedo.value = redoStack.isNotEmpty()
    }

    fun undo() {
        commit()
        val cur = _project.value ?: return
        if (undoStack.isEmpty()) return
        redoStack.add(cur)
        setProject(undoStack.removeAt(undoStack.lastIndex))
    }

    fun redo() {
        val cur = _project.value ?: return
        if (redoStack.isEmpty()) return
        undoStack.add(cur)
        setProject(redoStack.removeAt(redoStack.lastIndex))
    }

    fun toast(msg: String) {
        _message.value = msg
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun runBusy(label: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            preview.pause()
            _busy.value = label
            try {
                block()
            } catch (e: Exception) {
                toast(e.message ?: "Something went wrong")
            } finally {
                _busy.value = null
            }
        }
    }

    private fun setBusyText(text: String) {
        viewModelScope.launch(Dispatchers.Main) { if (_busy.value != null) _busy.value = text }
    }

    // ---------------------------------------------------------------- playback

    fun togglePlay() {
        if (preview.player.isPlaying) preview.pause() else preview.play()
    }

    fun pause() = preview.pause()

    fun seekGlobal(ms: Long) {
        val total = _project.value?.durationMs ?: 0L
        val t = ms.coerceIn(0L, (total - 1).coerceAtLeast(0L))
        preview.seekGlobal(t)
        _position.value = t
    }

    // ---------------------------------------------------------------- selection & panels

    fun select(id: String?) {
        _selected.value = if (_selected.value == id) null else id
        _selectedAudio.value = null
        _editingTextId.value = null
        _editingOverlayId.value = null
        if (_panel.value in clipPanels) _panel.value = null
    }

    fun selectAudio(id: String?) {
        _selectedAudio.value = id
        _selected.value = null
        _editingTextId.value = null
        _editingOverlayId.value = null
        _panel.value = if (id != null) Panel.AUDIO else null
    }

    fun selectText(id: String?) {
        _selected.value = null
        _selectedAudio.value = null
        _editingOverlayId.value = null
        _editingTextId.value = id
        _panel.value = if (id != null) Panel.TEXT else null
    }

    fun selectOverlay(id: String?) {
        _selected.value = null
        _selectedAudio.value = null
        _editingTextId.value = null
        _editingOverlayId.value = id
        _panel.value = if (id != null) Panel.OVERLAY else null
    }

    fun openPanel(panel: Panel) {
        _panel.value = if (_panel.value == panel) null else panel
    }

    fun closePanel() {
        _panel.value = null
        _editingTextId.value = null
        _editingOverlayId.value = null
        commit()
    }

    fun clipAtPlayhead(): Clip? {
        val p = _project.value ?: return null
        val loc = p.locate(_position.value) ?: return p.clips.lastOrNull()
        return p.clips[loc.index]
    }

    /** Selects the clip under the playhead (if nothing is selected) and returns it. */
    fun ensureSelection(): Clip? {
        val p = _project.value ?: return null
        val sel = p.clips.firstOrNull { it.id == _selected.value }
        if (sel != null) return sel
        val c = clipAtPlayhead() ?: return null
        _selected.value = c.id
        return c
    }

    /** Selects clip [index] and opens the transition panel for the cut before it. */
    fun editTransition(index: Int) {
        val p = _project.value ?: return
        val c = p.clips.getOrNull(index) ?: return
        _selected.value = c.id
        _selectedAudio.value = null
        _panel.value = Panel.TRANSITION
    }

    // ---------------------------------------------------------------- clip operations

    fun addMedia(uris: List<Uri>) {
        if (uris.isEmpty() || _project.value == null) return
        runBusy("Importing…") {
            val newClips = withContext(Dispatchers.IO) { uris.mapNotNull { probe(it) } }
            if (newClips.isEmpty()) {
                toast("Could not read the selected media")
                return@runBusy
            }
            val sel = _selected.value
            mutate { pr ->
                val i = pr.clips.indexOfFirst { it.id == sel }
                val at = if (i < 0) pr.clips.size else i + 1
                pr.copy(clips = pr.clips.toMutableList().apply { addAll(at, newClips) })
            }
        }
    }

    fun updateClip(id: String, record: Boolean = true, f: (Clip) -> Clip) {
        mutate(record) { pr -> pr.copy(clips = pr.clips.map { if (it.id == id) f(it) else it }) }
    }

    fun updateAllClips(f: (Clip) -> Clip) {
        mutate { pr -> pr.copy(clips = pr.clips.map(f)) }
    }

    private fun copyClip(c: Clip): Clip = c.copy(
        id = newId(),
        texts = c.texts.map { it.copy(id = newId()) },
        overlays = c.overlays.map { it.copy(id = newId()) },
    )

    fun split() {
        val p = _project.value ?: return
        val loc = p.locate(_position.value)
        if (loc == null) {
            toast("Move the playhead over a clip to split")
            return
        }
        val c = p.clips[loc.index]
        val cut = loc.mediaMs
        if (cut - c.trimStartMs < 100 || c.trimEndMs - cut < 100) {
            toast("Too close to the clip edge")
            return
        }
        val local = loc.localMs
        // Text and overlay layers keep their place on the timeline.
        val a = c.copy(
            trimEndMs = cut,
            speedCurve = "none",
            transitionIn = c.transitionIn,
            animOut = "none",
            fadeOutMs = 0,
            texts = c.texts.filter { it.startMs < local }.map { if (it.endMs < 0 || it.endMs > local) it.copy(endMs = local) else it },
            overlays = c.overlays.filter { it.startMs < local }.map { if (it.endMs < 0 || it.endMs > local) it.copy(endMs = local) else it },
        )
        val b = copyClip(c).copy(
            trimStartMs = cut,
            speedCurve = "none",
            transitionIn = "none",
            animIn = "none",
            fadeInMs = 0,
            texts = c.texts.filter { it.endMs < 0 || it.endMs > local }
                .map { it.copy(id = newId(), startMs = (it.startMs - local).coerceAtLeast(0), endMs = if (it.endMs < 0) -1 else it.endMs - local) },
            overlays = c.overlays.filter { it.endMs < 0 || it.endMs > local }
                .map { it.copy(id = newId(), startMs = (it.startMs - local).coerceAtLeast(0), endMs = if (it.endMs < 0) -1 else it.endMs - local) },
        )
        mutate { pr -> pr.copy(clips = pr.clips.toMutableList().apply { set(loc.index, a); add(loc.index + 1, b) }) }
        _selected.value = b.id
    }

    fun deleteSelected() {
        val id = _selected.value ?: return
        mutate { pr -> pr.copy(clips = pr.clips.filterNot { it.id == id }) }
        _selected.value = null
        _panel.value = null
    }

    fun duplicateSelected() {
        val id = _selected.value ?: return
        var newSel: String? = null
        mutate { pr ->
            val i = pr.clips.indexOfFirst { it.id == id }
            if (i < 0) return@mutate pr
            val copy = copyClip(pr.clips[i])
            newSel = copy.id
            pr.copy(clips = pr.clips.toMutableList().apply { add(i + 1, copy) })
        }
        newSel?.let { _selected.value = it }
    }

    fun moveSelected(delta: Int) {
        val id = _selected.value ?: return
        mutate { pr ->
            val list = pr.clips.toMutableList()
            val i = list.indexOfFirst { it.id == id }
            val j = i + delta
            if (i < 0 || j < 0 || j >= list.size) return@mutate pr
            val c = list.removeAt(i)
            list.add(j, c)
            pr.copy(clips = list)
        }
    }

    fun freezeFrame() {
        val p = _project.value ?: return
        val loc = p.locate(_position.value) ?: return
        val c = p.clips[loc.index]
        if (c.type != ClipType.VIDEO) {
            toast("Freeze frame works on video clips")
            return
        }
        val cut = loc.mediaMs
        runBusy("Grabbing frame…") {
            val frameUri = withContext(Dispatchers.IO) { MediaProbe.extractFrame(getApplication(), c.uri, cut) }
            if (frameUri == null) {
                toast("Could not grab that frame")
                return@runBusy
            }
            var freezeId: String? = null
            mutate { pr ->
                val list = pr.clips.toMutableList()
                val i = list.indexOfFirst { it.id == c.id }
                if (i < 0) return@mutate pr
                val cur = list[i]
                val freeze = Clip(
                    uri = frameUri,
                    type = ClipType.IMAGE,
                    sourceDurationMs = MediaProbe.IMAGE_SOURCE_DURATION_MS,
                    trimStartMs = 0,
                    trimEndMs = MediaProbe.DEFAULT_IMAGE_MS,
                    srcW = cur.srcW,
                    srcH = cur.srcH,
                    rotation = cur.rotation,
                    flipH = cur.flipH,
                    flipV = cur.flipV,
                    fill = cur.fill,
                    filter = cur.filter,
                    brightness = cur.brightness,
                    contrast = cur.contrast,
                    saturation = cur.saturation,
                    effect = cur.effect,
                    effectAmount = cur.effectAmount,
                )
                freezeId = freeze.id
                if (cut - cur.trimStartMs >= 100 && cur.trimEndMs - cut >= 100) {
                    list[i] = cur.copy(trimEndMs = cut, speedCurve = "none")
                    list.add(i + 1, freeze)
                    list.add(i + 2, copyClip(cur).copy(trimStartMs = cut, speedCurve = "none", transitionIn = "none", texts = emptyList(), overlays = emptyList()))
                } else {
                    list.add(i + 1, freeze)
                }
                pr.copy(clips = list)
            }
            freezeId?.let { _selected.value = it }
        }
    }

    fun rotateSelected() {
        val id = _selected.value ?: return
        updateClip(id) { it.copy(rotation = (it.rotation + 90) % 360) }
    }

    fun reverseSelected() {
        val c = selectedClip() ?: return
        if (c.type != ClipType.VIDEO) {
            toast("Reverse works on video clips")
            return
        }
        if (c.mediaDurationMs > 60_000) {
            toast("Reverse works on clips up to 60 s — split or trim it first")
            return
        }
        runBusy("Reversing… 0%") {
            val result = withContext(Dispatchers.IO) {
                Reverser.reverse(getApplication(), c) { p -> setBusyText("Reversing… $p%") }
            }
            if (result == null) {
                toast("This video could not be reversed on your phone")
                return@runBusy
            }
            val (uri, dur) = result
            updateClip(c.id) {
                it.copy(
                    uri = uri, sourceDurationMs = dur, trimStartMs = 0, trimEndMs = dur, reversed = !it.reversed,
                    speedCurve = "none", muted = true,
                )
            }
            toast("Clip reversed (reversed clips are silent)")
        }
    }

    fun extractAudio() {
        val c = selectedClip() ?: return
        if (c.type != ClipType.VIDEO) return
        val p = _project.value ?: return
        val idx = p.clips.indexOfFirst { it.id == c.id }
        val track = AudioTrack(
            uri = c.uri,
            name = "Audio from clip ${idx + 1}",
            kind = "extracted",
            sourceDurationMs = c.sourceDurationMs,
            trimStartMs = c.trimStartMs,
            trimEndMs = c.trimEndMs,
            startAtMs = p.clipStartMs(idx),
            volume = c.volume.coerceAtMost(1f),
        )
        mutate { pr ->
            pr.copy(
                clips = pr.clips.map { if (it.id == c.id) it.copy(muted = true) else it },
                audio = pr.audio + track,
            )
        }
        toast("Audio extracted to its own track")
    }

    fun setAspect(a: Aspect) = mutate { it.copy(aspect = a) }

    fun setBackground(bg: String) = mutate { it.copy(background = bg) }

    fun setBlur(v: Float, record: Boolean) = mutate(record) { it.copy(blur = v) }

    fun applyTemplate(id: String) {
        if (_project.value?.clips.isNullOrEmpty()) return
        mutate { Templates.apply(id, it).liftLayers() }
        toast("Template applied — undo to revert")
    }

    fun selectedClip(): Clip? {
        val p = _project.value ?: return null
        return p.clips.firstOrNull { it.id == _selected.value }
    }

    // ---------------------------------------------------------------- text & stickers (free timeline layers)

    /** A new layer starts at the playhead and lasts the default length (clamped to the video). */
    private fun layerWindow(lengthMs: Long): Pair<Long, Long> {
        val total = _project.value?.durationMs ?: 0L
        if (total <= 0) return Pair(0L, lengthMs)
        val start = _position.value.coerceIn(0L, (total - 300).coerceAtLeast(0L))
        val end = (start + lengthMs).coerceAtMost(total).coerceAtLeast(start + 300)
        return Pair(start, end)
    }

    fun startEditingText(id: String?) {
        _editingTextId.value = id
    }

    fun addText(text: String = "Your text", size: Float = 0.06f, bold: Boolean = true): String? {
        if (_project.value?.clips.isNullOrEmpty()) {
            toast("Add a clip first")
            return null
        }
        val (s0, e0) = layerWindow(settings.textDurationMs)
        val t = TextItem(text = text, size = size, bold = bold, shadow = true, startMs = s0, endMs = e0)
        mutate { it.copy(texts = it.texts + t) }
        selectText(t.id)
        return t.id
    }

    fun addSticker(emoji: String) {
        if (_project.value?.clips.isNullOrEmpty()) {
            toast("Add a clip first")
            return
        }
        val (s0, e0) = layerWindow(settings.textDurationMs)
        val t = TextItem(text = emoji, size = 0.12f, bold = false, y = 0.3f, kind = "sticker", startMs = s0, endMs = e0)
        mutate { it.copy(texts = it.texts + t) }
        _editingTextId.value = t.id
    }

    fun updateText(textId: String, record: Boolean = true, f: (TextItem) -> TextItem) {
        mutate(record) { pr -> pr.copy(texts = pr.texts.map { if (it.id == textId) f(it) else it }) }
    }

    fun deleteText(textId: String) {
        mutate { pr -> pr.copy(texts = pr.texts.filterNot { it.id == textId }) }
        if (_editingTextId.value == textId) {
            _editingTextId.value = null
            if (_panel.value == Panel.TEXT) _panel.value = null
        }
    }

    fun duplicateText(textId: String) {
        val t = _project.value?.texts?.firstOrNull { it.id == textId } ?: return
        val len = (if (t.endMs < 0) 3000 else t.endMs - t.startMs).coerceAtLeast(300)
        val total = _project.value?.durationMs ?: return
        val start = (t.endMs.coerceAtLeast(t.startMs)).coerceAtMost((total - 300).coerceAtLeast(0))
        val copy = t.copy(id = newId(), startMs = start, endMs = (start + len).coerceAtMost(total))
        mutate { it.copy(texts = it.texts + copy) }
        selectText(copy.id)
    }

    /** Makes a text layer cover the whole video. */
    fun textWholeVideo(textId: String) {
        val total = _project.value?.durationMs ?: return
        updateText(textId) { it.copy(startMs = 0, endMs = total) }
        toast("Text now shows for the whole video")
    }

    /** Copies the style (font, colour, size, effects) of one text layer to every text layer. */
    fun textStyleToAll(src: TextItem) {
        mutate { pr ->
            pr.copy(texts = pr.texts.map {
                if (it.kind == "sticker") it else it.copy(
                    color = src.color, size = src.size, bold = src.bold, background = src.background,
                    font = src.font, outline = src.outline, shadow = src.shadow, anim = src.anim,
                )
            })
        }
        toast("Style applied to all text")
    }

    /** Moves / resizes a layer on the timeline. */
    fun moveTextOnTimeline(id: String, deltaStart: Long, deltaEnd: Long) {
        val total = _project.value?.durationMs ?: return
        updateText(id, record = false) { t ->
            val end0 = if (t.endMs < 0) total else t.endMs
            moveWindow(t.startMs, end0, deltaStart, deltaEnd, total).let { (a, b) -> t.copy(startMs = a, endMs = b) }
        }
    }

    fun moveOverlayOnTimeline(id: String, deltaStart: Long, deltaEnd: Long) {
        val total = _project.value?.durationMs ?: return
        updateOverlay(id, record = false) { o ->
            val end0 = if (o.endMs < 0) total else o.endMs
            moveWindow(o.startMs, end0, deltaStart, deltaEnd, total).let { (a, b) -> o.copy(startMs = a, endMs = b) }
        }
    }

    private fun moveWindow(start: Long, end: Long, ds: Long, de: Long, total: Long): Pair<Long, Long> {
        val len = end - start
        return if (ds == de) {
            val ns = (start + ds).coerceIn(0L, (total - len).coerceAtLeast(0L))
            Pair(ns, ns + len)
        } else {
            val ns = (start + ds).coerceIn(0L, end - 200)
            val ne = (end + de).coerceIn(ns + 200, maxOf(total, ns + 200))
            Pair(ns, ne)
        }
    }

    // ---------------------------------------------------------------- overlays (picture in picture)

    fun startEditingOverlay(id: String?) {
        _editingOverlayId.value = id
    }

    fun addOverlay(uri: Uri) {
        val p = _project.value ?: return
        if (p.clips.isEmpty()) {
            toast("Add a clip first")
            return
        }
        runBusy("Adding overlay…") {
            val o = withContext(Dispatchers.IO) { MediaProbe.toOverlay(getApplication(), uri) }
            if (o == null) {
                toast("Could not read that file")
                return@runBusy
            }
            val len = if (o.type == ClipType.VIDEO) o.srcDurationMs else settings.photoDurationMs
            val (s0, e0) = layerWindow(len)
            val item = o.copy(startMs = s0, endMs = e0)
            mutate { it.copy(overlays = it.overlays + item) }
            selectOverlay(item.id)
        }
    }

    fun updateOverlay(overlayId: String, record: Boolean = true, f: (OverlayItem) -> OverlayItem) {
        mutate(record) { pr -> pr.copy(overlays = pr.overlays.map { if (it.id == overlayId) f(it) else it }) }
    }

    fun deleteOverlay(overlayId: String) {
        mutate { pr -> pr.copy(overlays = pr.overlays.filterNot { it.id == overlayId }) }
        if (_editingOverlayId.value == overlayId) {
            _editingOverlayId.value = null
            if (_panel.value == Panel.OVERLAY) _panel.value = null
        }
    }

    /** Turns a main-track clip into an overlay layer above the previous clip (for green-screen footage). */
    fun clipToOverlay() {
        val p = _project.value ?: return
        val c = selectedClip() ?: return
        val idx = p.clips.indexOfFirst { it.id == c.id }
        if (idx <= 0) {
            toast("Put another clip before this one to use it as the background")
            return
        }
        val start = p.clipStartMs(idx - 1)
        val o = OverlayItem(
            uri = c.uri, type = c.type, srcW = c.srcW, srcH = c.srcH,
            srcDurationMs = if (c.type == ClipType.VIDEO) c.sourceDurationMs else 0,
            x = 0f, y = 0f, scale = 1f, chroma = true, keyColor = c.keyColor,
            startMs = start, endMs = start + minOf(c.mediaDurationMs, p.clips[idx - 1].durationMs),
        )
        mutate { pr -> pr.copy(clips = pr.clips.filterNot { it.id == c.id }, overlays = pr.overlays + o) }
        selectOverlay(o.id)
        toast("Clip moved to an overlay with chroma key")
    }

    // ---------------------------------------------------------------- captions

    fun isCaptionModelInstalled(lang: Captions.Lang) = Captions.isInstalled(getApplication(), lang)

    fun autoCaptions(lang: Captions.Lang, style: TextItem, replaceExisting: Boolean) {
        val p = _project.value ?: return
        val videoClips = p.clips.filter { it.type == ClipType.VIDEO && !it.muted }
        if (videoClips.isEmpty()) {
            toast("Captions need a video clip with sound")
            return
        }
        runBusy("Preparing speech model…") {
            val ctx = getApplication<Application>()
            if (!Captions.isInstalled(ctx, lang)) {
                withContext(Dispatchers.IO) {
                    Captions.download(ctx, lang) { pct -> setBusyText("Downloading ${lang.name} model… $pct%") }
                }
            }
            val results = HashMap<String, List<TextItem>>()
            for ((n, c) in videoClips.withIndex()) {
                val items = withContext(Dispatchers.IO) {
                    Captions.transcribe(ctx, lang, c, style) { pct ->
                        setBusyText("Captioning clip ${n + 1}/${videoClips.size}… $pct%")
                    }
                }
                results[c.id] = items
            }
            val count = results.values.sumOf { it.size }
            if (count == 0) {
                toast("No speech was recognised")
                return@runBusy
            }
            mutate { pr ->
                val add = ArrayList<TextItem>()
                pr.clips.forEachIndexed { i, c ->
                    val start = pr.clipStartMs(i)
                    results[c.id]?.forEach { t -> add.add(t.copy(startMs = start + t.startMs, endMs = start + t.endMs, kind = "caption")) }
                }
                val keep = if (replaceExisting) pr.texts.filterNot { isCaption(it) } else pr.texts
                pr.copy(texts = keep + add)
            }
            toast("Added $count captions")
        }
    }

    private fun isCaption(t: TextItem) = t.kind == "caption"

    fun removeCaptions() {
        mutate { pr -> pr.copy(texts = pr.texts.filterNot { isCaption(it) }) }
    }

    // ---------------------------------------------------------------- audio tracks

    fun addAudio(uri: Uri, kind: String = "music") {
        val p = _project.value ?: return
        runBusy("Adding audio…") {
            val start = if (kind == "music") 0L else _position.value
            val t = withContext(Dispatchers.IO) {
                MediaProbe.toAudioTrack(getApplication(), uri, kind, start, loop = kind == "music" && p.audio.none { it.kind == "music" })
            }
            if (t == null) {
                toast("Could not read that audio file")
                return@runBusy
            }
            mutate { it.copy(audio = it.audio + t) }
            selectAudio(t.id)
        }
    }

    fun addSoundEffect(id: String) {
        val p = _project.value ?: return
        runBusy("Adding sound…") {
            val f = withContext(Dispatchers.IO) { SoundFx.create(getApplication(), id) }
            val dur = withContext(Dispatchers.IO) { MediaProbe.durationMs(getApplication(), Uri.fromFile(f)) }.coerceAtLeast(100)
            val name = SoundFx.effects.firstOrNull { it.id == id }?.name ?: "Sound"
            val t = AudioTrack(
                uri = Uri.fromFile(f).toString(), name = name, kind = "sfx", sourceDurationMs = dur,
                trimEndMs = dur, startAtMs = _position.value.coerceAtMost((p.durationMs - 100).coerceAtLeast(0)), volume = 1f,
            )
            mutate { it.copy(audio = it.audio + t) }
            toast("$name added at the playhead")
        }
    }

    fun updateAudio(id: String, record: Boolean = true, f: (AudioTrack) -> AudioTrack) {
        mutate(record) { pr -> pr.copy(audio = pr.audio.map { if (it.id == id) f(it) else it }) }
    }

    fun removeAudio(id: String) {
        mutate { pr -> pr.copy(audio = pr.audio.filterNot { it.id == id }) }
        _selectedAudio.value = null
    }

    fun startRecording() {
        if (_recording.value || _project.value == null) return
        val ctx = getApplication<Application>()
        val dir = File(ctx.filesDir, "voice").apply { mkdirs() }
        val f = File(dir, "voice_${System.currentTimeMillis()}.m4a")
        try {
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(44100)
            r.setAudioEncodingBitRate(128_000)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            recordFile = f
            recordStartMs = _position.value
            _recording.value = true
            preview.muted = true
            preview.play()
        } catch (e: Exception) {
            toast("Could not start recording: ${e.message}")
        }
    }

    fun stopRecording() {
        val r = recorder ?: return
        recorder = null
        _recording.value = false
        preview.pause()
        preview.muted = false
        try {
            r.stop()
        } catch (_: Exception) {
        }
        r.release()
        val f = recordFile ?: return
        viewModelScope.launch {
            val dur = withContext(Dispatchers.IO) { MediaProbe.durationMs(getApplication(), Uri.fromFile(f)) }
            if (dur <= 0) {
                toast("Recording was too short")
                return@launch
            }
            val count = (_project.value?.audio?.count { it.kind == "voice" } ?: 0) + 1
            val t = AudioTrack(
                uri = Uri.fromFile(f).toString(), name = "Voiceover $count", kind = "voice",
                sourceDurationMs = dur, trimEndMs = dur, startAtMs = recordStartMs, volume = 1f,
            )
            mutate { it.copy(audio = it.audio + t) }
            selectAudio(t.id)
        }
    }

    fun detectBeats(trackId: String) {
        val t = _project.value?.audio?.firstOrNull { it.id == trackId } ?: return
        runBusy("Finding beats…") {
            val beats = withContext(Dispatchers.IO) { BeatDetector.detect(getApplication(), t.uri, t.sourceDurationMs) }
            if (beats.isEmpty()) {
                toast("No clear beats found")
                return@runBusy
            }
            updateAudio(trackId) { it.copy(beats = beats) }
            toast("Found ${beats.size} beats")
        }
    }

    /** Re-times the clips so every cut lands on a beat of the given track. */
    fun beatSync(trackId: String, everyN: Int) {
        val p = _project.value ?: return
        val t = p.audio.firstOrNull { it.id == trackId } ?: return
        if (t.beats.isEmpty()) {
            toast("Find beats first")
            return
        }
        // Beat times on the timeline (repeating when the track loops).
        val timeline = ArrayList<Long>()
        val horizon = p.durationMs * 3 + 60_000
        var loopStart = t.startAtMs
        do {
            for (b in t.beats) {
                if (b < t.trimStartMs || b >= t.trimEndMs) continue
                timeline.add(loopStart + (b - t.trimStartMs))
            }
            loopStart += t.lengthMs
        } while (t.loop && loopStart < horizon)
        val beats = timeline.filterIndexed { i, _ -> i % everyN.coerceAtLeast(1) == 0 }.sorted()
        if (beats.size < 2) {
            toast("Not enough beats in this track")
            return
        }
        mutate { pr ->
            var cursor = 0L
            val clips = pr.clips.map { c ->
                val target = beats.firstOrNull { it >= cursor + 300 } ?: return@map c.also { cursor += it.durationMs }
                val dur = target - cursor
                val updated = if (c.type == ClipType.IMAGE) {
                    c.copy(trimStartMs = 0, trimEndMs = dur)
                } else {
                    val media = (dur * c.speed).toLong()
                    val end = (c.trimStartMs + media).coerceAtMost(c.sourceDurationMs)
                    c.copy(speedCurve = "none", trimEndMs = end.coerceAtLeast(c.trimStartMs + 100))
                }
                cursor += updated.durationMs
                updated
            }
            pr.copy(clips = clips)
        }
        toast("Clips synced to the beat")
    }

    // ---------------------------------------------------------------- export

    fun openExport() {
        preview.pause()
        _export.value = ExportState.Idle
        _showExport.value = true
    }

    fun dismissExport() {
        if (_export.value is ExportState.Running) exporter.cancel()
        _export.value = ExportState.Idle
        _showExport.value = false
    }

    fun export(options: ExportOptions) {
        val p = _project.value ?: return
        commit()
        preview.pause()
        _export.value = ExportState.Running(0)
        exporter.start(
            project = p,
            options = options,
            onProgress = { _export.value = ExportState.Running(it) },
            onDone = { _export.value = ExportState.Done(it, VideoExporter.mimeFor(options.format)) },
            onFail = { _export.value = ExportState.Failed(it) },
        )
    }

    override fun onCleared() {
        exporter.cancel()
        recorder?.release()
        preview.release()
        super.onCleared()
    }
}
