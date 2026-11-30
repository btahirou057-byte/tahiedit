package com.tahiedit.app.engine

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodecList
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.tahiedit.app.model.Project
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface ExportState {
    data object Idle : ExportState
    data class Running(val progress: Float, val stage: String) : ExportState
    data class Done(val galleryUri: Uri, val file: File, val sizeBytes: Long, val durationMs: Long) : ExportState
    data class Failed(val message: String) : ExportState
}

/** Encodes a project to an MP4 (H.264 + AAC) and saves it in the phone gallery (Movies/TahiEdit). */
class ExportManager(private val context: Context) {

    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    val state: StateFlow<ExportState> = _state

    private var transformer: Transformer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var outFile: File? = null

    fun reset() {
        _state.value = ExportState.Idle
    }

    /** Must be called on the main thread. */
    fun start(project: Project) {
        cancel()
        val s = project.export
        val shortSide = if (s.resolution >= 2160 && !supports4k()) 1080 else s.resolution
        val (w, h) = project.aspect.sizeFor(shortSide)
        val composition: Composition = try {
            CompositionFactory.build(context, project, CompositionFactory.Options(w, h, s.fps, forExport = true))
        } catch (e: Exception) {
            _state.value = ExportState.Failed(e.message ?: "Impossible de préparer le montage.")
            return
        }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > 3600_000) it.delete() }
        val file = File(dir, "TahiEdit_${stamp()}.mp4")
        outFile = file

        val bitrate = bitrateFor(shortSide, s.fps, s.quality)
        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
            .setEnableFallback(true)
            .build()

        val t = Transformer.Builder(context)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoderFactory)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    transformer = null
                    _state.value = ExportState.Running(1f, "Enregistrement dans la galerie…")
                    saveToGallery(file, exportResult.durationMs)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    transformer = null
                    file.delete()
                    _state.value = ExportState.Failed(describe(exportException))
                }
            })
            .build()
        transformer = t
        _state.value = ExportState.Running(0f, "Encodage ${w}×${h} · ${s.fps} i/s")
        t.start(composition, file.absolutePath)
        pollProgress()
    }

    private fun pollProgress() {
        val holder = ProgressHolder()
        handler.postDelayed(object : Runnable {
            override fun run() {
                val t = transformer ?: return
                if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    val cur = _state.value
                    if (cur is ExportState.Running) _state.value = cur.copy(progress = holder.progress / 100f)
                }
                handler.postDelayed(this, 250)
            }
        }, 250)
    }

    fun cancel() {
        transformer?.cancel()
        transformer = null
        outFile?.delete()
        if (_state.value is ExportState.Running) _state.value = ExportState.Idle
    }

    private fun saveToGallery(file: File, durationMs: Long) {
        Thread {
            val result = runCatching { insertIntoMediaStore(file) }
            handler.post {
                result.onSuccess { uri ->
                    _state.value = ExportState.Done(uri, file, file.length(), durationMs)
                }.onFailure {
                    _state.value = ExportState.Failed("Vidéo encodée mais non enregistrée dans la galerie : ${it.message}")
                }
            }
        }.start()
    }

    private fun insertIntoMediaStore(file: File): Uri {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/TahiEdit")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
                ?: error("MediaStore a refusé l'ajout")
            resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "TahiEdit").apply { mkdirs() }
            val dest = File(dir, file.name)
            file.copyTo(dest, overwrite = true)
            var scanned: Uri? = null
            val lock = Object()
            MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf("video/mp4")) { _, u ->
                synchronized(lock) { scanned = u; lock.notifyAll() }
            }
            synchronized(lock) { if (scanned == null) lock.wait(5000) }
            return scanned ?: Uri.fromFile(dest)
        }
    }

    private fun describe(e: ExportException): String = when (e.errorCode) {
        ExportException.ERROR_CODE_ENCODER_INIT_FAILED, ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED ->
            "Votre téléphone ne peut pas encoder ce format. Essayez une résolution ou une fréquence d'images plus basse."
        ExportException.ERROR_CODE_DECODER_INIT_FAILED, ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
            "Un des médias ne peut pas être décodé par ce téléphone."
        ExportException.ERROR_CODE_IO_FILE_NOT_FOUND, ExportException.ERROR_CODE_IO_NO_PERMISSION ->
            "Un fichier du projet est introuvable ou n'est plus accessible. Remplacez le clip concerné."
        else -> "Échec de l'exportation (${e.errorCodeName}). ${e.message ?: ""}"
    }

    companion object {
        fun stamp(): String = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

        fun bitrateFor(shortSide: Int, fps: Int, quality: Int): Int {
            val base = when {
                shortSide >= 2160 -> 35_000_000
                shortSide >= 1080 -> 12_000_000
                shortSide >= 720 -> 6_000_000
                else -> 2_500_000
            }
            val fpsK = if (fps >= 60) 1.5f else if (fps <= 24) 0.85f else 1f
            val qK = when (quality) { 0 -> 0.6f; 2 -> 1.5f; else -> 1f }
            return (base * fpsK * qK).toInt()
        }

        private var cached4k: Boolean? = null

        /** True when the phone has an H.264 encoder able to produce 4K. */
        fun supports4k(): Boolean {
            cached4k?.let { return it }
            val ok = runCatching {
                MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                    info.isEncoder && info.supportedTypes.any { it.equals(MimeTypes.VIDEO_H264, true) } &&
                        info.getCapabilitiesForType(MimeTypes.VIDEO_H264).videoCapabilities?.let {
                            it.isSizeSupported(3840, 2160) || it.isSizeSupported(2160, 3840)
                        } == true
                }
            }.getOrDefault(false)
            cached4k = ok
            return ok
        }

        /** Max frame rate the encoder supports at the given size (for the 60 fps option). */
        fun supportsFps(width: Int, height: Int, fps: Int): Boolean = runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(MimeTypes.VIDEO_H264, true) } &&
                    info.getCapabilitiesForType(MimeTypes.VIDEO_H264).videoCapabilities?.let { caps ->
                        caps.isSizeSupported(width, height) && caps.areSizeAndRateSupported(width, height, fps.toDouble())
                    } == true
            }
        }.getOrDefault(true)
    }
}

