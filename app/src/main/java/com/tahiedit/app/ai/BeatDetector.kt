package com.tahiedit.app.ai

import android.content.Context
import android.net.Uri
import com.tahiedit.app.media.AudioDecoder
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Tempo and beat tracking: spectral-flux onset envelope, tempo by autocorrelation (60–180 BPM),
 * then the beat grid phase that best matches the onsets, refined to local onset peaks.
 */
object BeatDetector {

    data class Result(val bpm: Float, val beatsMs: List<Long>)

    private const val RATE = 11025
    private const val FRAME = 1024
    private const val HOP = 256

    fun detect(context: Context, uri: Uri, isCancelled: () -> Boolean = { false }, onProgress: (Float) -> Unit = {}): Result {
        val fft = Fft(FRAME)
        val win = Fft.hann(FRAME)
        val ring = FloatArray(FRAME)
        var filled = 0
        var writePos = 0
        var sinceHop = 0
        val onsets = ArrayList<Float>()
        var prevMag = DoubleArray(FRAME / 2)
        val re = DoubleArray(FRAME)
        val im = DoubleArray(FRAME)

        AudioDecoder.decode(context, uri, RATE, isCancelled = isCancelled, onProgress = { onProgress(it * 0.85f) }) { s, n ->
            for (i in 0 until n) {
                // Circular buffer: writePos is the oldest sample once the buffer is full.
                ring[writePos] = s[i] / 32768f
                writePos = (writePos + 1) % FRAME
                if (filled < FRAME) filled++
                sinceHop++
                if (filled == FRAME && sinceHop >= HOP) {
                    sinceHop = 0
                    for (k in 0 until FRAME) { re[k] = ring[(writePos + k) % FRAME] * win[k]; im[k] = 0.0 }
                    fft.forward(re, im)
                    var flux = 0.0
                    val mag = DoubleArray(FRAME / 2)
                    for (k in 1 until FRAME / 2) {
                        mag[k] = Math.log1p(hypot(re[k], im[k]) * 10)
                        val d = mag[k] - prevMag[k]
                        if (d > 0) flux += d
                    }
                    prevMag = mag
                    onsets.add(flux.toFloat())
                }
            }
        }
        if (onsets.size < 50) return Result(0f, emptyList())
        val env = normalize(onsets)
        val fps = RATE.toFloat() / HOP // envelope frames per second
        // Tempo via autocorrelation with a mild preference around 120 BPM.
        val minLag = (fps * 60 / 180).toInt()
        val maxLag = (fps * 60 / 60).toInt()
        var bestLag = minLag
        var best = -1.0
        for (lag in minLag..maxLag) {
            var acc = 0.0
            for (i in lag until env.size) acc += env[i] * env[i - lag]
            val bpm = 60.0 * fps / lag
            val weight = Math.exp(-0.5 * Math.pow(Math.log(bpm / 120.0) / Math.log(2.0) / 1.0, 2.0))
            val score = acc / (env.size - lag) * weight
            if (score > best) { best = score; bestLag = lag }
        }
        // Phase: the offset whose beat grid collects the most onset energy.
        var bestPhase = 0
        var bestPhaseScore = -1.0
        for (ph in 0 until bestLag) {
            var acc = 0.0
            var i = ph
            while (i < env.size) { acc += env[i]; i += bestLag }
            if (acc > bestPhaseScore) { bestPhaseScore = acc; bestPhase = ph }
        }
        val beats = ArrayList<Long>()
        var i = bestPhase
        val radius = max(1, bestLag / 8)
        while (i < env.size) {
            var peak = i
            for (j in max(0, i - radius)..minOf(env.size - 1, i + radius)) if (env[j] > env[peak]) peak = j
            beats.add(((peak + FRAME / HOP / 2) * 1000f / fps).toLong())
            i += bestLag
        }
        onProgress(1f)
        return Result((60f * fps / bestLag), beats.distinct())
    }

    private fun normalize(x: List<Float>): FloatArray {
        // Remove a moving average so only sharp attacks remain.
        val n = x.size
        val out = FloatArray(n)
        val w = 16
        var sum = 0f
        for (i in 0 until n) {
            sum += x[i]
            if (i >= w) sum -= x[i - w]
            val avg = sum / minOf(i + 1, w)
            out[i] = max(0f, x[i] - avg)
        }
        val mean = out.average().toFloat()
        val sd = sqrt(out.map { (it - mean) * (it - mean) }.average()).toFloat().coerceAtLeast(1e-6f)
        for (i in 0 until n) out[i] = (out[i] - mean) / sd
        return out
    }
}
