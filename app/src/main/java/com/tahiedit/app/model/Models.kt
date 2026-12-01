package com.tahiedit.app.model

import kotlinx.serialization.Serializable
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString().substring(0, 12)

@Serializable
enum class AspectRatio(val label: String, val w: Int, val h: Int, val hint: String) {
    R9_16("9:16", 9, 16, "TikTok, Reels, Shorts"),
    R16_9("16:9", 16, 9, "YouTube, TV"),
    R1_1("1:1", 1, 1, "Instagram post"),
    R4_5("4:5", 4, 5, "Instagram, Facebook");

    val ratio: Float get() = w.toFloat() / h

    /** Output size whose short side is [shortSide], both dimensions even. */
    fun sizeFor(shortSide: Int): Pair<Int, Int> {
        return if (w <= h) {
            val width = shortSide
            val height = (shortSide.toFloat() * h / w).toInt()
            even(width) to even(height)
        } else {
            val height = shortSide
            val width = (shortSide.toFloat() * w / h).toInt()
            even(width) to even(height)
        }
    }

    private fun even(v: Int) = if (v % 2 == 0) v else v + 1
}

@Serializable
enum class MediaKind { VIDEO, IMAGE }

@Serializable
enum class FitMode(val label: String) { FIT("Ajuster"), FILL("Remplir") }

@Serializable
enum class TransitionType(val label: String) {
    NONE("Aucune"),
    FADE_BLACK("Fondu noir"),
    FLASH_WHITE("Flash blanc"),
    ZOOM_IN("Zoom avant"),
    ZOOM_OUT("Zoom arrière"),
    SLIDE_LEFT("Glisser ←"),
    SLIDE_UP("Glisser ↑"),
    SPIN("Rotation"),
    SHAKE("Secousse"),
}

@Serializable
data class Transition(
    val type: TransitionType = TransitionType.NONE,
    val durationMs: Long = 500,
)

@Serializable
enum class ClipAnimation(val label: String) {
    NONE("Aucune"),
    KEN_BURNS_IN("Zoom lent avant"),
    KEN_BURNS_OUT("Zoom lent arrière"),
    PAN_LEFT("Panoramique ←"),
    PAN_RIGHT("Panoramique →"),
    POP_IN("Apparition pop"),
    SLIDE_IN("Entrée glissée"),
    ROTATE_IN("Entrée en rotation"),
    PULSE("Pulsation"),
}

@Serializable
data class Adjustments(
    /** -1..1 */
    val brightness: Float = 0f,
    /** -1..1 */
    val contrast: Float = 0f,
    /** -100..100 */
    val saturation: Float = 0f,
    /** -180..180 */
    val hue: Float = 0f,
    /** -1 (cool) .. 1 (warm) */
    val temperature: Float = 0f,
    /** 0..1 */
    val sharpen: Float = 0f,
    /** 0..1 */
    val vignette: Float = 0f,
    /** 0..1 */
    val grain: Float = 0f,
    /** 0..1 gaussian blur amount */
    val blur: Float = 0f,
) {
    val isDefault: Boolean get() = this == Adjustments()
}

@Serializable
data class CropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
) {
    val isFull: Boolean get() = left <= 0.001f && top <= 0.001f && right >= 0.999f && bottom >= 0.999f
}

@Serializable
data class ChromaKey(
    val enabled: Boolean = false,
    /** ARGB of the key colour (green screen by default). */
    val color: Long = 0xFF00FF00,
    val similarity: Float = 0.35f,
    val smoothness: Float = 0.1f,
)

/**
 * A keyframe. For clips, x/y are offsets of the frame (fraction of width/height, 0 = centred);
 * for texts and stickers, x/y are the absolute centre position (0..1).
 * [timeMs] is relative to the start of the item on the timeline.
 */
@Serializable
data class Keyframe(
    val timeMs: Long,
    val x: Float,
    val y: Float,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val alpha: Float = 1f,
)

/** Interpolated transform of an item at a given time. */
data class Transform(val x: Float, val y: Float, val scale: Float, val rotation: Float, val alpha: Float)

fun List<Keyframe>.interpolate(localMs: Long, base: Transform): Transform {
    if (isEmpty()) return base
    val k = sortedBy { it.timeMs }
    if (localMs <= k.first().timeMs) return k.first().let { Transform(it.x, it.y, it.scale, it.rotation, it.alpha) }
    if (localMs >= k.last().timeMs) return k.last().let { Transform(it.x, it.y, it.scale, it.rotation, it.alpha) }
    val i = k.indexOfLast { it.timeMs <= localMs }
    val a = k[i]
    val b = k[i + 1]
    var p = (localMs - a.timeMs).toFloat() / (b.timeMs - a.timeMs).coerceAtLeast(1)
    p = p * p * (3 - 2 * p) // ease in-out
    fun lerp(u: Float, v: Float) = u + (v - u) * p
    return Transform(lerp(a.x, b.x), lerp(a.y, b.y), lerp(a.scale, b.scale), lerp(a.rotation, b.rotation), lerp(a.alpha, b.alpha))
}

