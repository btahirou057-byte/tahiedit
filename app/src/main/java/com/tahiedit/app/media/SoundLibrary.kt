package com.tahiedit.app.media

import android.content.Context
import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Built-in sound effects and beat loops. They are synthesised on the phone (no copyrighted
 * samples, no download) and written once as WAV files that the editor uses like any audio file.
 */
object SoundLibrary {

    data class Sound(val id: String, val name: String, val emoji: String, val isLoop: Boolean = false)

    val effects = listOf(
        Sound("whoosh", "Whoosh", "💨"),
        Sound("pop", "Pop", "🫧"),
        Sound("click", "Clic", "🖱️"),
        Sound("ding", "Ding", "🔔"),
        Sound("boom", "Boom", "💥"),
        Sound("riser", "Montée", "🚀"),
        Sound("applause", "Applaudissements", "👏"),
        Sound("swipe", "Swipe", "👉"),
        Sound("glitch", "Glitch", "📺"),
        Sound("heartbeat", "Cœur", "❤️"),
        Sound("camera", "Photo", "📸"),
        Sound("success", "Succès", "✅"),
    )

    val loops = listOf(
        Sound("loop_pop", "Pop énergique · 120 BPM", "🎵", true),
        Sound("loop_chill", "Chill · 90 BPM", "🌙", true),
        Sound("loop_hiphop", "Hip-hop · 95 BPM", "🎧", true),
        Sound("loop_dance", "Dance · 128 BPM", "🪩", true),
    )

    private const val SR = 44100

    fun fileFor(context: Context, sound: Sound): File {
        val dir = File(context.filesDir, "sounds").apply { mkdirs() }
        val f = File(dir, "${sound.id}.wav")
        if (!f.exists() || f.length() < 100) {
            val data = synth(sound.id)
            val tmp = File(dir, "${sound.id}.tmp")
            val w = WavWriter(tmp, 1)
            w.writeFloats(data)
            w.close(SR)
            tmp.renameTo(f)
        }
        return f
    }

    private fun synth(id: String): FloatArray = when (id) {
        "whoosh" -> noiseSweep(0.7f, 300f, 4000f, true)
        "swipe" -> noiseSweep(0.3f, 2000f, 7000f, false)
        "pop" -> pop()
        "click" -> click()
        "ding" -> bell(1318.5f, 1.6f)
        "boom" -> boom()
        "riser" -> riser()
        "applause" -> applause()
        "glitch" -> glitch()
        "heartbeat" -> heartbeat()
        "camera" -> camera()
        "success" -> success()
        "loop_pop" -> beatLoop(120, 8, pattern = "pop")
        "loop_chill" -> beatLoop(90, 8, pattern = "chill")
        "loop_hiphop" -> beatLoop(95, 8, pattern = "hiphop")
        "loop_dance" -> beatLoop(128, 8, pattern = "dance")
        else -> FloatArray(SR / 2)
    }

    private fun len(sec: Float) = FloatArray((sec * SR).toInt())

    private fun noiseSweep(sec: Float, f0: Float, f1: Float, up: Boolean): FloatArray {
        val out = len(sec)
        val rnd = Random(7)
        var low = 0f
        var band = 0f
        for (i in out.indices) {
            val t = i.toFloat() / out.size
            val env = sin(PI * t).toFloat().pow(1.5f)
            val f = if (up) f0 + (f1 - f0) * t else f1 + (f0 - f1) * t
            // State-variable filter for a moving band-pass.
            val k = (2 * sin(PI * f / SR)).toFloat()
            val x = rnd.nextFloat() * 2 - 1
            low += k * band
            val high = x - low - 0.5f * band
            band += k * high
            out[i] = band * env * 0.6f
        }
        return out
    }

    private fun pop(): FloatArray {
        val out = len(0.18f)
        var phase = 0.0
        for (i in out.indices) {
            val t = i.toFloat() / SR
            val f = 900 * exp(-t * 30.0) + 180
            phase += 2 * PI * f / SR
            out[i] = (sin(phase) * exp(-t * 28.0) * 0.9).toFloat()
        }
        return out
    }

    private fun click(): FloatArray {
        val out = len(0.05f)
        val rnd = Random(3)
        for (i in out.indices) {
            val t = i.toFloat() / SR
            out[i] = ((rnd.nextFloat() * 2 - 1) * 0.5f + sin(2 * PI * 3000 * t).toFloat() * 0.5f) * exp(-t * 180.0).toFloat()
        }
        return out
    }

