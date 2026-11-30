package com.tahiedit.app.ui.home

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tahiedit.app.ai.AutoMontage
import com.tahiedit.app.ai.BeatDetector
import com.tahiedit.app.app
import com.tahiedit.app.media.GalleryItem
import com.tahiedit.app.media.MediaProbe
import com.tahiedit.app.media.SoundLibrary
import com.tahiedit.app.model.AspectRatio
import com.tahiedit.app.model.AudioClip
import com.tahiedit.app.model.AudioKind
import com.tahiedit.app.model.Clip
import com.tahiedit.app.model.Project
import com.tahiedit.app.model.ProjectSummary
import com.tahiedit.app.templates.Templates
import com.tahiedit.app.templates.VideoTemplate
import com.tahiedit.app.ui.editor.TaskState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HomeViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx get() = getApplication<Application>()
    private val repo = app.app.repository
    val summaries: StateFlow<List<ProjectSummary>> = repo.summaries

    private val _gallery = MutableStateFlow<List<GalleryItem>>(emptyList())
    val gallery: StateFlow<List<GalleryItem>> = _gallery

    private val _busy = MutableStateFlow<TaskState?>(null)
    val busy: StateFlow<TaskState?> = _busy

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message
    @Volatile private var cancel = false

    init {
        viewModelScope.launch { repo.refresh() }
    }

    fun refresh() = viewModelScope.launch { repo.refresh() }
    fun clearMessage() { _message.value = null }
    fun cancelBusy() { cancel = true }

    fun loadGallery() = viewModelScope.launch {
        _gallery.value = withContext(Dispatchers.IO) { MediaProbe.queryGallery(ctx) }
    }

    private fun defaultName(): String =
        "Projet " + SimpleDateFormat("d MMM HH:mm", Locale.FRANCE).format(Date())

    private suspend fun importClips(uris: List<Uri>): List<Clip> = uris.mapIndexedNotNull { i, u ->
        _busy.value = TaskState("Importation des médias", i.toFloat() / uris.size, "${i + 1} / ${uris.size}")
        MediaProbe.clipFrom(ctx, u)
    }

    private fun bestAspect(clips: List<Clip>): AspectRatio {
        val v = clips.firstOrNull { it.width > 0 } ?: return AspectRatio.R9_16
        val r = v.width.toFloat() / v.height
        return when {
            r > 1.3f -> AspectRatio.R16_9
            r > 0.9f -> AspectRatio.R1_1
            r > 0.7f -> AspectRatio.R4_5
            else -> AspectRatio.R9_16
        }
    }

    /** New project (empty or from media). */
    fun createProject(uris: List<Uri>, aspect: AspectRatio? = null, onDone: (String) -> Unit) {
        viewModelScope.launch {
            _busy.value = TaskState("Création du projet")
            val clips = withContext(Dispatchers.IO) { importClips(uris) }
            if (uris.isNotEmpty() && clips.isEmpty()) {
                _busy.value = null
                _message.value = "Aucun des fichiers choisis n'a pu être lu."
                return@launch
            }
            val p = Project(name = defaultName(), aspect = aspect ?: bestAspect(clips), clips = clips)
            repo.save(p)
            _busy.value = null
            onDone(p.id)
        }
    }

    fun createFromTemplate(t: VideoTemplate, uris: List<Uri>, onDone: (String) -> Unit) {
        viewModelScope.launch {
            _busy.value = TaskState("Application du modèle")
            val p = withContext(Dispatchers.IO) {
                val clips = importClips(uris)
                if (clips.isEmpty()) null else Templates.apply(ctx, t, clips, t.name + " · " + defaultName().removePrefix("Projet "))
            }
            _busy.value = null
            if (p == null) { _message.value = "Aucun média lisible."; return@launch }
            repo.save(p)
            onDone(p.id)
        }
    }

    fun autoMontage(
        uris: List<Uri>,
        style: AutoMontage.Style,
        targetMs: Long,
        aspect: AspectRatio,
        musicUri: Uri?,
        loop: SoundLibrary.Sound?,
        title: String,
        onDone: (String) -> Unit,
    ) {
        cancel = false
        viewModelScope.launch {
            _busy.value = TaskState("Montage automatique", 0f)
            val p = withContext(Dispatchers.IO) {
                runCatching {
                    val clips = importClips(uris)
                    if (clips.isEmpty()) return@runCatching null
                    var music: AudioClip? = null
                    if (loop != null) {
                        val f = SoundLibrary.fileFor(ctx, loop)
                        val bpm = Regex("(\\d+) BPM").find(loop.name)?.groupValues?.get(1)?.toIntOrNull() ?: 120
                        val dur = MediaProbe.audioDurationMs(ctx, Uri.fromFile(f))
                        music = AudioClip(
                            uri = Uri.fromFile(f).toString(), name = loop.name, kind = AudioKind.MUSIC,
                            sourceDurationMs = dur, beatsMs = (0 until 32).map { (it * 60_000.0 / bpm).toLong() },
                        )
                    } else if (musicUri != null) {
                        MediaProbe.persistAccess(ctx, musicUri)
                        _busy.value = TaskState("Analyse du rythme de la musique", 0f)
                        val beats = BeatDetector.detect(ctx, musicUri, { cancel }) { _busy.value = TaskState("Analyse du rythme de la musique", it) }
                        val dur = MediaProbe.audioDurationMs(ctx, musicUri)
                        music = AudioClip(
                            uri = musicUri.toString(), name = MediaProbe.displayName(ctx, musicUri), kind = AudioKind.MUSIC,
                            sourceDurationMs = dur, beatsMs = beats.beatsMs,
                        )
                    }
                    val r = AutoMontage.build(ctx, clips, style, targetMs, music, title, { cancel }) {
                        _busy.value = TaskState("Recherche des meilleurs moments", it)
                    }
                    if (cancel) return@runCatching null
                    val total = r.clips.sumOf { it.durationMs }
                    val audio = music?.let { m ->
                        val len = minOf(m.sourceDurationMs, total)
                        listOf(m.copy(trimEndMs = len, fadeOutMs = if (len >= total) 1200 else 0, volume = 0.85f))
                    } ?: emptyList()
                    Project(
                        name = "Montage auto · " + defaultName().removePrefix("Projet "), aspect = aspect,
                        clips = r.clips, texts = r.texts, audio = audio, smartFx = r.smartFx,
                    )
                }.onFailure { _message.value = it.message ?: "Le montage automatique a échoué." }.getOrNull()
            }
            _busy.value = null
            if (p == null) { if (!cancel && _message.value == null) _message.value = "Aucun média lisible."; return@launch }
            repo.save(p)
            onDone(p.id)
        }
    }

    fun delete(id: String) = viewModelScope.launch { repo.delete(id) }
    fun duplicate(id: String) = viewModelScope.launch { repo.duplicate(id) }
    fun rename(id: String, name: String) = viewModelScope.launch { repo.rename(id, name) }
}
