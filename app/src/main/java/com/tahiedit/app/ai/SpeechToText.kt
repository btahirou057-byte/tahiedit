package com.tahiedit.app.ai

import android.content.Context
import android.net.Uri
import com.tahiedit.app.media.AudioDecoder
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Offline speech recognition (Vosk / Kaldi) used for automatic subtitles. The language model
 * (~40 MB) is downloaded once, then everything runs on the phone without internet.
 */
object SpeechToText {

    data class Language(val code: String, val label: String, val model: String, val sizeMb: Int)

    val languages = listOf(
        Language("fr", "Français", "vosk-model-small-fr-0.22", 41),
        Language("en", "English", "vosk-model-small-en-us-0.15", 40),
        Language("es", "Español", "vosk-model-small-es-0.42", 39),
        Language("pt", "Português", "vosk-model-small-pt-0.3", 31),
        Language("de", "Deutsch", "vosk-model-small-de-0.15", 45),
    )

    data class Word(val text: String, val startMs: Long, val endMs: Long)

    private fun modelsDir(context: Context) = File(context.filesDir, "vosk").apply { mkdirs() }

    fun modelDir(context: Context, lang: Language) = File(modelsDir(context), lang.model)

    fun isInstalled(context: Context, lang: Language): Boolean =
        File(modelDir(context, lang), "conf").exists() || File(modelDir(context, lang), "am").exists()

    /** Downloads and unpacks the model for [lang]. */
    fun download(context: Context, lang: Language, isCancelled: () -> Boolean, onProgress: (Float) -> Unit) {
        val url = URL("https://alphacephei.com/vosk/models/${lang.model}.zip")
        val zip = File(context.cacheDir, "${lang.model}.zip")
        val conn = url.openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        try {
            if (conn.responseCode !in 200..299) error("Téléchargement impossible (HTTP ${conn.responseCode})")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: (lang.sizeMb * 1_000_000L)
            conn.inputStream.use { input ->
                zip.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        if (isCancelled()) error("Annulé")
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        onProgress((done.toFloat() / total * 0.85f).coerceAtMost(0.85f))
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        val root = modelsDir(context)
        val staging = File(root, "${lang.model}.part").apply { deleteRecursively(); mkdirs() }
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                // Strip the top folder of the archive and refuse path traversal.
                val rel = e.name.substringAfter('/', "")
                if (rel.isEmpty()) continue
                val f = File(staging, rel)
                if (!f.canonicalPath.startsWith(staging.canonicalPath)) continue
                if (e.isDirectory) f.mkdirs() else {
                    f.parentFile?.mkdirs()
                    f.outputStream().use { zis.copyTo(it) }
                }
            }
        }
        zip.delete()
        val target = modelDir(context, lang)
        target.deleteRecursively()
        if (!staging.renameTo(target)) error("Installation du modèle impossible")
        onProgress(1f)
    }

    fun deleteModel(context: Context, lang: Language) {
        modelDir(context, lang).deleteRecursively()
    }

    /**
     * Transcribes [uri] between [startMs] and [endMs] (source time). Word times are in source ms.
     */
    fun transcribe(
        context: Context,
        lang: Language,
        uri: Uri,
        startMs: Long,
        endMs: Long,
        isCancelled: () -> Boolean,
        onProgress: (Float) -> Unit,
    ): List<Word> {
        LibVosk.setLogLevel(LogLevel.WARNINGS)
        val model = Model(modelDir(context, lang).absolutePath)
        val rec = Recognizer(model, 16000f)
        rec.setWords(true)
        val words = ArrayList<Word>()
        fun collect(json: String) {
            val arr = JSONObject(json).optJSONArray("result") ?: return
            for (i in 0 until arr.length()) {
                val w = arr.getJSONObject(i)
                words.add(
                    Word(
                        w.getString("word"),
                        startMs + (w.getDouble("start") * 1000).toLong(),
                        startMs + (w.getDouble("end") * 1000).toLong(),
                    )
                )
            }
        }
        try {
            val bytes = ByteArray(16000 * 2)
            AudioDecoder.decode(context, uri, 16000, startMs, endMs, isCancelled, onProgress) { s, n ->
                var off = 0
                while (off < n) {
                    val len = minOf(n - off, bytes.size / 2)
                    for (i in 0 until len) {
                        val v = s[off + i].toInt()
                        bytes[2 * i] = (v and 0xFF).toByte()
                        bytes[2 * i + 1] = ((v shr 8) and 0xFF).toByte()
                    }
                    if (rec.acceptWaveForm(bytes, len * 2)) collect(rec.result)
                    off += len
                }
            }
            collect(rec.finalResult)
        } finally {
            rec.close()
            model.close()
        }
        return words
    }

    /** Groups words into readable subtitle lines (max ~32 chars / 3.5 s, split on pauses). */
    fun toLines(words: List<Word>): List<Word> {
        val lines = ArrayList<Word>()
        var cur = StringBuilder()
        var s = 0L
        var e = 0L
        for (w in words) {
            val pause = cur.isNotEmpty() && w.startMs - e > 700
            val tooLong = cur.length + w.text.length > 32 || (cur.isNotEmpty() && w.endMs - s > 3500)
            if (cur.isNotEmpty() && (pause || tooLong)) {
                lines.add(Word(cur.toString(), s, e))
                cur = StringBuilder()
            }
            if (cur.isEmpty()) s = w.startMs
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(w.text)
            e = w.endMs
        }
        if (cur.isNotEmpty()) lines.add(Word(cur.toString(), s, e))
        return lines.map { it.copy(text = it.text.replaceFirstChar { c -> c.uppercase() }) }
    }
}
