package com.tahiedit.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.tahiedit.app.model.StickerOverlay
import com.tahiedit.app.model.TextAnim
import com.tahiedit.app.model.TextOverlay
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Animation state of a text or sticker at a given instant. */
data class OverlayAnimState(
    val visible: Boolean,
    val alpha: Float = 1f,
    val scale: Float = 1f,
    /** Offset as a fraction of the frame size. */
    val dx: Float = 0f,
    val dy: Float = 0f,
    /** Fraction of characters shown (typewriter). */
    val reveal: Float = 1f,
)

object OverlayRenderer {

    private const val ANIM_MS = 400f

    fun animState(startMs: Long, endMs: Long, animIn: TextAnim, animOut: TextAnim, timeMs: Long): OverlayAnimState {
        if (timeMs < startMs || timeMs >= endMs) return OverlayAnimState(false)
        val dur = (endMs - startMs).toFloat()
        val inDur = min(ANIM_MS, dur / 2)
        val outDur = min(ANIM_MS, dur / 2)
        var alpha = 1f
        var scale = 1f
        var dx = 0f
        var dy = 0f
        var reveal = 1f
        val u = (timeMs - startMs).toFloat()
        val v = (endMs - timeMs).toFloat()
        if (u < inDur || animIn == TextAnim.TYPEWRITER) {
            val p = (u / inDur).coerceIn(0f, 1f)
            val e = TimelineFx.easeOutCubic(p)
            when (animIn) {
                TextAnim.FADE -> alpha = p
                TextAnim.POP -> { scale = 0.3f + 0.7f * TimelineFx.easeOutBack(p); alpha = min(1f, p * 2) }
                TextAnim.SLIDE_UP -> { dy = 0.08f * (1 - e); alpha = p }
                TextAnim.SLIDE_DOWN -> { dy = -0.08f * (1 - e); alpha = p }
                TextAnim.SLIDE_LEFT -> { dx = 0.25f * (1 - e); alpha = p }
                TextAnim.ZOOM -> { scale = 2.2f - 1.2f * e; alpha = p }
                TextAnim.BOUNCE -> {
                    dy = -0.12f * (1 - p) * kotlin.math.abs(kotlin.math.cos(p * Math.PI * 2.5).toFloat())
                    alpha = min(1f, p * 3)
                }
                TextAnim.TYPEWRITER -> reveal = (u / min(dur * 0.6f, 60f * 25)).coerceIn(0f, 1f)
                TextAnim.NONE -> Unit
            }
        }
        if (v < outDur) {
            val p = (v / outDur).coerceIn(0f, 1f) // 1 → 0 as we reach the end
            val e = TimelineFx.easeOutCubic(p)
            when (animOut) {
                TextAnim.FADE, TextAnim.TYPEWRITER -> alpha *= p
                TextAnim.POP -> { scale *= 0.3f + 0.7f * e; alpha *= p }
                TextAnim.SLIDE_UP -> { dy -= 0.08f * (1 - e); alpha *= p }
                TextAnim.SLIDE_DOWN -> { dy += 0.08f * (1 - e); alpha *= p }
                TextAnim.SLIDE_LEFT -> { dx -= 0.25f * (1 - e); alpha *= p }
                TextAnim.ZOOM -> { scale *= 1f + 1.2f * (1 - e); alpha *= p }
                TextAnim.BOUNCE -> { scale *= 0.6f + 0.4f * e; alpha *= p }
                TextAnim.NONE -> Unit
            }
        }
        return OverlayAnimState(true, alpha.coerceIn(0f, 1f), scale, dx, dy, reveal)
    }

