package com.tahiedit.app.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import com.tahiedit.app.media.MediaProbe
import com.tahiedit.app.model.MediaKind
import com.tahiedit.app.model.Project
import com.tahiedit.app.model.ProjectSummary
import com.tahiedit.app.model.newId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Stores projects as JSON files in the app's private storage. Generated media (voice recordings,
 * text-to-speech, cleaned audio, cut-outs…) lives in [mediaDir] and is garbage-collected when no
 * project references it anymore.
 */
class ProjectRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }
    private val mutex = Mutex()
    private val projectsDir = File(context.filesDir, "projects").apply { mkdirs() }
    val mediaDir: File = File(context.filesDir, "media").apply { mkdirs() }

    private val _summaries = MutableStateFlow<List<ProjectSummary>>(emptyList())
    val summaries: StateFlow<List<ProjectSummary>> = _summaries

    fun newMediaFile(prefix: String, ext: String): File = File(mediaDir, "${prefix}_${newId()}.$ext")

    suspend fun refresh() = withContext(Dispatchers.IO) {
        val list = projectsDir.listFiles { f -> f.extension == "json" }.orEmpty().mapNotNull { f ->
            runCatching {
                val p = json.decodeFromString(Project.serializer(), f.readText())
                ProjectSummary(
                    id = p.id,
                    name = p.name,
                    updatedAt = p.updatedAt,
                    durationMs = p.durationMs,
                    clipCount = p.clips.size,
                    aspect = p.aspect,
                    thumbnailPath = thumbFile(p.id).takeIf { it.exists() }?.absolutePath,
                )
            }.onFailure { Log.w(TAG, "Unreadable project ${f.name}", it) }.getOrNull()
        }.sortedByDescending { it.updatedAt }
        _summaries.value = list
    }

    suspend fun load(id: String): Project? = withContext(Dispatchers.IO) {
        val f = File(projectsDir, "$id.json")
        if (!f.exists()) return@withContext null
        runCatching { json.decodeFromString(Project.serializer(), f.readText()) }.getOrNull()
    }

    suspend fun save(project: Project, updateThumbnail: Boolean = true) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val p = project.copy(updatedAt = System.currentTimeMillis())
            val tmp = File(projectsDir, "${p.id}.json.tmp")
            tmp.writeText(json.encodeToString(Project.serializer(), p))
            val target = File(projectsDir, "${p.id}.json")
            if (!tmp.renameTo(target)) {
                target.writeText(tmp.readText()); tmp.delete()
            }
            if (updateThumbnail) writeThumbnail(p)
        }
        refresh()
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            File(projectsDir, "$id.json").delete()
            thumbFile(id).delete()
        }
        refresh()
        collectGarbage()
    }

    suspend fun duplicate(id: String): Project? {
        val p = load(id) ?: return null
        val copy = p.copy(id = newId(), name = p.name + " (copie)", createdAt = System.currentTimeMillis())
        save(copy)
        return copy
    }

    suspend fun rename(id: String, name: String) {
        val p = load(id) ?: return
        save(p.copy(name = name), updateThumbnail = false)
    }

    private fun thumbFile(id: String) = File(projectsDir, "$id.jpg")

    private fun writeThumbnail(p: Project) {
        val first = p.clips.firstOrNull() ?: run { thumbFile(p.id).delete(); return }
        val bmp: Bitmap? = runCatching {
            MediaProbe.frameAt(
                context,
                Uri.parse(first.uri),
                if (first.kind == MediaKind.VIDEO) first.trimStartMs else 0,
                first.kind == MediaKind.IMAGE,
                maxSide = 360,
            )
        }.getOrNull()
        if (bmp != null) {
            thumbFile(p.id).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }
            bmp.recycle()
        }
    }

    /** Deletes generated media files that no saved project references. */
    suspend fun collectGarbage() = withContext(Dispatchers.IO) {
        val all = StringBuilder()
        projectsDir.listFiles { f -> f.extension == "json" }.orEmpty().forEach { all.append(it.readText()) }
        val text = all.toString()
        mediaDir.listFiles().orEmpty().forEach { f ->
            val age = System.currentTimeMillis() - f.lastModified()
            // Keep recent files: they may belong to a project that has not been saved yet.
            if (age > 6 * 3600_000L && !text.contains(f.name)) f.delete()
        }
    }

    companion object {
        private const val TAG = "ProjectRepository"
    }
}