@Serializable
enum class CanvasType(val label: String) { BLACK("Noir"), COLOR("Couleur"), BLUR("Flou") }

@Serializable
data class CanvasStyle(
    val type: CanvasType = CanvasType.BLACK,
    val color: Long = 0xFF111111,
    /** 0..1 */
    val blur: Float = 0.6f,
)

@Serializable
data class Clip(
    val id: String = newId(),
    val uri: String,
    val kind: MediaKind,
    val name: String = "",
    /** Full source duration for videos (0 for images). */
    val sourceDurationMs: Long = 0,
    /** Source position where the clip starts (videos). */
    val trimStartMs: Long = 0,
    /** Source position where the clip ends (videos) / display duration for images. */
    val trimEndMs: Long,
    val width: Int = 0,
    val height: Int = 0,
    val hasAudio: Boolean = true,
    val speed: Float = 1f,
    val volume: Float = 1f,
    val filter: String = "none",
    val adjust: Adjustments = Adjustments(),
    val crop: CropRect = CropRect(),
    /** 0, 90, 180, 270 clockwise. */
    val rotation: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val fit: FitMode = FitMode.FIT,
    val animation: ClipAnimation = ClipAnimation.NONE,
    /** Transition played between this clip and the next one. */
    val transitionOut: Transition = Transition(),
    val chromaKey: ChromaKey = ChromaKey(),
    val pixelate: Float = 0f,
    val invert: Boolean = false,
    /** WAV produced by the AI noise reduction, replaces the original sound when set. */
    val cleanAudioPath: String? = null,
    /** Position / zoom / rotation of the frame (used when there are no keyframes). */
    val transform: Keyframe = Keyframe(0, 0f, 0f),
    val keyframes: List<Keyframe> = emptyList(),
) {
    fun transformAt(localMs: Long): Transform =
        keyframes.interpolate(localMs, Transform(transform.x, transform.y, transform.scale, transform.rotation, 1f))

    /** Length of the clip on the timeline. */
    val durationMs: Long
        get() = if (kind == MediaKind.IMAGE) (trimEndMs - trimStartMs).coerceAtLeast(100)
        else ((trimEndMs - trimStartMs) / speed).toLong().coerceAtLeast(100)

    val isImage get() = kind == MediaKind.IMAGE

    /** Source time (ms) for a time inside the clip (ms from clip start on the timeline). */
    fun sourceTimeAt(localMs: Long): Long =
        if (isImage) 0 else trimStartMs + (localMs * speed).toLong()
}

@Serializable
enum class FontStyleKey(val label: String, val family: String, val bold: Boolean = false, val italic: Boolean = false) {
    MODERN("Moderne", "sans-serif", bold = true),
    CLEAN("Clair", "sans-serif-light"),
    CONDENSED("Condensé", "sans-serif-condensed", bold = true),
    HEAVY("Impact", "sans-serif-black", bold = true),
    SERIF("Élégant", "serif"),
    SERIF_ITALIC("Classique", "serif", italic = true),
    MONO("Machine", "monospace"),
    HAND("Manuscrit", "cursive"),
    CASUAL("Fun", "casual", bold = true),
}

@Serializable
enum class TextAnim(val label: String) {
    NONE("Aucune"),
    FADE("Fondu"),
    POP("Pop"),
    SLIDE_UP("Monter"),
    SLIDE_DOWN("Descendre"),
    SLIDE_LEFT("Glisser"),
    TYPEWRITER("Machine à écrire"),
    BOUNCE("Rebond"),
    ZOOM("Zoom"),
}

@Serializable
data class TextOverlay(
    val id: String = newId(),
    val text: String,
    val startMs: Long,
    val endMs: Long,
    /** Centre of the text in the frame, 0..1. */
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    /** Font size as a fraction of the frame height. */
    val sizeRel: Float = 0.055f,
    val color: Long = 0xFFFFFFFF,
    val backgroundColor: Long = 0x00000000,
    val strokeColor: Long = 0xFF000000,
    val strokeWidth: Float = 0f,
    val shadow: Boolean = true,
    val font: FontStyleKey = FontStyleKey.MODERN,
    /** 0 = left, 1 = centre, 2 = right */
    val align: Int = 1,
    val animIn: TextAnim = TextAnim.FADE,
    val animOut: TextAnim = TextAnim.FADE,
    val isSubtitle: Boolean = false,
    val lane: Int = 0,
    val glow: Boolean = false,
    val opacity: Float = 1f,
    val keyframes: List<Keyframe> = emptyList(),
) {
    fun transformAt(localMs: Long): Transform =
        keyframes.interpolate(localMs, Transform(x, y, scale, rotation, 1f)).let { it.copy(alpha = it.alpha * opacity) }
}

