package com.tahiedit.app.engine

import com.tahiedit.app.model.ClipAnimation
import com.tahiedit.app.model.Project
import com.tahiedit.app.model.TransitionType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Whole-frame motion and colour applied at a given timeline instant: transitions between clips,
 * clip animations (Ken Burns, pop…) and beat-synced smart effects.
 *
 * The same maths drives the live preview (Compose transforms) and the export (a Media3
 * [MatrixTransformation] plus a colour overlay), so what you see is what you export.
 */
data class FrameFx(
    val scale: Float = 1f,
    /** Translation as a fraction of frame width/height (positive = right/down). */
    val tx: Float = 0f,
    val ty: Float = 0f,
    /** Clockwise degrees. */
    val rotation: Float = 0f,
    /** Solid colour drawn over the frame (fades / flashes), RGB only. */
    val overlayRgb: Int = 0x000000,
    val overlayAlpha: Float = 0f,
) {
    val isIdentity get() = scale == 1f && tx == 0f && ty == 0f && rotation == 0f && overlayAlpha <= 0f
}

class TimelineFx(project: Project) {

    private class Span(
        val start: Long,
        val end: Long,
        val anim: ClipAnimation,
        val clip: com.tahiedit.app.model.Clip,
    )

    private class Boundary(val at: Long, val type: TransitionType, val half: Long)

    private val spans: List<Span>
    private val boundaries: List<Boundary>
    private val beats: LongArray = project.timelineBeats().toLongArray()
    private val beatPulse = project.smartFx.beatPulse
    private val beatFlash = project.smartFx.beatFlash

    init {
        val s = ArrayList<Span>()
        val b = ArrayList<Boundary>()
        var t = 0L
        project.clips.forEachIndexed { i, c ->
            val d = c.durationMs
            s.add(Span(t, t + d, c.animation, c))
            val next = project.clips.getOrNull(i + 1)
            if (next != null && c.transitionOut.type != TransitionType.NONE) {
                val maxDur = (min(d, next.durationMs) * 0.8).toLong()
                val dur = min(c.transitionOut.durationMs, maxDur).coerceAtLeast(80)
                b.add(Boundary(t + d, c.transitionOut.type, dur / 2))
            }
            t += d
        }
        spans = s
        boundaries = b
    }

    val hasAnyEffect: Boolean
        get() = boundaries.isNotEmpty() || spans.any { it.anim != ClipAnimation.NONE || it.clip.keyframes.isNotEmpty() || it.clip.transform != com.tahiedit.app.model.Keyframe(0, 0f, 0f) } ||
            (beats.isNotEmpty() && (beatPulse || beatFlash))

