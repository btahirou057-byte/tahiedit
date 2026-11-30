package com.tahiedit.app.ai

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Finds shot changes in a video by comparing colour histograms and downscaled luminance of
 * frames sampled along the clip. Also scores segments by motion so the auto montage can keep the
 * liveliest parts.
 */
object SceneDetector {

    data class Analysis(
        /** Cut positions in source milliseconds. */
        val cuts: List<Long>,
        /** (time ms, motion 0..1) samples. */
        val motion: List<Pair<Long, Float>>,
    )

    fun analyze(
        context: Context,
        uri: Uri,
        startMs: Long,
        endMs: Long,
        isCancelled: () -> Boolean = { false },
        onProgress: (Float) -> Unit = {},
    ): Analysis {
        val r = MediaMetadataRetriever()
        r.setDataSource(context, uri)
        val span = (endMs - startMs).coerceAtLeast(1)
        val step = max(400L, span / 180)
        val times = generateSequence(startMs) { it + step }.takeWhile { it < endMs }.toList()
        val hists = ArrayList<FloatArray>()
        val lumas = ArrayList<FloatArray>()
        try {
            times.forEachIndexed { i, t ->
                if (isCancelled()) return@forEachIndexed
                val bmp = frame(r, t)
                if (bmp != null) {
                    hists.add(histogram(bmp))
                    lumas.add(luma(bmp))
                    bmp.recycle()
                } else {
                    hists.add(hists.lastOrNull() ?: FloatArray(48))
                    lumas.add(lumas.lastOrNull() ?: FloatArray(32 * 32))
                }
                onProgress((i + 1f) / times.size)
            }
        } finally {
            runCatching { r.release() }
        }
        val n = hists.size
        if (n < 2) return Analysis(emptyList(), emptyList())
        val scores = FloatArray(n)
        val motion = ArrayList<Pair<Long, Float>>()
        for (i in 1 until n) {
            var h = 0f
            for (k in hists[i].indices) h += abs(hists[i][k] - hists[i - 1][k])
            h /= 2f // 0..1 per channel set
            var l = 0f
            for (k in lumas[i].indices) l += abs(lumas[i][k] - lumas[i - 1][k])
            l /= lumas[i].size
            scores[i] = h / 3f * 0.6f + l * 0.4f * 3f
            motion.add(times[i] to (l * 4f).coerceIn(0f, 1f))
        }
        val mean = scores.average().toFloat()
        val sd = sqrt(scores.map { (it - mean) * (it - mean) }.average()).toFloat()
        val threshold = max(0.22f, mean + 2.5f * sd)
        val cuts = ArrayList<Long>()
        for (i in 1 until n) {
            val isPeak = scores[i] >= threshold &&
                scores[i] >= scores.getOrElse(i - 1) { 0f } && scores[i] >= scores.getOrElse(i + 1) { 0f }
            if (isPeak) {
                // The cut happened between the two samples.
                val t = (times[i - 1] + times[i]) / 2
                if (t - startMs > 500 && endMs - t > 500 && (cuts.isEmpty() || t - cuts.last() > 800)) cuts.add(t)
            }
        }
        return Analysis(cuts, motion)
    }

    private fun frame(r: MediaMetadataRetriever, ms: Long): Bitmap? = runCatching {
        if (Build.VERSION.SDK_INT >= 27) {
            r.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST, 96, 96)
        } else {
            r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST)?.let {
                val s = Bitmap.createScaledBitmap(it, 96, 96 * it.height / it.width.coerceAtLeast(1), true)
                if (s != it) it.recycle()
                s
            }
        }
    }.getOrNull()

    private fun histogram(b: Bitmap): FloatArray {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        val h = FloatArray(48)
        for (p in px) {
            h[(p shr 20) and 0xF]++
            h[16 + ((p shr 12) and 0xF)]++
            h[32 + ((p shr 4) and 0xF)]++
        }
        for (i in h.indices) h[i] /= px.size
        return h
    }

    private fun luma(b: Bitmap): FloatArray {
        val s = Bitmap.createScaledBitmap(b, 32, 32, true)
        val px = IntArray(32 * 32)
        s.getPixels(px, 0, 32, 0, 0, 32, 32)
        if (s != b) s.recycle()
        return FloatArray(px.size) {
            val p = px[it]
            (((p shr 16) and 0xFF) * 0.299f + ((p shr 8) and 0xFF) * 0.587f + (p and 0xFF) * 0.114f) / 255f
        }
    }
}
