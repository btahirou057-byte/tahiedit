package com.tahiedit.app.ui.editor

import android.app.Application
import android.net.Uri
import android.speech.tts.Voice
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tahiedit.app.ai.AutoEnhance
import com.tahiedit.app.ai.AutoMontage
import com.tahiedit.app.ai.BackgroundRemover
import com.tahiedit.app.ai.BeatDetector
import com.tahiedit.app.ai.NoiseReducer
import com.tahiedit.app.ai.SceneDetector
import com.tahiedit.app.ai.SpeechToText
import com.tahiedit.app.ai.TextToSpeechGen
import com.tahiedit.app.app
import com.tahiedit.app.engine.ExportManager
import com.tahiedit.app.engine.PreviewEngine
import com.tahiedit.app.media.MediaProbe
import com.tahiedit.app.media.SoundLibrary
import com.tahiedit.app.media.VoiceRecorder
import com.tahiedit.app.model.AspectRatio
import com.tahiedit.app.model.CanvasStyle
import com.tahiedit.app.model.Keyframe
import com.tahiedit.app.model.Transform
import com.tahiedit.app.model.interpolate
import com.tahiedit.app.model.AudioClip
import com.tahiedit.app.model.AudioKind
import com.tahiedit.app.model.Clip
import com.tahiedit.app.model.ClipAnimation
import com.tahiedit.app.model.ExportSettings
import com.tahiedit.app.model.Project
import com.tahiedit.app.model.SmartFx
import com.tahiedit.app.model.StickerOverlay
import com.tahiedit.app.model.TextAnim
import com.tahiedit.app.model.TextOverlay
import com.tahiedit.app.model.Transition
import com.tahiedit.app.model.TransitionType
import com.tahiedit.app.model.newId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

sealed interface Selection {
    data object None : Selection
    data class ClipSel(val id: String) : Selection
    data class TextSel(val id: String) : Selection
    data class StickerSel(val id: String) : Selection
    data class AudioSel(val id: String) : Selection
}

data class TaskState(
    val title: String,
    val progress: Float? = null,
    val detail: String = "",
)

class EditorViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx get() = getApplication<Application>()
    private val repo = app.app.repository

    private val _project = MutableStateFlow<Project?>(null)
    val project: StateFlow<Project?> = _project.asStateFlow()

    private val _selection = MutableStateFlow<Selection>(Selection.None)
    val selection: StateFlow<Selection> = _selection.asStateFlow()

    private val _task = MutableStateFlow<TaskState?>(null)
    val task: StateFlow<TaskState?> = _task.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val undoStack = ArrayDeque<Project>()
    private val redoStack = ArrayDeque<Project>()
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo
    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo

    val preview = PreviewEngine(app)
    val exporter = ExportManager(app)
    val recorder = VoiceRecorder(app)
    private var tts: TextToSpeechGen? = null

    private var saveJob: Job? = null
    private var taskJob: Job? = null
    @Volatile private var cancelRequested = false

    fun load(id: String) {
        if (_project.value?.id == id) return
        viewModelScope.launch {
            val p = repo.load(id)
            if (p == null) {
                _message.value = "Projet introuvable."
                return@launch
            }
            _project.value = p
            preview.update(p)
        }
    }

    fun clearMessage() { _message.value = null }
    fun toast(msg: String) { _message.value = msg }

    // ---------------------------------------------------------------- history & persistence

    /** Records the current state for undo, then applies [f]. */
    fun edit(record: Boolean = true, f: (Project) -> Project) {
        val cur = _project.value ?: return
        val next = f(cur)
        if (next == cur) return
        if (record) {
            undoStack.addLast(cur)
            if (undoStack.size > 60) undoStack.removeFirst()
            redoStack.clear()
        }
        _project.value = next
        onChanged(next)
    }

    /** Snapshot before a continuous gesture (drag/slider); follow with edit(record = false). */
    fun checkpoint() {
        val cur = _project.value ?: return
        if (undoStack.lastOrNull() == cur) return
        undoStack.addLast(cur)
        if (undoStack.size > 60) undoStack.removeFirst()
        redoStack.clear()
        updateHistoryFlags()
    }

    fun undo() {
        val cur = _project.value ?: return
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(cur)
        _project.value = prev
        validateSelection(prev)
        onChanged(prev)
    }

    fun redo() {
        val cur = _project.value ?: return
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(cur)
        _project.value = next
        validateSelection(next)
        onChanged(next)
    }

    private fun updateHistoryFlags() {
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    private fun onChanged(p: Project) {
        updateHistoryFlags()
        preview.update(p)
        if (preview.position.value > p.durationMs) preview.seekTo(p.durationMs)
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(900)
            repo.save(p)
        }
    }

    fun saveNow() {
        val p = _project.value ?: return
        saveJob?.cancel()
        viewModelScope.launch { repo.save(p) }
    }

    private fun validateSelection(p: Project) {
        val ok = when (val s = _selection.value) {
            is Selection.ClipSel -> p.clips.any { it.id == s.id }
            is Selection.TextSel -> p.texts.any { it.id == s.id }
            is Selection.StickerSel -> p.stickers.any { it.id == s.id }
            is Selection.AudioSel -> p.audio.any { it.id == s.id }
            Selection.None -> true
        }
        if (!ok) _selection.value = Selection.None
    }

    fun select(s: Selection) { _selection.value = s }

    private val _textEditRequest = MutableStateFlow(0)
    val textEditRequest: StateFlow<Int> = _textEditRequest
    fun requestTextEdit() { _textEditRequest.value++ }

    val position: Long get() = preview.position.value

    fun rename(name: String) = edit { it.copy(name = name.ifBlank { it.name }) }

    fun setAspect(a: AspectRatio) = edit { it.copy(aspect = a) }

    fun setExportSettings(s: ExportSettings) = edit(record = false) { it.copy(export = s) }

    // ---------------------------------------------------------------- clips

    fun selectedClip(): Clip? {
        val s = _selection.value as? Selection.ClipSel ?: return null
        return _project.value?.clips?.firstOrNull { it.id == s.id }
    }

    fun updateClip(id: String, record: Boolean = true, f: (Clip) -> Clip) =
        edit(record) { p -> p.copy(clips = p.clips.map { if (it.id == id) f(it) else it }) }

    /** Imports phone media and inserts it after the clip under the playhead. */
    fun addMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
        runTask("Importation", cancellable = false) {
            val clips = uris.mapIndexedNotNull { i, u ->
                _task.value = TaskState("Importation", i.toFloat() / uris.size, "${i + 1} / ${uris.size}")
                MediaProbe.clipFrom(ctx, u)
            }
            withContext(Dispatchers.Main) {
                if (clips.isEmpty()) {
                    toast("Aucun média lisible."); return@withContext
                }
                if (clips.size < uris.size) toast("${uris.size - clips.size} fichier(s) ignoré(s) : format non pris en charge.")
                edit { p ->
                    val at = p.clipAt(position)?.first?.plus(1) ?: p.clips.size
                    val list = p.clips.toMutableList()
                    list.addAll(at.coerceIn(0, list.size), clips)
                    p.copy(clips = list)
                }
                _selection.value = Selection.ClipSel(clips.first().id)
            }
        }
    }

    fun replaceClip(id: String, uri: Uri) {
        runTask("Remplacement", cancellable = false) {
            val c = MediaProbe.clipFrom(ctx, uri)
            withContext(Dispatchers.Main) {
                if (c == null) { toast("Média illisible."); return@withContext }
                updateClip(id) { old ->
                    if (c.isImage) c.copy(id = old.id, trimEndMs = old.durationMs, filter = old.filter, adjust = old.adjust, transitionOut = old.transitionOut, animation = old.animation, fit = old.fit)
                    else {
                        val len = minOf((old.durationMs * old.speed).toLong(), c.sourceDurationMs)
                        c.copy(id = old.id, trimStartMs = 0, trimEndMs = len, speed = old.speed, filter = old.filter, adjust = old.adjust, transitionOut = old.transitionOut, animation = old.animation, fit = old.fit, volume = old.volume)
                    }
                }
            }
        }
    }

    fun splitAtPlayhead() {
        val p = _project.value ?: return
        val pos = position
        when (val s = _selection.value) {
            is Selection.TextSel -> {
                val t = p.texts.firstOrNull { it.id == s.id } ?: return
                if (pos <= t.startMs + 100 || pos >= t.endMs - 100) return toast("Placez la tête de lecture sur le texte.")
                edit { it.copy(texts = it.texts.flatMap { x -> if (x.id == t.id) listOf(x.copy(endMs = pos), x.copy(id = newId(), startMs = pos)) else listOf(x) }) }
                return
            }
            is Selection.AudioSel -> {
                val a = p.audio.firstOrNull { it.id == s.id } ?: return
                if (pos <= a.startMs + 100 || pos >= a.endMs - 100) return toast("Placez la tête de lecture sur la piste audio.")
                val cut = a.trimStartMs + (pos - a.startMs)
                edit { it.copy(audio = it.audio.flatMap { x -> if (x.id == a.id) listOf(x.copy(trimEndMs = cut, fadeOutMs = 0), x.copy(id = newId(), startMs = pos, trimStartMs = cut, fadeInMs = 0)) else listOf(x) }) }
                return
            }
            else -> Unit
        }
        val (idx, local) = p.clipAt(pos) ?: return
        val c = p.clips[idx]
        if (local < 100 || local > c.durationMs - 100) return toast("Placez la tête de lecture à l'intérieur d'un clip.")
        val a: Clip
        val b: Clip
        if (c.isImage) {
            a = c.copy(trimEndMs = c.trimStartMs + local, transitionOut = Transition())
            b = c.copy(id = newId(), trimStartMs = 0, trimEndMs = c.durationMs - local, animation = ClipAnimation.NONE)
        } else {
            val cut = c.sourceTimeAt(local)
            a = c.copy(trimEndMs = cut, transitionOut = Transition())
            b = c.copy(id = newId(), trimStartMs = cut, animation = ClipAnimation.NONE)
        }
        edit { pr -> pr.copy(clips = pr.clips.toMutableList().apply { set(idx, a); add(idx + 1, b) }) }
        _selection.value = Selection.ClipSel(b.id)
    }

    fun deleteSelected() {
        when (val s = _selection.value) {
            is Selection.ClipSel -> edit { it.copy(clips = it.clips.filterNot { c -> c.id == s.id }) }
            is Selection.TextSel -> edit { it.copy(texts = it.texts.filterNot { c -> c.id == s.id }) }
            is Selection.StickerSel -> edit { it.copy(stickers = it.stickers.filterNot { c -> c.id == s.id }) }
            is Selection.AudioSel -> edit { it.copy(audio = it.audio.filterNot { c -> c.id == s.id }) }
            Selection.None -> return
        }
        _selection.value = Selection.None
    }

    fun duplicateSelected() {
        when (val s = _selection.value) {
            is Selection.ClipSel -> edit { p ->
                val i = p.clips.indexOfFirst { it.id == s.id }
                if (i < 0) p else p.copy(clips = p.clips.toMutableList().apply { add(i + 1, p.clips[i].copy(id = newId())) })
            }
            is Selection.TextSel -> edit { p ->
                val t = p.texts.firstOrNull { it.id == s.id } ?: return@edit p
                val d = t.endMs - t.startMs
                p.copy(texts = p.texts + t.copy(id = newId(), startMs = t.endMs, endMs = (t.endMs + d).coerceAtMost(p.durationMs)))
            }
            is Selection.StickerSel -> edit { p ->
                val t = p.stickers.firstOrNull { it.id == s.id } ?: return@edit p
                p.copy(stickers = p.stickers + t.copy(id = newId(), x = (t.x + 0.08f).coerceAtMost(0.95f), y = (t.y + 0.08f).coerceAtMost(0.95f)))
            }
            is Selection.AudioSel -> edit { p ->
                val a = p.audio.firstOrNull { it.id == s.id } ?: return@edit p
                p.copy(audio = p.audio + a.copy(id = newId(), startMs = a.endMs, lane = a.lane))
            }
            Selection.None -> Unit
        }
    }

    fun moveClip(from: Int, to: Int) = edit { p ->
        if (from !in p.clips.indices || to !in p.clips.indices || from == to) p
        else p.copy(clips = p.clips.toMutableList().apply { add(to, removeAt(from)) })
    }

    /** Joins a clip with the next one when they are consecutive parts of the same video. */
    fun mergeWithNext(id: String) {
        val p = _project.value ?: return
        val i = p.clips.indexOfFirst { it.id == id }
        val a = p.clips.getOrNull(i) ?: return
        val b = p.clips.getOrNull(i + 1) ?: return toast("Aucun clip après celui-ci.")
        if (a.uri != b.uri || a.isImage || kotlin.math.abs(a.trimEndMs - b.trimStartMs) > 100 || a.speed != b.speed) {
            return toast("Fusion possible uniquement entre deux parties consécutives d'une même vidéo. Pour assembler des vidéos différentes, exportez le projet.")
        }
        edit { pr -> pr.copy(clips = pr.clips.toMutableList().apply { set(i, a.copy(trimEndMs = b.trimEndMs, transitionOut = b.transitionOut)); removeAt(i + 1) }) }
    }

    fun trimClip(id: String, startDeltaMs: Long, endDeltaMs: Long) = updateClip(id, record = false) { c ->
        if (c.isImage) {
            c.copy(trimEndMs = (c.trimEndMs + endDeltaMs - startDeltaMs).coerceIn(c.trimStartMs + 300, c.trimStartMs + 600_000))
        } else {
            val s = (c.trimStartMs + (startDeltaMs * c.speed).toLong()).coerceIn(0, c.trimEndMs - 200)
            val e = (c.trimEndMs + (endDeltaMs * c.speed).toLong()).coerceIn(s + 200, c.sourceDurationMs)
            c.copy(trimStartMs = s, trimEndMs = e)
        }
    }

    fun setTransition(clipId: String, t: Transition, all: Boolean = false) = edit { p ->
        p.copy(clips = p.clips.mapIndexed { i, c -> if ((all || c.id == clipId) && i < p.clips.lastIndex) c.copy(transitionOut = t) else c })
    }

    // ---------------------------------------------------------------- texts & stickers

    fun addText(text: String = "Votre texte", subtitle: Boolean = false): String {
        val p = _project.value ?: return ""
        val start = position.coerceAtMost((p.durationMs - 500).coerceAtLeast(0))
        val t = TextOverlay(
            text = text, startMs = start, endMs = (start + 3000).coerceAtMost(p.durationMs.coerceAtLeast(start + 500)),
            y = if (subtitle) 0.82f else 0.5f,
        )
        edit { it.copy(texts = it.texts + t) }
        _selection.value = Selection.TextSel(t.id)
        return t.id
    }

    fun updateText(id: String, record: Boolean = true, f: (TextOverlay) -> TextOverlay) =
        edit(record) { p -> p.copy(texts = p.texts.map { if (it.id == id) f(it) else it }) }

    fun addSticker(emoji: String? = null, imagePath: String? = null) {
        val p = _project.value ?: return
        val start = position.coerceAtMost((p.durationMs - 500).coerceAtLeast(0))
        val s = StickerOverlay(
            emoji = emoji ?: "", imagePath = imagePath, startMs = start,
            endMs = (start + 3000).coerceAtMost(p.durationMs.coerceAtLeast(start + 500)),
        )
        edit { it.copy(stickers = it.stickers + s) }
        _selection.value = Selection.StickerSel(s.id)
    }

    fun addStickerFromImage(uri: Uri) {
        runTask("Autocollant", cancellable = false) {
            val local = MediaProbe.importImage(ctx, uri, 800, keepAlpha = true)
            withContext(Dispatchers.Main) {
                if (local == null) toast("Image illisible.") else addSticker(imagePath = local.path)
            }
        }
    }

    fun updateSticker(id: String, record: Boolean = true, f: (StickerOverlay) -> StickerOverlay) =
        edit(record) { p -> p.copy(stickers = p.stickers.map { if (it.id == id) f(it) else it }) }

    /** Moves an overlay in time (drag on the timeline). */
    fun shiftOverlay(sel: Selection, deltaMs: Long, startOnly: Boolean = false, endOnly: Boolean = false) {
        val total = _project.value?.durationMs ?: return
        fun range(s: Long, e: Long): Pair<Long, Long> {
            var ns = s; var ne = e
            if (!endOnly) ns = s + deltaMs
            if (!startOnly) ne = e + deltaMs
            if (!startOnly && !endOnly) {
                val len = e - s
                ns = ns.coerceIn(0, (total - len).coerceAtLeast(0)); ne = ns + len
            } else {
                ns = ns.coerceIn(0, ne - 200); ne = ne.coerceIn(ns + 200, total.coerceAtLeast(ns + 200))
            }
            return ns to ne
        }
        when (sel) {
            is Selection.TextSel -> updateText(sel.id, false) { val (s, e) = range(it.startMs, it.endMs); it.copy(startMs = s, endMs = e) }
            is Selection.StickerSel -> updateSticker(sel.id, false) { val (s, e) = range(it.startMs, it.endMs); it.copy(startMs = s, endMs = e) }
            is Selection.AudioSel -> edit(false) { p ->
                p.copy(audio = p.audio.map { a ->
                    if (a.id != sel.id) a
                    else when {
                        startOnly -> {
                            val ts = (a.trimStartMs + deltaMs).coerceIn(0, a.trimEndMs - 200)
                            a.copy(trimStartMs = ts, startMs = (a.startMs + (ts - a.trimStartMs)).coerceAtLeast(0))
                        }
                        endOnly -> a.copy(trimEndMs = (a.trimEndMs + deltaMs).coerceIn(a.trimStartMs + 200, a.sourceDurationMs))
                        else -> a.copy(startMs = (a.startMs + deltaMs).coerceAtLeast(0))
                    }
                })
            }
            else -> Unit
        }
    }

    // ---------------------------------------------------------------- audio

    private fun freeLane(p: Project, start: Long, len: Long): Int {
        var lane = 0
        while (p.audio.any { it.lane == lane && it.startMs < start + len && it.endMs > start }) lane++
        return lane
    }

    fun addAudio(uri: Uri, kind: AudioKind, name: String? = null, atMs: Long = position, beats: List<Long> = emptyList()) {
        runTask("Ajout audio", cancellable = false) {
            MediaProbe.persistAccess(ctx, uri)
            val dur = MediaProbe.audioDurationMs(ctx, uri)
            val n = name ?: MediaProbe.displayName(ctx, uri)
            withContext(Dispatchers.Main) {
                if (dur <= 0) { toast("Fichier audio illisible."); return@withContext }
                val p = _project.value ?: return@withContext
                val start = atMs.coerceIn(0, (p.durationMs - 100).coerceAtLeast(0))
                val len = minOf(dur, (p.durationMs - start).coerceAtLeast(100))
                val a = AudioClip(
                    uri = uri.toString(), name = n, kind = kind, lane = freeLane(p, start, len), startMs = start,
                    sourceDurationMs = dur, trimEndMs = len, beatsMs = beats,
                    fadeOutMs = if (kind == AudioKind.MUSIC && len < dur) 1000 else 0,
                )
                edit { it.copy(audio = it.audio + a) }
                _selection.value = Selection.AudioSel(a.id)
                if (kind == AudioKind.MUSIC && beats.isEmpty()) toast("Astuce : « Rythme » détecte les temps de la musique pour caler vos coupes.")
            }
        }
    }

    fun addSound(sound: SoundLibrary.Sound) {
        viewModelScope.launch {
            val f = withContext(Dispatchers.IO) { SoundLibrary.fileFor(ctx, sound) }
            val beats = if (sound.isLoop) {
                val bpm = Regex("(\\d+) BPM").find(sound.name)?.groupValues?.get(1)?.toIntOrNull() ?: 120
                (0 until 32).map { (it * 60_000.0 / bpm).toLong() }
            } else emptyList()
            addAudio(Uri.fromFile(f), if (sound.isLoop) AudioKind.MUSIC else AudioKind.SFX, sound.name, beats = beats)
        }
    }

    fun updateAudio(id: String, record: Boolean = true, f: (AudioClip) -> AudioClip) =
        edit(record) { p -> p.copy(audio = p.audio.map { if (it.id == id) f(it) else it }) }

    fun startRecording(): Boolean = runCatching {
        recorder.start(repo.newMediaFile("voice", "m4a"))
        preview.play()
        true
    }.getOrElse { toast("Micro indisponible : ${it.message}"); false }

    fun stopRecording(startedAt: Long) {
        preview.pause()
        val f = recorder.stop() ?: return toast("Enregistrement trop court.")
        addAudio(Uri.fromFile(f), AudioKind.VOICE, "Voix off", atMs = startedAt)
    }

    fun detectBeats(id: String) {
        val a = _project.value?.audio?.firstOrNull { it.id == id } ?: return
        runTask("Détection du rythme") {
            val r = BeatDetector.detect(ctx, Uri.parse(a.uri), { cancelRequested }) { progress(it) }
            withContext(Dispatchers.Main) {
                if (r.beatsMs.isEmpty()) toast("Aucun rythme détecté.")
                else {
                    updateAudio(id) { it.copy(beatsMs = r.beatsMs) }
                    toast("${r.beatsMs.size} temps détectés · ${r.bpm.toInt()} BPM")
                }
            }
        }
    }

    fun syncClipsToBeats() {
        val p = _project.value ?: return
        val beats = p.timelineBeats()
        if (beats.isEmpty()) return toast("Ajoutez une musique puis lancez « Rythme » pour détecter ses temps.")
        edit { it.copy(clips = AutoMontage.snapToBeats(it.clips, beats)) }
        toast("Coupes calées sur le rythme de la musique.")
    }

    // ---------------------------------------------------------------- AI

    private fun progress(p: Float, detail: String? = null) {
        val cur = _task.value ?: return
        _task.value = cur.copy(progress = p, detail = detail ?: cur.detail)
    }

    fun cancelTask() {
        cancelRequested = true
    }

    private fun runTask(title: String, cancellable: Boolean = true, block: suspend () -> Unit) {
        if (_task.value != null) return toast("Une tâche est déjà en cours.")
        cancelRequested = false
        _task.value = TaskState(title, if (cancellable) 0f else null)
        taskJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                block()
            } catch (e: Throwable) {
                if (!cancelRequested) withContext(Dispatchers.Main) { toast(e.message ?: "Erreur : ${e.javaClass.simpleName}") }
            } finally {
                withContext(Dispatchers.Main) {
                    _task.value = null
                    if (cancelRequested) toast("Annulé.")
                }
            }
        }
    }

    fun modelInstalled(lang: SpeechToText.Language) = SpeechToText.isInstalled(ctx, lang)

    fun downloadModel(lang: SpeechToText.Language, then: () -> Unit) {
        runTask("Téléchargement du modèle ${lang.label} (~${lang.sizeMb} Mo)") {
            SpeechToText.download(ctx, lang, { cancelRequested }) { progress(it) }
            withContext(Dispatchers.Main) { then() }
        }
    }

    fun autoSubtitles(lang: SpeechToText.Language, replaceExisting: Boolean) {
        val p = _project.value ?: return
        if (!SpeechToText.isInstalled(ctx, lang)) return downloadModel(lang) { autoSubtitles(lang, replaceExisting) }
        ctx.app.settings.subtitleLanguage = lang.code
        runTask("Sous-titres automatiques") {
            val starts = p.clipStarts()
            val result = ArrayList<TextOverlay>()
            val sources = p.clips.withIndex().filter { !it.value.isImage && it.value.hasAudio && it.value.volume > 0f }
            val voices = p.audio.filter { it.kind == AudioKind.VOICE || it.kind == AudioKind.TTS }
            val total = (sources.size + voices.size).coerceAtLeast(1)
            var done = 0
            for ((i, c) in sources) {
                if (cancelRequested) break
                val uri = c.cleanAudioPath?.let { Uri.fromFile(File(it)) } ?: Uri.parse(c.uri)
                val words = runCatching {
                    SpeechToText.transcribe(ctx, lang, uri, c.trimStartMs, c.trimEndMs, { cancelRequested }) {
                        progress((done + it) / total, "Clip ${i + 1}")
                    }
                }.getOrElse { if (it is com.tahiedit.app.media.AudioDecoder.NoAudioException) emptyList() else throw it }
                for (line in SpeechToText.toLines(words)) {
                    val s = starts[i] + ((line.startMs - c.trimStartMs) / c.speed).toLong()
                    val e = starts[i] + ((line.endMs - c.trimStartMs) / c.speed).toLong()
                    result.add(subtitle(line.text, s, e + 150))
                }
                done++
            }
            for (a in voices) {
                if (cancelRequested) break
                val words = SpeechToText.transcribe(ctx, lang, Uri.parse(a.uri), a.trimStartMs, a.trimEndMs, { cancelRequested }) {
                    progress((done + it) / total, a.name)
                }
                for (line in SpeechToText.toLines(words)) {
                    result.add(subtitle(line.text, a.startMs + line.startMs - a.trimStartMs, a.startMs + line.endMs - a.trimStartMs + 150))
                }
                done++
            }
            if (cancelRequested) return@runTask
            // Avoid overlaps between consecutive lines.
            val sorted = result.sortedBy { it.startMs }.toMutableList()
            for (k in 0 until sorted.size - 1) {
                if (sorted[k].endMs > sorted[k + 1].startMs) sorted[k] = sorted[k].copy(endMs = sorted[k + 1].startMs)
            }
            withContext(Dispatchers.Main) {
                if (sorted.isEmpty()) toast("Aucune parole reconnue.")
                else {
                    edit { pr -> pr.copy(texts = (if (replaceExisting) pr.texts.filterNot { it.isSubtitle } else pr.texts) + sorted) }
                    toast("${sorted.size} sous-titres ajoutés. Touchez-en un pour le corriger.")
                }
            }
        }
    }

    private fun subtitle(text: String, s: Long, e: Long) = TextOverlay(
        text = text, startMs = s.coerceAtLeast(0), endMs = e.coerceAtLeast(s + 300), y = 0.84f, sizeRel = 0.042f,
        backgroundColor = 0x99000000, shadow = false, animIn = TextAnim.NONE, animOut = TextAnim.NONE, isSubtitle = true,
    )

    fun ttsEngine(): TextToSpeechGen = tts ?: TextToSpeechGen(ctx).also { tts = it }

    fun textToSpeech(text: String, locale: Locale, voice: Voice?, rate: Float, pitch: Float, addSubtitle: Boolean) {
        if (text.isBlank()) return toast("Saisissez un texte.")
        val at = position
        runTask("Synthèse vocale", cancellable = false) {
            val out = repo.newMediaFile("tts", "wav")
            ttsEngine().synthesize(text, locale, voice, rate, pitch, out)
            val dur = MediaProbe.audioDurationMs(ctx, Uri.fromFile(out))
            withContext(Dispatchers.Main) {
                addAudio(Uri.fromFile(out), AudioKind.TTS, "Voix : " + text.take(24), atMs = at)
                if (addSubtitle) {
                    val p = _project.value ?: return@withContext
                    edit { it.copy(texts = it.texts + subtitle(text, at, (at + dur).coerceAtMost(p.durationMs))) }
                }
            }
        }
    }

    fun denoise(clipId: String, strength: Float) {
        val c = _project.value?.clips?.firstOrNull { it.id == clipId } ?: return
        if (c.isImage || !c.hasAudio) return toast("Ce clip n'a pas de son.")
        runTask("Suppression du bruit") {
            val out = repo.newMediaFile("clean", "wav")
            NoiseReducer.process(ctx, Uri.parse(c.uri), out, strength, { cancelRequested }) { progress(it) }
            if (cancelRequested) { out.delete(); return@runTask }
            withContext(Dispatchers.Main) {
                updateClip(clipId) { it.copy(cleanAudioPath = out.absolutePath) }
                toast("Bruit de fond supprimé. Comparez avec le bouton « Son d'origine ».")
            }
        }
    }

    fun enhance(clipId: String) {
        val c = _project.value?.clips?.firstOrNull { it.id == clipId } ?: return
        runTask("Amélioration de la qualité", cancellable = false) {
            val r = AutoEnhance.analyze(ctx, c)
            withContext(Dispatchers.Main) {
                updateClip(clipId) { it.copy(adjust = r.adjust) }
                toast(r.notes.joinToString(" · "))
            }
        }
    }

    fun removeBackground(clipId: String, mode: BackgroundRemover.Mode, color: Int) {
        val c = _project.value?.clips?.firstOrNull { it.id == clipId } ?: return
        if (!c.isImage) return toast("Pour une vidéo, utilisez « Fond vert » (incrustation chromatique).")
        runTask("Suppression de l'arrière-plan", cancellable = false) {
            val out = repo.newMediaFile("cutout", if (mode == BackgroundRemover.Mode.TRANSPARENT) "png" else "jpg")
            BackgroundRemover.process(ctx, Uri.parse(c.uri), mode, color, out)
            withContext(Dispatchers.Main) {
                if (mode == BackgroundRemover.Mode.TRANSPARENT) {
                    addSticker(imagePath = out.absolutePath)
                    toast("Personne détourée ajoutée comme autocollant.")
                } else {
                    updateClip(clipId) { it.copy(uri = Uri.fromFile(out).toString()) }
                    toast("Arrière-plan remplacé.")
                }
            }
        }
    }

    fun detectScenes(clipId: String) {
        val c = _project.value?.clips?.firstOrNull { it.id == clipId } ?: return
        if (c.isImage) return toast("La détection de scènes s'applique aux vidéos.")
        runTask("Détection des scènes") {
            val a = SceneDetector.analyze(ctx, Uri.parse(c.uri), c.trimStartMs, c.trimEndMs, { cancelRequested }) { progress(it) }
            if (cancelRequested) return@runTask
            withContext(Dispatchers.Main) {
                if (a.cuts.isEmpty()) return@withContext toast("Aucun changement de scène détecté.")
                edit { p ->
                    val i = p.clips.indexOfFirst { it.id == clipId }
                    if (i < 0) return@edit p
                    val bounds = listOf(c.trimStartMs) + a.cuts + listOf(c.trimEndMs)
                    val parts = (0 until bounds.size - 1).map { k ->
                        c.copy(
                            id = if (k == 0) c.id else newId(), trimStartMs = bounds[k], trimEndMs = bounds[k + 1],
                            transitionOut = if (k == bounds.size - 2) c.transitionOut else Transition(),
                        )
                    }
                    p.copy(clips = p.clips.toMutableList().apply { removeAt(i); addAll(i, parts) })
                }
                toast("${a.cuts.size + 1} scènes détectées : le clip a été découpé.")
            }
        }
    }

    fun autoMontage(style: AutoMontage.Style, targetMs: Long, title: String) {
        val p = _project.value ?: return
        val sources = p.clips.distinctBy { it.uri }.map { it.copy(trimStartMs = 0, trimEndMs = if (it.isImage) 3000 else it.sourceDurationMs) }
        if (sources.isEmpty()) return toast("Ajoutez d'abord des vidéos ou photos.")
        val music = p.audio.firstOrNull { it.kind == AudioKind.MUSIC && it.beatsMs.isNotEmpty() }
        runTask("Montage automatique") {
            val r = AutoMontage.build(ctx, sources, style, targetMs, music, title, { cancelRequested }) { progress(it) }
            if (cancelRequested) return@runTask
            withContext(Dispatchers.Main) {
                edit { it.copy(clips = r.clips, texts = it.texts + r.texts, smartFx = r.smartFx) }
                preview.seekTo(0)
                toast("Montage créé : ${r.clips.size} plans. Annulez (↶) pour revenir en arrière.")
            }
        }
    }

    fun setSmartFx(f: (SmartFx) -> SmartFx) = edit { it.copy(smartFx = f(it.smartFx)) }

    fun autoKenBurns() = edit { p ->
        var k = 0
        p.copy(clips = p.clips.map { c -> if (c.isImage) c.copy(animation = if (k++ % 2 == 0) ClipAnimation.KEN_BURNS_IN else ClipAnimation.KEN_BURNS_OUT) else c })
    }

    fun autoTransitions() = edit { p ->
        val types = listOf(TransitionType.FADE_BLACK, TransitionType.ZOOM_IN, TransitionType.SLIDE_LEFT, TransitionType.FLASH_WHITE)
        p.copy(clips = p.clips.mapIndexed { i, c -> if (i < p.clips.lastIndex) c.copy(transitionOut = Transition(types[i % types.size], 500)) else c })
    }

    // ---------------------------------------------------------------- keyframes, canvas, freeze, extract

    private fun List<Keyframe>.upsert(local: Long, base: Transform, f: (Keyframe) -> Keyframe): List<Keyframe> {
        val i = indexOfFirst { kotlin.math.abs(it.timeMs - local) <= KF_TOLERANCE }
        return if (i >= 0) toMutableList().also { it[i] = f(it[i]) }
        else (this + f(interpolate(local, base).let { Keyframe(local, it.x, it.y, it.scale, it.rotation, it.alpha) })).sortedBy { it.timeMs }
    }

    /** Local time of the playhead inside the selected item, or null if outside. */
    private fun localTime(sel: Selection): Long? {
        val p = _project.value ?: return null
        val pos = position
        return when (sel) {
            is Selection.ClipSel -> {
                val i = p.clips.indexOfFirst { it.id == sel.id }
                if (i < 0) null else (pos - p.clipStarts()[i]).takeIf { it in 0..p.clips[i].durationMs }
            }
            is Selection.TextSel -> p.texts.firstOrNull { it.id == sel.id }?.let { (pos - it.startMs).takeIf { l -> l in 0..(it.endMs - it.startMs) } }
            is Selection.StickerSel -> p.stickers.firstOrNull { it.id == sel.id }?.let { (pos - it.startMs).takeIf { l -> l in 0..(it.endMs - it.startMs) } }
            else -> null
        }
    }

    fun hasKeyframeAtPlayhead(): Boolean {
        val p = _project.value ?: return false
        val sel = _selection.value
        val local = localTime(sel) ?: return false
        val list = when (sel) {
            is Selection.ClipSel -> p.clips.firstOrNull { it.id == sel.id }?.keyframes
            is Selection.TextSel -> p.texts.firstOrNull { it.id == sel.id }?.keyframes
            is Selection.StickerSel -> p.stickers.firstOrNull { it.id == sel.id }?.keyframes
            else -> null
        } ?: return false
        return list.any { kotlin.math.abs(it.timeMs - local) <= KF_TOLERANCE }
    }

    /** Adds a keyframe at the playhead, or removes the one already there. */
    fun toggleKeyframe() {
        val sel = _selection.value
        val local = localTime(sel) ?: return toast("Placez la tête de lecture sur l'élément sélectionné.")
        fun toggle(list: List<Keyframe>, base: Transform): List<Keyframe> {
            val i = list.indexOfFirst { kotlin.math.abs(it.timeMs - local) <= KF_TOLERANCE }
            return if (i >= 0) list.toMutableList().apply { removeAt(i) } else list.upsert(local, base) { it }
        }
        when (sel) {
            is Selection.ClipSel -> updateClip(sel.id) { c ->
                val base = Transform(c.transform.x, c.transform.y, c.transform.scale, c.transform.rotation, 1f)
                c.copy(keyframes = toggle(c.keyframes, base))
            }
            is Selection.TextSel -> updateText(sel.id) { t -> t.copy(keyframes = toggle(t.keyframes, Transform(t.x, t.y, t.scale, t.rotation, 1f))) }
            is Selection.StickerSel -> updateSticker(sel.id) { t -> t.copy(keyframes = toggle(t.keyframes, Transform(t.x, t.y, t.scale, t.rotation, 1f))) }
            else -> return
        }
        if (hasKeyframeAtPlayhead()) toast("Image clé ajoutée : déplacez la tête de lecture puis modifiez position, taille ou rotation pour animer.")
    }

    fun clearKeyframes() {
        when (val sel = _selection.value) {
            is Selection.ClipSel -> updateClip(sel.id) { it.copy(keyframes = emptyList()) }
            is Selection.TextSel -> updateText(sel.id) { it.copy(keyframes = emptyList()) }
            is Selection.StickerSel -> updateSticker(sel.id) { it.copy(keyframes = emptyList()) }
            else -> Unit
        }
    }

    /**
     * Applies a drag / pinch / rotate gesture made on the preview to the selected item. With
     * keyframes, the keyframe at the playhead is edited (and created if needed).
     */
    fun transformSelected(dx: Float, dy: Float, zoom: Float, rotation: Float) {
        val sel = _selection.value
        when (sel) {
            is Selection.ClipSel -> {
                val local = localTime(sel)
                updateClip(sel.id, record = false) { c ->
                    fun Keyframe.applyRel() = copy(
                        x = (x + dx).coerceIn(-1.5f, 1.5f), y = (y + dy).coerceIn(-1.5f, 1.5f),
                        scale = (scale * zoom).coerceIn(0.1f, 8f), rotation = snapAngle(this.rotation + rotation),
                    )
                    if (c.keyframes.isEmpty() || local == null) c.copy(transform = c.transform.applyRel())
                    else c.copy(keyframes = c.keyframes.upsert(local, Transform(c.transform.x, c.transform.y, c.transform.scale, c.transform.rotation, 1f)) { it.applyRel() })
                }
            }
            is Selection.TextSel -> {
                val local = localTime(sel)
                updateText(sel.id, record = false) { t ->
                    if (t.keyframes.isEmpty() || local == null) {
                        t.copy(x = (t.x + dx).coerceIn(0f, 1f), y = (t.y + dy).coerceIn(0f, 1f), scale = (t.scale * zoom).coerceIn(0.2f, 6f), rotation = snapAngle(t.rotation + rotation))
                    } else t.copy(keyframes = t.keyframes.upsert(local, Transform(t.x, t.y, t.scale, t.rotation, 1f)) { k ->
                        k.copy(x = (k.x + dx).coerceIn(0f, 1f), y = (k.y + dy).coerceIn(0f, 1f), scale = (k.scale * zoom).coerceIn(0.2f, 6f), rotation = snapAngle(k.rotation + rotation))
                    })
                }
            }
            is Selection.StickerSel -> {
                val local = localTime(sel)
                updateSticker(sel.id, record = false) { t ->
                    if (t.keyframes.isEmpty() || local == null) {
                        t.copy(x = (t.x + dx).coerceIn(0f, 1f), y = (t.y + dy).coerceIn(0f, 1f), scale = (t.scale * zoom).coerceIn(0.2f, 8f), rotation = snapAngle(t.rotation + rotation))
                    } else t.copy(keyframes = t.keyframes.upsert(local, Transform(t.x, t.y, t.scale, t.rotation, 1f)) { k ->
                        k.copy(x = (k.x + dx).coerceIn(0f, 1f), y = (k.y + dy).coerceIn(0f, 1f), scale = (k.scale * zoom).coerceIn(0.2f, 8f), rotation = snapAngle(k.rotation + rotation))
                    })
                }
            }
            else -> Unit
        }
    }

    /** Sets the opacity of the selected text/sticker (keyframe alpha when animated). */
    fun setOpacity(value: Float, record: Boolean) {
        when (val sel = _selection.value) {
            is Selection.TextSel -> updateText(sel.id, record) { it.copy(opacity = value) }
            is Selection.StickerSel -> updateSticker(sel.id, record) { it.copy(opacity = value) }
            else -> Unit
        }
    }

    fun resetClipTransform(id: String) = updateClip(id) { it.copy(transform = Keyframe(0, 0f, 0f), keyframes = emptyList()) }

    fun setCanvas(f: (CanvasStyle) -> CanvasStyle, record: Boolean = true) = edit(record) { it.copy(canvas = f(it.canvas)) }

    fun toggleMuteClips() {
        edit { it.copy(muteClips = !it.muteClips) }
        toast(if (_project.value?.muteClips == true) "Son des clips coupé." else "Son des clips rétabli.")
    }

    /** Inserts a 3 s still of the current frame at the playhead ("Figer"). */
    fun freezeFrame() {
        val p = _project.value ?: return
        val (idx, local) = p.clipAt(position) ?: return
        val c = p.clips[idx]
        if (c.isImage) return toast("Figer s'applique aux vidéos.")
        runTask("Figer l'image", cancellable = false) {
            val bmp = withContext(Dispatchers.IO) {
                val r = android.media.MediaMetadataRetriever()
                try {
                    r.setDataSource(ctx, Uri.parse(c.uri))
                    r.getFrameAtTime(c.sourceTimeAt(local) * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST)
                } finally { runCatching { r.release() } }
            } ?: error("Image indisponible à cet endroit.")
            val scaled = MediaProbe.scaleDown(bmp, 1920)
            val out = repo.newMediaFile("freeze", "jpg")
            out.outputStream().use { scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
            val still = c.copy(
                id = newId(), uri = Uri.fromFile(out).toString(), kind = com.tahiedit.app.model.MediaKind.IMAGE,
                sourceDurationMs = 0, trimStartMs = 0, trimEndMs = 3000, speed = 1f, width = scaled.width, height = scaled.height,
                hasAudio = false, crop = c.crop, rotation = c.rotation, flipH = c.flipH, flipV = c.flipV,
                transitionOut = Transition(), animation = ClipAnimation.NONE, cleanAudioPath = null, keyframes = emptyList(),
                chromaKey = c.chromaKey.copy(enabled = false),
            )
            withContext(Dispatchers.Main) {
                edit { pr ->
                    val list = pr.clips.toMutableList()
                    val cut = c.sourceTimeAt(local)
                    if (local > 100 && local < c.durationMs - 100) {
                        list[idx] = c.copy(trimEndMs = cut, transitionOut = Transition())
                        list.add(idx + 1, still)
                        list.add(idx + 2, c.copy(id = newId(), trimStartMs = cut, animation = ClipAnimation.NONE))
                    } else list.add(if (local <= 100) idx else idx + 1, still)
                    pr.copy(clips = list)
                }
                _selection.value = Selection.ClipSel(still.id)
                toast("Image figée insérée (3 s). Réglez sa durée dans « Durée ».")
            }
        }
    }

    /** Moves the sound of a video clip to its own audio track (the clip becomes silent). */
    fun extractAudio(clipId: String) {
        val p = _project.value ?: return
        val i = p.clips.indexOfFirst { it.id == clipId }
        val c = p.clips.getOrNull(i) ?: return
        if (c.isImage || !c.hasAudio) return toast("Ce clip n'a pas de son.")
        if (c.speed != 1f) return toast("Remettez la vitesse à 1x pour extraire l'audio.")
        val start = p.clipStarts()[i]
        runTask("Extraction de l'audio") {
            val out = repo.newMediaFile("audio", "wav")
            com.tahiedit.app.media.AudioDecoder.extractToWav(ctx, Uri.parse(c.cleanAudioPath?.let { Uri.fromFile(File(it)).toString() } ?: c.uri), out, { cancelRequested }) { progress(it) }
            if (cancelRequested) { out.delete(); return@runTask }
            val dur = MediaProbe.audioDurationMs(ctx, Uri.fromFile(out))
            withContext(Dispatchers.Main) {
                val pr = _project.value ?: return@withContext
                val a = AudioClip(
                    uri = Uri.fromFile(out).toString(), name = "Audio · " + c.name.ifBlank { "clip" }, kind = AudioKind.VOICE,
                    lane = freeLane(pr, start, c.durationMs), startMs = start, sourceDurationMs = dur,
                    trimStartMs = c.trimStartMs.coerceAtMost(dur), trimEndMs = c.trimEndMs.coerceAtMost(dur), volume = c.volume,
                )
                edit { it.copy(clips = it.clips.map { x -> if (x.id == clipId) x.copy(volume = 0f) else x }, audio = it.audio + a) }
                _selection.value = Selection.AudioSel(a.id)
                toast("Audio extrait sur une piste séparée.")
            }
        }
    }

    /** "Extraire le son" from any video of the phone. */
    fun addAudioFromVideo(uri: Uri) {
        runTask("Extraction du son") {
            MediaProbe.persistAccess(ctx, uri)
            val out = repo.newMediaFile("audio", "wav")
            com.tahiedit.app.media.AudioDecoder.extractToWav(ctx, uri, out, { cancelRequested }) { progress(it) }
            if (cancelRequested) { out.delete(); return@runTask }
            val name = "Son · " + MediaProbe.displayName(ctx, uri)
            withContext(Dispatchers.Main) { addAudio(Uri.fromFile(out), AudioKind.MUSIC, name) }
        }
    }

    /** Absolute time range for a text / sticker / audio block (used by snapping drags). */
    fun setRange(sel: Selection, startMs: Long, endMs: Long) {
        when (sel) {
            is Selection.TextSel -> updateText(sel.id, false) { it.copy(startMs = startMs, endMs = endMs) }
            is Selection.StickerSel -> updateSticker(sel.id, false) { it.copy(startMs = startMs, endMs = endMs) }
            is Selection.AudioSel -> updateAudio(sel.id, false) { a ->
                // Moving start keeps the content in place: adjust the trim.
                val shift = startMs - a.startMs
                val len = endMs - startMs
                if (len == a.durationMs) a.copy(startMs = startMs)
                else if (endMs == a.endMs) a.copy(startMs = startMs, trimStartMs = (a.trimStartMs + shift).coerceIn(0, a.trimEndMs - 100))
                else a.copy(trimEndMs = (a.trimStartMs + len).coerceIn(a.trimStartMs + 100, a.sourceDurationMs))
            }
            else -> Unit
        }
    }

    /** Snap targets: playhead, clip cuts, other blocks' edges, beats. */
    fun snapPoints(exclude: String): List<Long> {
        val p = _project.value ?: return emptyList()
        val out = ArrayList<Long>()
        out.add(position); out.add(0); out.add(p.durationMs)
        out.addAll(p.clipStarts())
        p.texts.filter { it.id != exclude }.forEach { out.add(it.startMs); out.add(it.endMs) }
        p.stickers.filter { it.id != exclude }.forEach { out.add(it.startMs); out.add(it.endMs) }
        p.audio.filter { it.id != exclude }.forEach { out.add(it.startMs); out.add(it.endMs) }
        out.addAll(p.timelineBeats())
        return out
    }

    companion object {
        const val KF_TOLERANCE = 80L
        fun snapAngle(a: Float): Float {
            val n = ((a % 360) + 360) % 360
            for (target in floatArrayOf(0f, 90f, 180f, 270f, 360f)) if (kotlin.math.abs(n - target) < 3f) return target % 360
            return n
        }
    }

    // ---------------------------------------------------------------- export

    fun startExport() {
        val p = _project.value ?: return
        if (p.clips.isEmpty()) return toast("Ajoutez au moins un clip avant d'exporter.")
        preview.pause()
        saveNow()
        exporter.start(p)
    }

    override fun onCleared() {
        _project.value?.let { p -> kotlinx.coroutines.runBlocking { runCatching { repo.save(p) } } }
        preview.release()
        exporter.cancel()
        recorder.stop()
        tts?.shutdown()
        super.onCleared()
    }
}