    private fun bell(f: Float, sec: Float): FloatArray {
        val out = len(sec)
        val partials = floatArrayOf(1f, 2.0f, 2.76f, 5.4f)
        val amps = floatArrayOf(0.6f, 0.25f, 0.15f, 0.08f)
        for (i in out.indices) {
            val t = i.toFloat() / SR
            var s = 0.0
            for (p in partials.indices) s += amps[p] * sin(2 * PI * f * partials[p] * t) * exp(-t * (2.5 + p * 2.0))
            out[i] = s.toFloat() * 0.8f
        }
        return out
    }

    private fun boom(): FloatArray {
        val out = len(1.4f)
        val rnd = Random(11)
        var phase = 0.0
        for (i in out.indices) {
            val t = i.toFloat() / SR
            val f = 40 + 90 * exp(-t * 8.0)
            phase += 2 * PI * f / SR
            val noise = (rnd.nextFloat() * 2 - 1) * exp(-t * 25.0) * 0.4
            out[i] = ((sin(phase) * exp(-t * 2.6) + noise) * 0.95).toFloat().coerceIn(-1f, 1f)
        }
        return out
    }

    private fun riser(): FloatArray {
        val out = len(2.2f)
        val noise = noiseSweep(2.2f, 200f, 8000f, true)
        var phase = 0.0
        for (i in out.indices) {
            val t = i.toFloat() / out.size
            val f = 150 * 2.0.pow(t * 3.0)
            phase += 2 * PI * f / SR
            val saw = ((phase / (2 * PI)) % 1.0) * 2 - 1
            out[i] = (saw * 0.25 * t + noise[i] * 0.8).toFloat()
        }
        return out
    }

    private fun applause(): FloatArray {
        val out = len(3f)
        val rnd = Random(5)
        // Many short claps with random timing and tone.
        repeat(420) {
            val start = rnd.nextInt(out.size - SR / 10)
            val dec = 60 + rnd.nextFloat() * 80
            val gain = 0.15f + rnd.nextFloat() * 0.2f
            for (j in 0 until SR / 12) {
                val t = j.toFloat() / SR
                out[start + j] += (rnd.nextFloat() * 2 - 1) * exp(-t * dec) * gain
            }
        }
        for (i in out.indices) {
            val t = i.toFloat() / out.size
            val env = if (t < 0.1f) t / 0.1f else if (t > 0.75f) (1 - t) / 0.25f else 1f
            out[i] = (out[i] * env).coerceIn(-1f, 1f)
        }
        return out
    }

    private fun glitch(): FloatArray {
        val out = len(0.6f)
        val rnd = Random(9)
        var i = 0
        while (i < out.size) {
            val seg = (SR * (0.01f + rnd.nextFloat() * 0.05f)).toInt()
            val f = 100 + rnd.nextFloat() * 2000
            val square = rnd.nextBoolean()
            for (j in 0 until seg) {
                if (i + j >= out.size) break
                val t = j.toFloat() / SR
                val s = sin(2 * PI * f * t)
                out[i + j] = (if (square) (if (s > 0) 0.35 else -0.35) else s * 0.4).toFloat()
            }
            i += seg
        }
        return out
    }

    private fun heartbeat(): FloatArray {
        val out = len(1.6f)
        fun thump(at: Float, gain: Float) {
            val s = (at * SR).toInt()
            var phase = 0.0
            for (j in 0 until SR / 5) {
                if (s + j >= out.size) break
                val t = j.toFloat() / SR
                phase += 2 * PI * (55 + 40 * exp(-t * 20.0)) / SR
                out[s + j] += (sin(phase) * exp(-t * 18.0) * gain).toFloat()
            }
        }
        thump(0f, 0.95f); thump(0.25f, 0.7f); thump(0.8f, 0.95f); thump(1.05f, 0.7f)
        return out
    }

    private fun camera(): FloatArray {
        val c1 = click()
        val out = len(0.35f)
        for (i in c1.indices) out[i] += c1[i]
        val rnd = Random(2)
        val off = (0.08f * SR).toInt()
        for (j in 0 until (0.2f * SR).toInt()) {
            val t = j.toFloat() / SR
            out[off + j] += (rnd.nextFloat() * 2 - 1) * exp(-t * 30.0).toFloat() * 0.4f
        }
        return out
    }

