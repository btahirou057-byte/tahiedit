package com.tahiedit.app.ai

import android.content.Context
import android.net.Uri
import com.tahiedit.app.media.AudioDecoder
import com.tahiedit.app.media.WavReader
import com.tahiedit.app.media.WavWriter
import java.io.File
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Background-noise removal by spectral gating:
 * 1. the noise fingerprint is learnt from the quietest 10 % of the recording,
 * 2. each short-time spectrum is attenuated where it does not rise above that fingerprint
 *    (Wiener-style gain with time/frequency smoothing to avoid "musical noise"),
 * 3. the signal is rebuilt by overlap-add.
 * Everything streams through WAV files, so long videos work on low-memory phones.
 */
object NoiseReducer {

    private const val N = 1024
    private const val HOP = N / 4

    fun process(
        context: Context,
        source: Uri,
        out: File,
        strength: Float,
        isCancelled: () -> Boolean = { false },
        onProgress: (Float) -> Unit = {},
    ) {
        val tmp = File(context.cacheDir, "denoise_src_${System.nanoTime()}.wav")
        try {
            AudioDecoder.decodeToWav(context, source, tmp, 0, isCancelled) { onProgress(it * 0.35f) }
            if (isCancelled()) return
            val fft = Fft(N)
            val win = Fft.hann(N)

            // Pass 1: frame energies.
            val energies = ArrayList<Float>()
            forEachFrame(tmp, win, fft, isCancelled) { re, im, _ ->
                var e = 0.0
                for (k in 0..N / 2) e += re[k] * re[k] + im[k] * im[k]
                energies.add(e.toFloat())
            }
            if (energies.isEmpty()) error("Audio trop court")
            val sorted = energies.sorted()
            val threshold = sorted[(sorted.size * 0.1).toInt().coerceIn(0, sorted.size - 1)]
            onProgress(0.5f)

            // Pass 2: noise fingerprint from the quiet frames.
            val noise = DoubleArray(N / 2 + 1)
            var count = 0
            var idx = 0
            forEachFrame(tmp, win, fft, isCancelled) { re, im, _ ->
                if (energies[idx++] <= threshold) {
                    for (k in 0..N / 2) noise[k] += re[k] * re[k] + im[k] * im[k]
                    count++
                }
            }
            for (k in noise.indices) noise[k] /= max(1, count)
            onProgress(0.6f)

            // Pass 3: gating + overlap-add.
            val alpha = 1.0 + 2.5 * strength
            val floor = (0.2 - 0.15 * strength).coerceAtLeast(0.03)
            val smoothed = DoubleArray(N / 2 + 1) { 1.0 }
            val gains = DoubleArray(N / 2 + 1)
            val ola = DoubleArray(N + HOP)
            val writer = WavWriter(out, 1)
            val outBuf = FloatArray(HOP)
            var sampleRate = 44100
            WavReader(tmp).use { sampleRate = it.sampleRate }
            val total = energies.size
            var frameNo = 0
            forEachFrame(tmp, win, fft, isCancelled) { re, im, _ ->
                for (k in 0..N / 2) {
                    val p = re[k] * re[k] + im[k] * im[k]
                    val g = if (p <= 1e-12) floor else max(floor, 1.0 - alpha * noise[k] / p)
                    gains[k] = sqrt(g)
                }
                for (k in 0..N / 2) {
                    val prev = if (k > 0) gains[k - 1] else gains[k]
                    val next = if (k < N / 2) gains[k + 1] else gains[k]
                    val fSmooth = 0.25 * prev + 0.5 * gains[k] + 0.25 * next
                    // Fast attack (speech onsets), slower release.
                    smoothed[k] = if (fSmooth > smoothed[k]) 0.3 * smoothed[k] + 0.7 * fSmooth else 0.65 * smoothed[k] + 0.35 * fSmooth
                    re[k] *= smoothed[k]; im[k] *= smoothed[k]
                    if (k in 1 until N / 2) { re[N - k] = re[k]; im[N - k] = -im[k] }
                }
                fft.inverse(re, im)
                for (i in 0 until N) ola[i] += re[i] * win[i] / 1.5
                for (i in 0 until HOP) outBuf[i] = ola[i].toFloat()
                // Frames start N - HOP samples before the signal: drop that latency to stay in sync.
                if (frameNo >= (N - HOP) / HOP) writer.writeFloats(outBuf, HOP)
                System.arraycopy(ola, HOP, ola, 0, N)
                for (i in N until N + HOP) ola[i] = 0.0
                frameNo++
                if (frameNo % 200 == 0) onProgress(0.6f + 0.4f * frameNo / total)
            }
            writer.close(sampleRate)
            onProgress(1f)
        } finally {
            tmp.delete()
        }
    }

    /** Hann-windowed frames with hop N/4, starting N - HOP samples before the signal (zero padded). */
    private fun forEachFrame(
        wav: File, win: DoubleArray, fft: Fft, isCancelled: () -> Boolean,
        block: (DoubleArray, DoubleArray, Int) -> Unit,
    ) {
        WavReader(wav).use { r ->
            val frame = DoubleArray(N)
            val re = DoubleArray(N)
            val im = DoubleArray(N)
            val hop = FloatArray(HOP)
            var index = 0
            var ended = false
            var tail = N / HOP - 1 // extra frames to flush the end
            while (!isCancelled()) {
                var got = if (ended) -1 else r.read(hop)
                if (got <= 0) {
                    ended = true
                    if (tail-- <= 0) break
                    got = 0
                }
                System.arraycopy(frame, HOP, frame, 0, N - HOP)
                for (i in 0 until HOP) frame[N - HOP + i] = if (i < got) hop[i].toDouble() else 0.0
                for (i in 0 until N) { re[i] = frame[i] * win[i]; im[i] = 0.0 }
                fft.forward(re, im)
                block(re, im, index++)
            }
        }
    }
}
