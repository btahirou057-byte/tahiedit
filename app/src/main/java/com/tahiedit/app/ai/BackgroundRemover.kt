package com.tahiedit.app.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.tahiedit.app.media.MediaProbe
import java.io.File
import java.nio.ByteOrder

/**
 * Person cut-out for photos with ML Kit selfie segmentation (on-device model, no internet).
 * The result can replace the photo's background with a colour or a blur, or become a sticker.
 */
object BackgroundRemover {

    enum class Mode(val label: String) { TRANSPARENT("Transparent (autocollant)"), COLOR("Couleur unie"), BLUR("Flou") }

    fun process(context: Context, uri: Uri, mode: Mode, color: Int, out: File, maxSide: Int = 1600): File {
        val src = MediaProbe.decodeImage(context, uri, maxSide) ?: error("Image illisible")
        val input = if (src.config == Bitmap.Config.ARGB_8888) src else src.copy(Bitmap.Config.ARGB_8888, true)
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .enableRawSizeMask()
            .build()
        val segmenter = Segmentation.getClient(options)
        try {
            val mask = Tasks.await(segmenter.process(InputImage.fromBitmap(input, 0)))
            val mw = mask.width
            val mh = mask.height
            val buf = mask.buffer.order(ByteOrder.nativeOrder())
            buf.rewind()
            val conf = FloatArray(mw * mh) { buf.float }
            val w = input.width
            val h = input.height
            val px = IntArray(w * h)
            input.getPixels(px, 0, w, 0, 0, w, h)
            val bg: IntArray? = when (mode) {
                Mode.BLUR -> {
                    val small = Bitmap.createScaledBitmap(input, (w / 16).coerceAtLeast(1), (h / 16).coerceAtLeast(1), true)
                    val blurred = Bitmap.createScaledBitmap(small, w, h, true)
                    IntArray(w * h).also { blurred.getPixels(it, 0, w, 0, 0, w, h); blurred.recycle(); small.recycle() }
                }
                else -> null
            }
            for (y in 0 until h) {
                val my = (y.toLong() * mh / h).toInt().coerceIn(0, mh - 1)
                for (x in 0 until w) {
                    val mx = (x.toLong() * mw / w).toInt().coerceIn(0, mw - 1)
                    // Soften the mask edge a little.
                    val a = ((conf[my * mw + mx] - 0.25f) / 0.5f).coerceIn(0f, 1f)
                    val i = y * w + x
                    val p = px[i]
                    when (mode) {
                        Mode.TRANSPARENT -> px[i] = ((a * 255).toInt() shl 24) or (p and 0xFFFFFF)
                        Mode.COLOR -> px[i] = blend(p, color, a)
                        Mode.BLUR -> px[i] = blend(p, bg!![i], a)
                    }
                }
            }
            val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            result.setPixels(px, 0, w, 0, 0, w, h)
            val finalBmp = if (mode == Mode.TRANSPARENT) trim(result) else result
            out.outputStream().use {
                finalBmp.compress(if (mode == Mode.TRANSPARENT) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 94, it)
            }
            return out
        } finally {
            segmenter.close()
        }
    }

    private fun blend(fg: Int, bg: Int, a: Float): Int {
        val r = (((fg shr 16) and 0xFF) * a + ((bg shr 16) and 0xFF) * (1 - a)).toInt()
        val g = (((fg shr 8) and 0xFF) * a + ((bg shr 8) and 0xFF) * (1 - a)).toInt()
        val b = ((fg and 0xFF) * a + (bg and 0xFF) * (1 - a)).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** Crops transparent borders so the sticker is easy to place. */
    private fun trim(b: Bitmap): Bitmap {
        val w = b.width
        val h = b.height
        val px = IntArray(w * h)
        b.getPixels(px, 0, w, 0, 0, w, h)
        var minX = w; var minY = h; var maxX = -1; var maxY = -1
        for (y in 0 until h) for (x in 0 until w) {
            if ((px[y * w + x] ushr 24) > 16) {
                if (x < minX) minX = x; if (x > maxX) maxX = x
                if (y < minY) minY = y; if (y > maxY) maxY = y
            }
        }
        if (maxX < 0) return b
        val out = Bitmap.createBitmap(maxX - minX + 1, maxY - minY + 1, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(b, -minX.toFloat(), -minY.toFloat(), Paint())
        return out
    }
}
