package com.tahiedit.app.ai

import android.content.Context
import android.net.Uri
import com.tahiedit.app.media.MediaProbe
import com.tahiedit.app.model.Adjustments
import com.tahiedit.app.model.Clip
import kotlin.math.max
import kotlin.math.sqrt

/**
 * "Améliorer la qualité": measures exposure, contrast, colour cast and saturation on frames of the
 * clip and computes corrective adjustments (levels, white balance, vibrance, sharpening).
 */
object AutoEnhance {

    data class Report(val adjust: Adjustments, val notes: List<String>)

    fun analyze(context: Context, clip: Clip): Report {
        val uri = Uri.parse(clip.uri)
        val times = if (clip.isImage) listOf(0L) else {
            val span = clip.trimEndMs - clip.trimStartMs
            (1..5).map { clip.trimStartMs + span * it / 6 }
        }
        var sumL = 0.0; var sumL2 = 0.0; var n = 0L
        var sumR = 0.0; var sumG = 0.0; var sumB = 0.0; var sumS = 0.0
        val hist = IntArray(256)
        for (t in times) {
            val bmp = MediaProbe.frameAt(context, uri, t, clip.isImage, 160) ?: continue
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            bmp.recycle()
            for (p in px) {
                val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
                val l = 0.299 * r + 0.587 * g + 0.114 * b
                hist[l.toInt().coerceIn(0, 255)]++
                sumL += l; sumL2 += l * l; n++
                sumR += r; sumG += g; sumB += b
                val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
                sumS += if (mx == 0) 0.0 else (mx - mn).toDouble() / mx
            }
        }
        if (n == 0L) return Report(Adjustments(sharpen = 0.3f), listOf("Analyse impossible, netteté ajoutée."))
        val mean = sumL / n / 255
        val sd = sqrt(max(0.0, sumL2 / n - (sumL / n) * (sumL / n))) / 255
        val sat = sumS / n
        val rAvg = sumR / n; val bAvg = sumB / n
        // Percentiles for levels.
        fun pct(q: Double): Int {
            var acc = 0L
            val target = (n * q).toLong()
            for (i in 0..255) { acc += hist[i]; if (acc >= target) return i }
            return 255
        }
        val lo = pct(0.01); val hi = pct(0.99)
        val notes = ArrayList<String>()
        var brightness = ((0.48 - mean) * 1.3).toFloat().coerceIn(-0.35f, 0.4f)
        if (kotlin.math.abs(brightness) < 0.03f) brightness = 0f else notes.add(if (brightness > 0) "Image éclaircie" else "Image assombrie")
        val range = (hi - lo).coerceAtLeast(1) / 255.0
        var contrast = when {
            range < 0.75 || sd < 0.18 -> ((0.22 - sd) * 2.2 + (1 - range) * 0.4).toFloat().coerceIn(0.05f, 0.45f)
            sd > 0.30 -> -0.1f
            else -> 0.06f
        }
        if (contrast > 0.08f) notes.add("Contraste renforcé") else if (contrast < 0f) notes.add("Contraste adouci")
        if (kotlin.math.abs(contrast) < 0.02f) contrast = 0f
        var saturation = when {
            sat < 0.18 -> 30f
            sat < 0.28 -> 18f
            sat > 0.55 -> -10f
            else -> 8f
        }
        if (saturation >= 18f) notes.add("Couleurs ravivées")
        val cast = (rAvg - bAvg) / 255
        var temperature = (-cast * 1.4).toFloat().coerceIn(-0.4f, 0.4f)
        if (kotlin.math.abs(temperature) < 0.05f) temperature = 0f else notes.add("Balance des blancs corrigée")
        notes.add("Netteté améliorée")
        return Report(
            clip.adjust.copy(
                brightness = brightness, contrast = contrast, saturation = saturation,
                temperature = temperature, sharpen = max(clip.adjust.sharpen, 0.35f),
            ),
            notes,
        )
    }
}
