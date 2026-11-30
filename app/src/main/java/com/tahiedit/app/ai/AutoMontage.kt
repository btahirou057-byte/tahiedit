package com.tahiedit.app.ai

import android.content.Context
import android.net.Uri
import com.tahiedit.app.model.Adjustments
import com.tahiedit.app.model.AudioClip
import com.tahiedit.app.model.Clip
import com.tahiedit.app.model.ClipAnimation
import com.tahiedit.app.model.SmartFx
import com.tahiedit.app.model.TextAnim
import com.tahiedit.app.model.TextOverlay
import com.tahiedit.app.model.Transition
import com.tahiedit.app.model.TransitionType
import kotlin.math.abs

/** Automatic editing: picks the best moments, cuts on the music, adds transitions and a look. */
object AutoMontage {

    enum class Style(val label: String, val description: String) {
        DYNAMIC("Dynamique", "Coupes rapides, zooms et flashs sur le rythme"),
        SOFT("Doux", "Fondus, mouvements lents, couleurs pastel"),
        CINEMA("Cinéma", "Plans longs, look film et vignettage"),
    }

    data class Result(val clips: List<Clip>, val texts: List<TextOverlay>, val smartFx: SmartFx)

    private class Candidate(val source: Clip, val start: Long, val end: Long, val score: Float, val order: Int)

    fun build(
        context: Context,
        media: List<Clip>,
        style: Style,
        targetMs: Long,
        music: AudioClip?,
        title: String,
        isCancelled: () -> Boolean,
        onProgress: (Float) -> Unit,
    ): Result {
        val shotLen = when (style) {
            Style.DYNAMIC -> 1800L
            Style.SOFT -> 3200L
            Style.CINEMA -> 4200L
        }
        val candidates = ArrayList<Candidate>()
        media.forEachIndexed { mi, clip ->
            if (isCancelled()) return@forEachIndexed
            if (clip.isImage) {
                candidates.add(Candidate(clip, 0, shotLen, 0.5f, mi * 1000))
            } else {
                val a = runCatching {
                    SceneDetector.analyze(context, Uri.parse(clip.uri), clip.trimStartMs, clip.trimEndMs, isCancelled) {
                        onProgress((mi + it) / media.size * 0.9f)
                    }
                }.getOrNull()
                val bounds = listOf(clip.trimStartMs) + (a?.cuts ?: emptyList()) + listOf(clip.trimEndMs)
                for (s in 0 until bounds.size - 1) {
                    val segStart = bounds[s]
                    val segEnd = bounds[s + 1]
                    val segLen = segEnd - segStart
                    if (segLen < 600) continue
                    val len = minOf(shotLen, segLen)
                    // Centre the window on the liveliest moment of the shot.
                    val inSeg = a?.motion?.filter { it.first in segStart..segEnd }.orEmpty()
                    val peak = inSeg.maxByOrNull { it.second }
                    val center = peak?.first ?: (segStart + segLen / 2)
                    val start = (center - len / 2).coerceIn(segStart, segEnd - len)
                    val score = (inSeg.map { it.second }.average().takeIf { !it.isNaN() } ?: 0.4).toFloat()
                    candidates.add(Candidate(clip, start, start + len, score, mi * 1000 + s))
                }
            }
            onProgress((mi + 1f) / media.size * 0.9f)
        }
        // Keep the best moments until the target duration is reached, in original order.
        val kept = candidates.sortedByDescending { it.score }.let { sorted ->
            val out = ArrayList<Candidate>()
            var total = 0L
            for (c in sorted) {
                if (total >= targetMs && out.size >= minOf(3, sorted.size)) break
                out.add(c); total += c.end - c.start
            }
            // Make sure every picked media appears at least once.
            media.forEach { m -> if (out.none { it.source.id == m.id }) sorted.firstOrNull { it.source.id == m.id }?.let { out.add(it) } }
            out.sortedBy { it.order }
        }

        val transitions = when (style) {
            Style.DYNAMIC -> listOf(TransitionType.ZOOM_IN, TransitionType.FLASH_WHITE, TransitionType.SLIDE_LEFT, TransitionType.SHAKE, TransitionType.SPIN)
            Style.SOFT -> listOf(TransitionType.FADE_BLACK, TransitionType.FLASH_WHITE)
            Style.CINEMA -> listOf(TransitionType.FADE_BLACK)
        }
        val filter = when (style) { Style.DYNAMIC -> "vivid"; Style.SOFT -> "fade"; Style.CINEMA -> "cinema" }
        var clips = kept.mapIndexed { i, c ->
            val anim = when {
                c.source.isImage && style != Style.DYNAMIC -> if (i % 2 == 0) ClipAnimation.KEN_BURNS_IN else ClipAnimation.KEN_BURNS_OUT
                c.source.isImage -> if (i % 2 == 0) ClipAnimation.POP_IN else ClipAnimation.KEN_BURNS_IN
                style == Style.CINEMA -> ClipAnimation.KEN_BURNS_IN
                else -> ClipAnimation.NONE
            }
            c.source.copy(
                id = com.tahiedit.app.model.newId(),
                trimStartMs = if (c.source.isImage) 0 else c.start,
                trimEndMs = if (c.source.isImage) c.end - c.start else c.end,
                filter = filter,
                animation = anim,
                adjust = if (style == Style.CINEMA) Adjustments(vignette = 0.45f, contrast = 0.08f) else c.source.adjust,
                transitionOut = Transition(transitions[i % transitions.size], if (style == Style.DYNAMIC) 400 else 700),
            )
        }
        val beats = music?.timelineBeats().orEmpty()
        if (beats.isNotEmpty()) clips = snapToBeats(clips, beats, minMs = if (style == Style.DYNAMIC) 900 else 1800)

        val texts = ArrayList<TextOverlay>()
        if (title.isNotBlank()) {
            texts.add(
                TextOverlay(
                    text = title, startMs = 200, endMs = minOf(3200, clips.sumOf { it.durationMs }),
                    y = 0.45f, sizeRel = 0.07f,
                    animIn = if (style == Style.DYNAMIC) TextAnim.POP else TextAnim.FADE,
                    animOut = TextAnim.FADE,
                )
            )
        }
        onProgress(1f)
        return Result(
            clips, texts,
            SmartFx(beatPulse = style == Style.DYNAMIC && beats.isNotEmpty(), beatFlash = false),
        )
    }

    /**
     * Moves every cut onto the closest music beat (clips shorter than [minMs] are avoided).
     * Video clips can only be extended as far as their source allows.
     */
    fun snapToBeats(clips: List<Clip>, beats: List<Long>, minMs: Long = 600): List<Clip> {
        if (beats.isEmpty()) return clips
        val out = ArrayList<Clip>()
        var t = 0L
        for (c in clips) {
            val desiredEnd = t + c.durationMs
            val maxEnd = if (c.isImage) t + 60_000 else t + ((c.sourceDurationMs - c.trimStartMs) / c.speed).toLong()
            val beat = beats.filter { it >= t + minMs && it <= maxEnd }.minByOrNull { abs(it - desiredEnd) }
            val clip = if (beat != null && abs(beat - desiredEnd) < 2500) {
                val newDur = beat - t
                if (c.isImage) c.copy(trimEndMs = c.trimStartMs + newDur)
                else c.copy(trimEndMs = (c.trimStartMs + (newDur * c.speed).toLong()).coerceAtMost(c.sourceDurationMs))
            } else c
            out.add(clip)
            t += clip.durationMs
        }
        return out
    }
}