    fun at(timeMs: Long): FrameFx {
        var scale = 1f
        var tx = 0f
        var ty = 0f
        var rot = 0f
        var color = 0x000000
        var alpha = 0f

        // Clip animation.
        val span = spans.firstOrNull { timeMs >= it.start && timeMs < it.end } ?: spans.lastOrNull()
        if (span != null && span.anim != ClipAnimation.NONE) {
            val dur = (span.end - span.start).coerceAtLeast(1)
            val u = ((timeMs - span.start).toFloat()).coerceIn(0f, dur.toFloat())
            val p = u / dur
            when (span.anim) {
                ClipAnimation.KEN_BURNS_IN -> scale *= 1f + 0.18f * smooth(p)
                ClipAnimation.KEN_BURNS_OUT -> scale *= 1.18f - 0.18f * smooth(p)
                ClipAnimation.PAN_LEFT -> { scale *= 1.18f; tx += 0.07f - 0.14f * smooth(p) }
                ClipAnimation.PAN_RIGHT -> { scale *= 1.18f; tx += -0.07f + 0.14f * smooth(p) }
                ClipAnimation.POP_IN -> {
                    val q = (u / 450f).coerceIn(0f, 1f)
                    scale *= 0.55f + 0.45f * easeOutBack(q)
                }
                ClipAnimation.SLIDE_IN -> {
                    val q = (u / 450f).coerceIn(0f, 1f)
                    tx += 1f - easeOutCubic(q)
                }
                ClipAnimation.ROTATE_IN -> {
                    val q = (u / 550f).coerceIn(0f, 1f)
                    rot += -90f * (1f - easeOutCubic(q))
                    scale *= 0.6f + 0.4f * easeOutCubic(q)
                }
                ClipAnimation.PULSE -> scale *= 1f + 0.035f * (0.5f - 0.5f * kotlin.math.cos(2 * PI * u / 700.0).toFloat())
                ClipAnimation.NONE -> Unit
            }
        }

        // User position / zoom / rotation, possibly animated with keyframes.
        if (span != null) {
            val k = span.clip.transformAt(timeMs - span.start)
            scale *= k.scale
            tx += k.x
            ty += k.y
            rot += k.rotation
        }

        // Transitions around clip boundaries.
        for (b in boundaries) {
            if (timeMs < b.at - b.half || timeMs >= b.at + b.half) continue
            val out = timeMs < b.at
            val p = if (out) (timeMs - (b.at - b.half)).toFloat() / b.half else (timeMs - b.at).toFloat() / b.half
            val k = if (out) p else 1f - p // 0 → 1 towards the cut
            when (b.type) {
                TransitionType.FADE_BLACK -> { color = 0x000000; alpha = max(alpha, k) }
                TransitionType.FLASH_WHITE -> { color = 0xFFFFFF; alpha = max(alpha, k.pow(1.6f)) }
                TransitionType.ZOOM_IN -> {
                    scale *= if (out) 1f + 0.8f * easeInCubic(p) else 1f + 0.8f * (1f - easeOutCubic(p))
                    color = 0xFFFFFF; alpha = max(alpha, k.pow(3f) * 0.6f)
                }
                TransitionType.ZOOM_OUT -> {
                    scale *= if (out) 1f - 0.45f * easeInCubic(p) else 0.55f + 0.45f * easeOutCubic(p)
                }
                TransitionType.SLIDE_LEFT -> tx += if (out) -easeInCubic(p) else 1f - easeOutCubic(p)
                TransitionType.SLIDE_UP -> ty += if (out) -easeInCubic(p) else 1f - easeOutCubic(p)
                TransitionType.SPIN -> {
                    rot += if (out) 180f * easeInCubic(p) else -180f * (1f - easeOutCubic(p))
                    scale *= 1f - 0.45f * k
                }
                TransitionType.SHAKE -> {
                    val amp = 0.05f * k
                    tx += amp * sin(timeMs / 18.0).toFloat()
                    ty += amp * sin(timeMs / 13.0 + 1.3).toFloat()
                    rot += 4f * k * sin(timeMs / 21.0).toFloat()
                }
                TransitionType.NONE -> Unit
            }
        }

        // Beat-synced smart effects.
        if (beats.isNotEmpty() && (beatPulse || beatFlash)) {
            val idx = lastBeatAtOrBefore(timeMs)
            if (idx >= 0) {
                val since = timeMs - beats[idx]
                if (beatPulse && since < 180) scale *= 1f + 0.07f * (1f - since / 180f)
                if (beatFlash && since < 120) {
                    val a = 0.45f * (1f - since / 120f)
                    if (a > alpha) { alpha = a; color = 0xFFFFFF }
                }
            }
        }
        return FrameFx(scale, tx, ty, rot, color, alpha.coerceIn(0f, 1f))
    }

    private fun lastBeatAtOrBefore(t: Long): Int {
        var lo = 0
        var hi = beats.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (beats[mid] <= t) { ans = mid; lo = mid + 1 } else hi = mid - 1
        }
        return ans
    }

    companion object {
        fun smooth(p: Float) = p * p * (3 - 2 * p)
        fun easeOutCubic(p: Float) = 1f - (1f - p).pow(3)
        fun easeInCubic(p: Float) = p * p * p
        fun easeOutBack(p: Float): Float {
            val c1 = 1.70158f
            val c3 = c1 + 1
            return 1 + c3 * (p - 1).pow(3) + c1 * (p - 1).pow(2)
        }
        @Suppress("unused")
        fun bounce(p: Float) = abs(sin(p * PI * 2.5).toFloat()) * (1 - p)
    }
}