@Serializable
data class StickerOverlay(
    val id: String = newId(),
    /** Emoji text, or empty when [imagePath] is used. */
    val emoji: String = "",
    val imagePath: String? = null,
    val startMs: Long,
    val endMs: Long,
    val x: Float = 0.5f,
    val y: Float = 0.4f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    /** Size as a fraction of the frame height. */
    val sizeRel: Float = 0.16f,
    val anim: TextAnim = TextAnim.POP,
    val lane: Int = 0,
    val opacity: Float = 1f,
    val keyframes: List<Keyframe> = emptyList(),
) {
    fun transformAt(localMs: Long): Transform =
        keyframes.interpolate(localMs, Transform(x, y, scale, rotation, 1f)).let { it.copy(alpha = it.alpha * opacity) }
}

@Serializable
enum class AudioKind(val label: String) { MUSIC("Musique"), VOICE("Voix"), SFX("Effet"), TTS("Synthèse vocale") }

@Serializable
data class AudioClip(
    val id: String = newId(),
    val uri: String,
    val name: String,
    val kind: AudioKind = AudioKind.MUSIC,
    val lane: Int = 0,
    /** Start on the timeline. */
    val startMs: Long = 0,
    val sourceDurationMs: Long,
    val trimStartMs: Long = 0,
    val trimEndMs: Long = sourceDurationMs,
    val volume: Float = 1f,
    val fadeInMs: Long = 0,
    val fadeOutMs: Long = 0,
    /** Beat positions in source time, filled by beat detection. */
    val beatsMs: List<Long> = emptyList(),
) {
    val durationMs: Long get() = (trimEndMs - trimStartMs).coerceAtLeast(50)
    val endMs: Long get() = startMs + durationMs

    /** Beats translated to timeline time. */
    fun timelineBeats(): List<Long> =
        beatsMs.filter { it in trimStartMs..trimEndMs }.map { startMs + it - trimStartMs }
}

@Serializable
data class ExportSettings(
    /** Short side in pixels: 480, 720, 1080, 2160. */
    val resolution: Int = 1080,
    val fps: Int = 30,
    /** 0 = economic, 1 = recommended, 2 = high. */
    val quality: Int = 1,
)

@Serializable
data class SmartFx(
    val beatPulse: Boolean = false,
    val beatFlash: Boolean = false,
)

@Serializable
data class Project(
    val id: String = newId(),
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val aspect: AspectRatio = AspectRatio.R9_16,
    val backgroundColor: Long = 0xFF000000,
    val clips: List<Clip> = emptyList(),
    val texts: List<TextOverlay> = emptyList(),
    val stickers: List<StickerOverlay> = emptyList(),
    val audio: List<AudioClip> = emptyList(),
    val export: ExportSettings = ExportSettings(),
    val smartFx: SmartFx = SmartFx(),
    val templateId: String? = null,
    val canvas: CanvasStyle = CanvasStyle(),
    /** Mutes the original sound of every clip (music-only edits). */
    val muteClips: Boolean = false,
) {
    val durationMs: Long get() = clips.sumOf { it.durationMs }

    /** Start time of each clip on the timeline. */
    fun clipStarts(): List<Long> {
        val out = ArrayList<Long>(clips.size)
        var t = 0L
        for (c in clips) {
            out.add(t); t += c.durationMs
        }
        return out
    }

    fun clipAt(timeMs: Long): Pair<Int, Long>? {
        var t = 0L
        clips.forEachIndexed { i, c ->
            if (timeMs < t + c.durationMs || i == clips.lastIndex) return i to (timeMs - t).coerceAtLeast(0)
            t += c.durationMs
        }
        return null
    }

    /** All music beats on the timeline (sorted). */
    fun timelineBeats(): List<Long> =
        audio.filter { it.beatsMs.isNotEmpty() }.flatMap { it.timelineBeats() }.sorted()
}

/** Lightweight info for the home screen. */
data class ProjectSummary(
    val id: String,
    val name: String,
    val updatedAt: Long,
    val durationMs: Long,
    val clipCount: Int,
    val aspect: AspectRatio,
    val thumbnailPath: String?,
)
