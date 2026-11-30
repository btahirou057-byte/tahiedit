package com.tahiedit.app.ai

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale

/** Text-to-speech to an audio file, using the voices installed on the phone (works offline). */
class TextToSpeechGen(context: Context) {

    private val ready = CompletableDeferred<Boolean>()
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready.complete(status == TextToSpeech.SUCCESS)
    }

    suspend fun awaitReady(): Boolean = runCatching { withTimeout(8000) { ready.await() } }.getOrDefault(false)

    /** Voices for the given language (local first). */
    fun voices(locale: Locale): List<Voice> = runCatching {
        tts.voices.orEmpty()
            .filter { it.locale.language == locale.language && !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            .sortedWith(compareBy({ it.isNetworkConnectionRequired }, { it.name }))
    }.getOrDefault(emptyList())

    suspend fun synthesize(text: String, locale: Locale, voice: Voice?, rate: Float, pitch: Float, out: File): File {
        check(awaitReady()) { "Aucun moteur de synthèse vocale n'est disponible sur ce téléphone." }
        val res = tts.setLanguage(locale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            error("La langue ${locale.displayLanguage} n'est pas installée dans la synthèse vocale du téléphone.")
        }
        if (voice != null) tts.voice = voice
        tts.setSpeechRate(rate)
        tts.setPitch(pitch)
        val id = "tts_${System.nanoTime()}"
        val done = CompletableDeferred<Boolean>()
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { if (utteranceId == id) done.complete(true) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { if (utteranceId == id) done.complete(false) }
            override fun onError(utteranceId: String?, errorCode: Int) { if (utteranceId == id) done.complete(false) }
        })
        val r = tts.synthesizeToFile(text, Bundle(), out, id)
        check(r == TextToSpeech.SUCCESS) { "La synthèse vocale a refusé le texte." }
        val ok = withTimeout(120_000) { done.await() }
        check(ok && out.exists() && out.length() > 1000) { "La synthèse vocale a échoué." }
        return out
    }

    fun shutdown() = runCatching { tts.shutdown() }
}