    fun typeface(t: TextOverlay): Typeface {
        val style = when {
            t.font.bold && t.font.italic -> Typeface.BOLD_ITALIC
            t.font.bold -> Typeface.BOLD
            t.font.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        return Typeface.create(t.font.family, style)
    }

    private fun argb(c: Long) = c.toInt()

    /**
     * Draws a text overlay at the size it will have in a frame of [frameW]x[frameH] pixels
     * (before the overlay's own scale). [chars] limits the characters for the typewriter effect.
     */
    fun renderText(t: TextOverlay, frameW: Int, frameH: Int, chars: Int = t.text.length): Bitmap {
        val textSize = max(8f, t.sizeRel * frameH)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.textSize = textSize
            typeface = typeface(t)
            color = argb(t.color)
        }
        val shown = t.text.take(chars.coerceIn(0, t.text.length)).ifEmpty { " " }
        val maxWidth = (frameW * 0.9f).roundToInt().coerceAtLeast(10)
        val natural = t.text.lines().maxOf { ceil(paint.measureText(it)).toInt() }.coerceAtLeast(1)
        val layoutWidth = min(maxWidth, natural + 2)
        val align = when (t.align) {
            0 -> Layout.Alignment.ALIGN_NORMAL
            2 -> Layout.Alignment.ALIGN_OPPOSITE
            else -> Layout.Alignment.ALIGN_CENTER
        }
        val full = StaticLayout.Builder.obtain(t.text.ifEmpty { " " }, 0, t.text.length.coerceAtLeast(1), paint, layoutWidth)
            .setAlignment(align).setIncludePad(false).build()
        val layout = StaticLayout.Builder.obtain(shown, 0, shown.length, paint, layoutWidth)
            .setAlignment(align).setIncludePad(false).build()
        val padH = (textSize * 0.45f).roundToInt()
        val padV = (textSize * 0.25f).roundToInt()
        val stroke = t.strokeWidth * textSize * 0.12f
        val extra = (stroke + if (t.glow) textSize * 0.4f else if (t.shadow) textSize * 0.08f else 0f).roundToInt() + 2
        // Size from the full text so the typewriter effect does not move the box.
        val w = layoutWidth + 2 * (padH + extra)
        val h = full.height + 2 * (padV + extra)
        val bmp = Bitmap.createBitmap(w.coerceAtLeast(2), h.coerceAtLeast(2), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (Color.alpha(argb(t.backgroundColor)) > 0) {
            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = argb(t.backgroundColor) }
            c.drawRoundRect(RectF(extra.toFloat(), extra.toFloat(), (w - extra).toFloat(), (h - extra).toFloat()), textSize * 0.3f, textSize * 0.3f, bg)
        }
        c.translate((padH + extra).toFloat(), (padV + extra).toFloat())
        if (stroke > 0f) {
            val strokePaint = TextPaint(paint).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeJoin = Paint.Join.ROUND
                color = argb(t.strokeColor)
            }
            StaticLayout.Builder.obtain(shown, 0, shown.length, strokePaint, layoutWidth)
                .setAlignment(align).setIncludePad(false).build().draw(c)
        }
        if (t.glow) {
            // Neon: draw a soft halo of the text colour under the text.
            val glowPaint = TextPaint(paint).apply { setShadowLayer(textSize * 0.35f, 0f, 0f, argb(t.color)) }
            StaticLayout.Builder.obtain(shown, 0, shown.length, glowPaint, layoutWidth)
                .setAlignment(align).setIncludePad(false).build().let { it.draw(c); it.draw(c) }
        } else if (t.shadow) paint.setShadowLayer(textSize * 0.08f, 0f, textSize * 0.04f, 0x99000000.toInt())
        layout.draw(c)
        return bmp
    }

    fun renderSticker(context: Context, s: StickerOverlay, frameH: Int): Bitmap? {
        val size = max(16, (s.sizeRel * frameH).roundToInt())
        if (s.imagePath != null) {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(s.imagePath, opts)
            if (opts.outWidth <= 0) return null
            var sample = 1
            while (max(opts.outWidth, opts.outHeight) / (sample * 2) >= size) sample *= 2
            val bmp = BitmapFactory.decodeFile(s.imagePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
            val k = size.toFloat() / max(bmp.width, bmp.height)
            return Bitmap.createScaledBitmap(bmp, max(1, (bmp.width * k).roundToInt()), max(1, (bmp.height * k).roundToInt()), true)
        }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size * 0.8f }
        val w = ceil(paint.measureText(s.emoji)).toInt().coerceAtLeast(1) + 8
        val fm = paint.fontMetricsInt
        val h = (fm.descent - fm.ascent) + 8
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(bmp).drawText(s.emoji, 4f, (4 - fm.ascent).toFloat(), paint)
        return bmp
    }

    /** Solid square used for fades and flashes. */
    fun solid(rgb: Int): Bitmap {
        val b = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        b.eraseColor(0xFF000000.toInt() or rgb)
        return b
    }
}
