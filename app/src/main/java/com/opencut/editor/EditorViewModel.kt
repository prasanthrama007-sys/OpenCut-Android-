package com.opencut.editor

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.opencut.editor.media.MediaProbe
import com.opencut.editor.media.PreviewController
import com.opencut.editor.media.VideoExporter
import com.opencut.editor.model.Aspect
import com.opencut.editor.model.Clip
import com.opencut.editor.model.ClipType
import com.opencut.editor.model.MusicTrack
import com.opencut.editor.model.Project
import com.opencut.editor.model.ProjectRepository
import com.opencut.editor.model.TextItem
import com.opencut.editor.model.newId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Panel { TRIM, SPEED, VOLUME, FILTERS, ADJUST, TEXT, STICKERS, CANVAS, AUDIO }

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val progress: Int) : ExportState
    data class Done(val uri: Uri) : ExportState
    data class Failed(val message: String) : ExportState
}

class EditorViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = ProjectRepository(app)
    val preview = PreviewController(app)
    private val exporter = VideoExporter(app)

    private val _projects = MutableStateFlow<List<Project>>(emptyList())
    val projects: StateFlow<List<Project>> = _projects.asStateFlow()

    private val _project = MutableStateFlow<Project?>(null)
    val project: StateFlow<Project?> = _project.asStateFlow()

    private val _selected = MutableStateFlow<String?>(null)
    val selectedClipId: StateFlow<String?> = _selected.asStateFlow()

    private val _panel = MutableStateFlow<Panel?>(null)
    val panel: StateFlow<Panel?> = _panel.asStateFlow()

    private val _editingTextId = MutableStateFlow<String?>(null)
    val editingTextId: StateFlow<String?> = _editingTextId.asStateFlow()

    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()

    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()
    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _showExport = MutableStateFlow(false)
    val showExport: StateFlow<Boolean> = _showExport.asStateFlow()

    private val _export = MutableStateFlow<ExportState>(ExportState.Idle)
    val exportState: StateFlow<ExportState> = _export.asStateFlow()

    private val undoStack = ArrayList<Project>()
    private val redoStack = ArrayList<Project>()
    private var pending: Project? = null
    private var saveJob: Job? = null
    private var ticker: Job? = null

    // ---------------------------------------------------------------- projects

    fun refreshProjects() {
        viewModelScope.launch {
            _projects.value = withContext(Dispatchers.IO) { repo.list() }
        }
    }

    fun createProject(uris: List<Uri>, onCreated: (String) -> Unit) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _busy.value = true
            val clips = withContext(Dispatchers.IO) { uris.mapNotNull { MediaProbe.toClip(getApplication(), it) } }
            _busy.value = false
            if (clips.isEmpty()) {
                toast("Could not read the selected media")
                return@launch
            }
            val name = "Project " + SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date())
            val p = Project(name = name, clips = clips)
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
            _panel.value = null
            _editingTextId.value = null
            _export.value = ExportState.Idle
            _project.value = p
            preview.update(p, immediate = true)
            preview.seekGlobal(0)
            startTicker()
        }
    }

    fun close() {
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
                _position.value = preview.currentGlobalMs()
                _playing.value = preview.player.isPlaying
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

    private fun setProject(p: Project) {
        _project.value = p
        if (_selected.value != null && p.clips.none { it.id == _selected.value }) {
            _selected.value = null
            if (_panel.value != Panel.CANVAS && _panel.value != Panel.AUDIO) _panel.value = null
        }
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
        _editingTextId.value = null
        val pnl = _panel.value
        if (pnl != null && pnl != Panel.CANVAS && pnl != Panel.AUDIO) _panel.value = null
    }

    fun openPanel(panel: Panel) {
        _panel.value = if (_panel.value == panel) null else panel
    }

    fun closePanel() {
        _panel.value = null
        _editingTextId.value = null
        commit()
    }

    fun clipAtPlayhead(): Clip? {
        val p = _project.value ?: return null
        val loc = p.locate(_position.value) ?: return p.clips.lastOrNull()
        return p.clips[loc.first]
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

    fun selectedClip(): Clip? {
        val p = _project.value ?: return null
        return p.clips.firstOrNull { it.id == _selected.value }
    }

    // ---------------------------------------------------------------- clip operations

    fun addMedia(uris: List<Uri>) {
        if (uris.isEmpty() || _project.value == null) return
        viewModelScope.launch {
            _busy.value = true
            val newClips = withContext(Dispatchers.IO) { uris.mapNotNull { MediaProbe.toClip(getApplication(), it) } }
            _busy.value = false
            if (newClips.isEmpty()) {
                toast("Could not read the selected media")
                return@launch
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

    private fun copyClip(c: Clip): Clip = c.copy(id = newId(), texts = c.texts.map { it.copy(id = newId()) })

    fun split() {
        val p = _project.value ?: return
        val loc = p.locate(_position.value)
        if (loc == null) {
            toast("Move the playhead over a clip to split")
            return
        }
        val (idx, local) = loc
        val c = p.clips[idx]
        val cut = c.trimStartMs + local
        if (cut - c.trimStartMs < 100 || c.trimEndMs - cut < 100) {
            toast("Too close to the clip edge")
            return
        }
        val a = c.copy(trimEndMs = cut)
        val b = copyClip(c).copy(trimStartMs = cut)
        mutate { pr -> pr.copy(clips = pr.clips.toMutableList().apply { set(idx, a); add(idx + 1, b) }) }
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
        val c = p.clips[loc.first]
        if (c.type != ClipType.VIDEO) {
            toast("Freeze frame works on video clips")
            return
        }
        val cut = c.trimStartMs + loc.second
        viewModelScope.launch {
            _busy.value = true
            val frameUri = withContext(Dispatchers.IO) { MediaProbe.extractFrame(getApplication(), c.uri, cut) }
            _busy.value = false
            if (frameUri == null) {
                toast("Could not grab that frame")
                return@launch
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
                    rotation = cur.rotation,
                    flipH = cur.flipH,
                    flipV = cur.flipV,
                    fill = cur.fill,
                    filter = cur.filter,
                    brightness = cur.brightness,
                    contrast = cur.contrast,
                    saturation = cur.saturation,
                )
                freezeId = freeze.id
                if (cut - cur.trimStartMs >= 100 && cur.trimEndMs - cut >= 100) {
                    list[i] = cur.copy(trimEndMs = cut)
                    list.add(i + 1, freeze)
                    list.add(i + 2, copyClip(cur).copy(trimStartMs = cut))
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

    fun setAspect(a: Aspect) = mutate { it.copy(aspect = a) }

    // ---------------------------------------------------------------- text & stickers

    fun startEditingText(id: String?) {
        _editingTextId.value = id
    }

    fun addText(text: String = "Your text", size: Float = 0.06f, bold: Boolean = true): String? {
        val clip = ensureSelection() ?: run {
            toast("Add a clip first")
            return null
        }
        val t = TextItem(text = text, size = size, bold = bold)
        updateClip(clip.id) { it.copy(texts = it.texts + t) }
        _editingTextId.value = t.id
        return t.id
    }

    fun addSticker(emoji: String) {
        val clip = ensureSelection() ?: run {
            toast("Add a clip first")
            return
        }
        val t = TextItem(text = emoji, size = 0.12f, bold = false, y = 0.3f)
        updateClip(clip.id) { it.copy(texts = it.texts + t) }
    }

    fun updateText(clipId: String, textId: String, record: Boolean = true, f: (TextItem) -> TextItem) {
        updateClip(clipId, record) { c -> c.copy(texts = c.texts.map { if (it.id == textId) f(it) else it }) }
    }

    fun deleteText(clipId: String, textId: String) {
        updateClip(clipId) { c -> c.copy(texts = c.texts.filterNot { it.id == textId }) }
        if (_editingTextId.value == textId) _editingTextId.value = null
    }

    /** Copies a text layer onto every other clip so it shows for the whole video. */
    fun textToAllClips(clipId: String, textId: String) {
        val p = _project.value ?: return
        val t = p.clips.firstOrNull { it.id == clipId }?.texts?.firstOrNull { it.id == textId } ?: return
        mutate { pr ->
            pr.copy(clips = pr.clips.map { c ->
                if (c.id == clipId) c else c.copy(texts = c.texts + t.copy(id = newId()))
            })
        }
        toast("Text added to all clips")
    }

    // ---------------------------------------------------------------- music

    fun setMusic(uri: Uri) {
        viewModelScope.launch {
            _busy.value = true
            val m = withContext(Dispatchers.IO) { MediaProbe.toMusic(getApplication(), uri) }
            _busy.value = false
            if (m == null) {
                toast("Could not read that audio file")
                return@launch
            }
            mutate { it.copy(music = m) }
        }
    }

    fun updateMusic(record: Boolean = true, f: (MusicTrack) -> MusicTrack) {
        mutate(record) { pr -> pr.copy(music = pr.music?.let(f)) }
    }

    fun removeMusic() = mutate { it.copy(music = null) }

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

    fun export(shortSide: Int) {
        val p = _project.value ?: return
        commit()
        preview.pause()
        _export.value = ExportState.Running(0)
        exporter.start(
            project = p,
            shortSide = shortSide,
            onProgress = { _export.value = ExportState.Running(it) },
            onDone = { _export.value = ExportState.Done(it) },
            onFail = { _export.value = ExportState.Failed(it) },
        )
    }

    override fun onCleared() {
        exporter.cancel()
        preview.release()
        super.onCleared()
    }
}