    private fun success(): FloatArray {
        val out = len(0.9f)
        val notes = floatArrayOf(523.25f, 659.25f, 783.99f, 1046.5f)
        notes.forEachIndexed { n, f ->
            val s = (n * 0.12f * SR).toInt()
            for (j in 0 until (0.5f * SR).toInt()) {
                if (s + j >= out.size) break
                val t = j.toFloat() / SR
                out[s + j] += (sin(2 * PI * f * t) * exp(-t * 6.0) * 0.3).toFloat()
            }
        }
        return out
    }

    /** A drum + bass + chord loop, [bars] bars of 4/4. */
    private fun beatLoop(bpm: Int, bars: Int, pattern: String): FloatArray {
        val beat = 60f / bpm
        val total = beat * 4 * bars
        val out = len(total)
        val rnd = Random(bpm)
        fun add(at: Float, data: (Float) -> Float, sec: Float, gain: Float) {
            val s = (at * SR).toInt()
            for (j in 0 until (sec * SR).toInt()) {
                if (s + j >= out.size) break
                out[s + j] += data(j.toFloat() / SR) * gain
            }
        }
        val kick = { t: Float -> (sin(2 * PI * (50 + 120 * exp(-t * 35.0)) * t) * exp(-t * 9.0)).toFloat() }
        val snare = { t: Float -> ((rnd.nextFloat() * 2 - 1) * exp(-t * 22.0) + sin(2 * PI * 190 * t) * exp(-t * 30.0) * 0.5).toFloat() }
        val hat = { t: Float -> ((rnd.nextFloat() * 2 - 1) * exp(-t * 90.0)).toFloat() }
        val roots = when (pattern) {
            "chill" -> floatArrayOf(110f, 87.31f, 130.81f, 98f)
            "hiphop" -> floatArrayOf(73.42f, 82.41f, 65.41f, 87.31f)
            "dance" -> floatArrayOf(110f, 130.81f, 98f, 87.31f)
            else -> floatArrayOf(130.81f, 98f, 110f, 87.31f)
        }
        val steps = bars * 16
        for (st in 0 until steps) {
            val at = st * beat / 4
            val inBar = st % 16
            when (pattern) {
                "dance" -> {
                    if (inBar % 4 == 0) add(at, kick, 0.35f, 0.9f)
                    if (inBar % 4 == 2) add(at, hat, 0.08f, 0.35f)
                    if (inBar == 4 || inBar == 12) add(at, snare, 0.25f, 0.45f)
                }
                "hiphop" -> {
                    if (inBar == 0 || inBar == 7 || inBar == 10) add(at, kick, 0.4f, 0.95f)
                    if (inBar == 4 || inBar == 12) add(at, snare, 0.3f, 0.55f)
                    if (inBar % 2 == 0) add(at, hat, 0.05f, 0.22f)
                }
                "chill" -> {
                    if (inBar == 0 || inBar == 9) add(at, kick, 0.4f, 0.7f)
                    if (inBar == 4 || inBar == 12) add(at, snare, 0.25f, 0.3f)
                    if (inBar % 4 == 2) add(at, hat, 0.05f, 0.15f)
                }
                else -> {
                    if (inBar % 4 == 0) add(at, kick, 0.35f, 0.85f)
                    if (inBar == 4 || inBar == 12) add(at, snare, 0.25f, 0.5f)
                    if (inBar % 2 == 1) add(at, hat, 0.06f, 0.25f)
                }
            }
            // Bass on eighth notes, chord pad each bar.
            val bar = st / 16
            val root = roots[bar % roots.size]
            if (st % 2 == 0) {
                add(at, { t -> (sin(2 * PI * root * t) * exp(-t * 6.0)).toFloat() }, beat / 2, 0.35f)
            }
            if (inBar == 0) {
                val chord = floatArrayOf(root * 2, root * 2 * 1.26f, root * 2 * 1.5f)
                add(at, { t ->
                    val env = (1 - exp(-t * 8.0)) * exp(-t * 0.6)
                    (chord.sumOf { sin(2 * PI * it * t) } / 3 * env).toFloat()
                }, beat * 4, if (pattern == "chill") 0.22f else 0.14f)
            }
        }
        // Soft limiter.
        for (i in out.indices) out[i] = (kotlin.math.tanh(out[i] * 0.9)).toFloat() * 0.9f
        return out
    }
}
