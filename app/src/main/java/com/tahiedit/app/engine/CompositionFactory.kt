package com.tahiedit.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.audio.SpeedChangingAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.Size
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.Crop
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.GaussianBlur
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.common.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.RgbMatrix
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.google.common.collect.ImmutableList
import com.tahiedit.app.model.AudioClip
import com.tahiedit.app.model.Clip
import com.tahiedit.app.model.FitMode
import com.tahiedit.app.model.Project
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Turns a [Project] into a Media3 [Composition].
 *
 * - Per-clip work (trim, speed, crop, rotation, filters, adjustments, GPU effects, framing to the
 *   output format, volume) is attached to each [EditedMediaItem]; the live preview
 *   ([androidx.media3.transformer.CompositionPlayer]) and the export share it.
 * - Time-based work on the whole frame (transitions, clip animations, texts, stickers, beat
 *   effects) is added as composition effects for the export only. In the editor, the preview draws
 *   them with Compose from the very same maths ([TimelineFx], [OverlayRenderer]) so they stay
 *   interactive (drag, pinch, rotate).
 */
object CompositionFactory {

    class Options(
        val width: Int,
        val height: Int,
        val fps: Int = 30,
        val forExport: Boolean,
    )

    fun build(context: Context, project: Project, opt: Options): Composition {
        require(project.clips.isNotEmpty()) { "Le projet ne contient aucun clip." }
        val videoItems = project.clips.map { clipItem(it, opt, project) }
        val sequences = ArrayList<EditedMediaItemSequence>()
        sequences.add(
            EditedMediaItemSequence.Builder(videoItems)
                .experimentalSetForceAudioTrack(true)
                .build()
        )
        val totalMs = project.durationMs

        // Replacement sound for clips cleaned by the AI noise reduction.
        if (!project.muteClips && project.clips.any { it.cleanAudioPath != null && File(it.cleanAudioPath).exists() }) {
            val b = EditedMediaItemSequence.Builder(emptyList<EditedMediaItem>()).experimentalSetForceAudioTrack(true)
            project.clips.forEach { c ->
                val path = c.cleanAudioPath
                if (path != null && File(path).exists() && !c.isImage) {
                    val mi = MediaItem.Builder().setUri(Uri.fromFile(File(path)))
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(c.trimStartMs).setEndPositionMs(c.trimEndMs).build()
                        ).build()
                    val procs = ArrayList<AudioProcessor>()
                    if (c.speed != 1f) procs.add(SpeedChangingAudioProcessor(ConstantSpeed(c.speed)))
                    procs.add(volumeProcessor(c.volume))
                    b.addItem(
                        EditedMediaItem.Builder(mi).setRemoveVideo(true)
                            .setDurationUs(c.sourceDurationMs.coerceAtLeast(1) * 1000)
                            .setEffects(Effects(procs, emptyList())).build()
                    )
                } else {
                    b.addGap(c.durationMs * 1000)
                }
            }
            sequences.add(b.build())
        }

        // Music, voice-overs, sound effects: one sequence per lane, with gaps between clips.
        project.audio.groupBy { it.lane }.toSortedMap().values.forEach { laneClips ->
            val seq = audioLane(laneClips.sortedBy { it.startMs }, totalMs) ?: return@forEach
            sequences.add(seq)
        }

        val compositionEffects = ArrayList<Effect>()
        if (opt.forExport) {
            if (opt.fps < 60) compositionEffects.add(FrameDropEffect.createDefaultFrameDropEffect(opt.fps.toFloat()))
            val fx = TimelineFx(project)
            if (fx.hasAnyEffect) compositionEffects.add(TimelineMatrix(fx))
            val overlays = ArrayList<TextureOverlay>()
            project.stickers.forEach { s ->
                val bmp = OverlayRenderer.renderSticker(context, s, opt.height) ?: return@forEach
                overlays.add(
                    AnimatedBitmapOverlay(
                        bitmapAt = { bmp },
                        startMs = s.startMs, endMs = s.endMs, transformAt = { s.transformAt(it) },
                        animIn = s.anim, animOut = s.anim,
                    )
                )
            }
            project.texts.sortedBy { if (it.isSubtitle) 1 else 0 }.forEach { t ->
                val full = OverlayRenderer.renderText(t, opt.width, opt.height)
                var lastChars = -1
                var last: Bitmap = full
                overlays.add(
                    AnimatedBitmapOverlay(
                        bitmapAt = { reveal ->
                            if (reveal >= 1f) full else {
                                val chars = (t.text.length * reveal).toInt()
                                if (chars != lastChars) {
                                    lastChars = chars
                                    last = OverlayRenderer.renderText(t, opt.width, opt.height, chars)
                                }
                                last
                            }
                        },
                        startMs = t.startMs, endMs = t.endMs, transformAt = { t.transformAt(it) },
                        animIn = t.animIn, animOut = t.animOut,
                    )
                )
            }
            overlays.add(ColorOverlay(fx, opt.width, opt.height))
            compositionEffects.add(OverlayEffect(ImmutableList.copyOf(overlays)))
        }

        return Composition.Builder(sequences)
            .setEffects(Effects(emptyList(), compositionEffects))
            // Phones often film in HDR; convert to SDR so effects, filters and sharing work everywhere.
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
    }

    private fun clipItem(c: Clip, opt: Options, project: Project): EditedMediaItem {
        val mi = MediaItem.Builder().setUri(Uri.parse(c.uri))
        if (c.isImage) {
            mi.setImageDurationMs(c.durationMs)
        } else {
            mi.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(c.trimStartMs)
                    .setEndPositionMs(c.trimEndMs)
                    .build()
            )
        }
        val video = ArrayList<Effect>()
        val audio = ArrayList<AudioProcessor>()
        if (!c.isImage && c.speed != 1f) {
            val pair = Effects.createExperimentalSpeedChangingEffect(ConstantSpeed(c.speed))
            audio.add(pair.first)
            video.add(pair.second)
        }
        video.addAll(clipVideoEffects(c))
        val canvas = project.canvas
        if (c.fit == FitMode.FIT && canvas.type != com.tahiedit.app.model.CanvasType.BLACK) {
            video.add(CanvasEffect(opt.width, opt.height, canvas.type == com.tahiedit.app.model.CanvasType.BLUR, canvas.color.toInt(), canvas.blur))
        } else {
            video.add(
                Presentation.createForWidthAndHeight(
                    opt.width, opt.height,
                    if (c.fit == FitMode.FILL) Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP else Presentation.LAYOUT_SCALE_TO_FIT,
                )
            )
        }
        val vol = if (project.muteClips || (c.cleanAudioPath != null && File(c.cleanAudioPath).exists())) 0f else c.volume
        if (!c.isImage) audio.add(volumeProcessor(vol))

        val b = EditedMediaItem.Builder(mi.build()).setEffects(Effects(audio, video))
        if (c.isImage) b.setFrameRate(opt.fps) else b.setDurationUs(c.sourceDurationMs.coerceAtLeast(1) * 1000)
        return b.build()
    }

    /** Per-clip visual effects (no framing). Also used for single-frame previews. */
    fun clipVideoEffects(c: Clip): List<Effect> {
        val video = ArrayList<Effect>()
        if (!c.crop.isFull) {
            video.add(Crop(c.crop.left * 2 - 1, c.crop.right * 2 - 1, 1 - c.crop.bottom * 2, 1 - c.crop.top * 2))
        }
        if (c.rotation % 360 != 0 || c.flipH || c.flipV) {
            video.add(
                ScaleAndRotateTransformation.Builder()
                    .setScale(if (c.flipH) -1f else 1f, if (c.flipV) -1f else 1f)
                    .setRotationDegrees(((360 - c.rotation % 360) % 360).toFloat())
                    .build()
            )
        }
        var m = Filters.byId(c.filter).m
        if (c.adjust.temperature != 0f) m = Filters.mul(Filters.temperature(c.adjust.temperature), m)
        if (!Filters.isIdentity(m)) {
            val gl = Filters.toGl(m)
            video.add(RgbMatrix { _, _ -> gl })
        }
        val a = c.adjust
        if (a.brightness != 0f) video.add(Brightness((a.brightness * 0.6f).coerceIn(-1f, 1f)))
        if (a.contrast != 0f) video.add(Contrast(a.contrast.coerceIn(-1f, 1f)))
        if (a.saturation != 0f || a.hue != 0f) {
            video.add(HslAdjustment.Builder().adjustSaturation(a.saturation.coerceIn(-100f, 100f)).adjustHue(a.hue).build())
        }
        if (a.blur > 0.01f) video.add(GaussianBlur(1f + a.blur * 14f))
        if (c.invert) video.add(RgbFilter.createInvertedFilter())
        val key = c.chromaKey
        val keyColor = key.color.toInt()
        val stylize = StylizeEffect(
            sharpen = a.sharpen, vignette = a.vignette, grain = a.grain, pixelate = c.pixelate,
            keyEnabled = key.enabled,
            keyR = ((keyColor shr 16) and 0xFF) / 255f,
            keyG = ((keyColor shr 8) and 0xFF) / 255f,
            keyB = (keyColor and 0xFF) / 255f,
            keySimilarity = key.similarity, keySmoothness = key.smoothness,
        )
        if (stylize.isActive) video.add(stylize)
        return video
    }

    private fun audioLane(clips: List<AudioClip>, totalMs: Long): EditedMediaItemSequence? {
        val b = EditedMediaItemSequence.Builder(emptyList<EditedMediaItem>()).experimentalSetForceAudioTrack(true)
        var t = 0L
        var count = 0
        for (a in clips) {
            if (a.startMs >= totalMs) continue
            val start = maxOf(a.startMs, t)
            val shift = start - a.startMs
            val trimStart = a.trimStartMs + shift
            val trimEnd = minOf(a.trimEndMs, trimStart + (totalMs - start))
            if (trimEnd - trimStart < 50) continue
            if (start > t) b.addGap((start - t) * 1000)
            val mi = MediaItem.Builder().setUri(Uri.parse(a.uri))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(trimStart).setEndPositionMs(trimEnd).build()
                ).build()
            val procs = ArrayList<AudioProcessor>()
            procs.add(volumeProcessor(a.volume))
            if (a.fadeInMs > 0 || a.fadeOutMs > 0) procs.add(FadeAudioProcessor(a.fadeInMs, a.fadeOutMs, trimEnd - trimStart))
            b.addItem(
                EditedMediaItem.Builder(mi).setRemoveVideo(true)
                    .setDurationUs(a.sourceDurationMs.coerceAtLeast(1) * 1000)
                    .setEffects(Effects(procs, emptyList())).build()
            )
            t = start + (trimEnd - trimStart)
            count++
        }
        return if (count == 0) null else b.build()
    }

    fun volumeProcessor(volume: Float): ChannelMixingAudioProcessor {
        val p = ChannelMixingAudioProcessor()
        for (n in 1..2) p.putChannelMixingMatrix(ChannelMixingMatrix.createForConstantGain(n, n).scaleBy(volume))
        for (n in 3..6) p.putChannelMixingMatrix(ChannelMixingMatrix.createForConstantPower(n, 2).scaleBy(volume))
        return p
    }
}

class ConstantSpeed(private val speed: Float) : SpeedProvider {
    override fun getSpeed(timeUs: Long): Float = speed
    override fun getNextSpeedChangeTimeUs(timeUs: Long): Long = C.TIME_UNSET
}

/** Whole-frame zoom / pan / rotation from [TimelineFx], in normalized device coordinates. */
private class TimelineMatrix(private val fx: TimelineFx) : MatrixTransformation {
    private var aspect = 1f

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        aspect = inputWidth.toFloat() / inputHeight
        return Size(inputWidth, inputHeight)
    }

    override fun getMatrix(presentationTimeUs: Long): Matrix {
        val f = fx.at(presentationTimeUs / 1000)
        val m = Matrix()
        if (f.scale == 1f && f.tx == 0f && f.ty == 0f && f.rotation == 0f) return m
        m.postScale(f.scale, f.scale)
        if (f.rotation != 0f) {
            m.postScale(aspect, 1f)
            m.postRotate(-f.rotation)
            m.postScale(1f / aspect, 1f)
        }
        m.postTranslate(f.tx * 2f, -f.ty * 2f)
        return m
    }
}

/** Fades to black / white flashes over the whole frame. */
private class ColorOverlay(private val fx: TimelineFx, private val w: Int, private val h: Int) : BitmapOverlay() {
    private val black = OverlayRenderer.solid(0x000000)
    private val white = OverlayRenderer.solid(0xFFFFFF)
    private var current = black

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val f = fx.at(presentationTimeUs / 1000)
        if (f.overlayAlpha > 0f) current = if (f.overlayRgb == 0xFFFFFF) white else black
        return current
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val f = fx.at(presentationTimeUs / 1000)
        return StaticOverlaySettings.Builder()
            .setAlphaScale(f.overlayAlpha.coerceIn(0f, 1f))
            .setScale(w / 4f * 1.02f, h / 4f * 1.02f)
            .build()
    }
}

/** A text or sticker bitmap with position, rotation and in/out animations. */
private class AnimatedBitmapOverlay(
    private val bitmapAt: (reveal: Float) -> Bitmap,
    private val startMs: Long,
    private val endMs: Long,
    private val transformAt: (Long) -> com.tahiedit.app.model.Transform,
    private val animIn: com.tahiedit.app.model.TextAnim,
    private val animOut: com.tahiedit.app.model.TextAnim,
) : BitmapOverlay() {

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val st = OverlayRenderer.animState(startMs, endMs, animIn, animOut, presentationTimeUs / 1000)
        return bitmapAt(if (st.visible) st.reveal else 1f)
    }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        val st = OverlayRenderer.animState(startMs, endMs, animIn, animOut, presentationTimeUs / 1000)
        if (!st.visible) return StaticOverlaySettings.Builder().setAlphaScale(0f).build()
        val tr = transformAt(presentationTimeUs / 1000 - startMs)
        val ax = ((tr.x + st.dx) * 2f - 1f).coerceIn(-1f, 1f)
        val ay = (1f - (tr.y + st.dy) * 2f).coerceIn(-1f, 1f)
        val s = (tr.scale * st.scale).coerceAtLeast(0.01f)
        return StaticOverlaySettings.Builder()
            .setAlphaScale((st.alpha * tr.alpha).coerceIn(0f, 1f))
            .setBackgroundFrameAnchor(ax, ay)
            .setScale(s, s)
            .setRotationDegrees(-tr.rotation)
            .build()
    }
}

/** Linear fade in / fade out on 16-bit or float PCM. */
class FadeAudioProcessor(
    private val fadeInMs: Long,
    private val fadeOutMs: Long,
    private val durationMs: Long,
) : BaseAudioProcessor() {
    private var frames = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun onFlush() {
        frames = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val fmt = inputAudioFormat
        val ch = fmt.channelCount
        val bytesPerSample = if (fmt.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val size = inputBuffer.remaining()
        val out = replaceOutputBuffer(size)
        val inBuf = inputBuffer.order(ByteOrder.nativeOrder())
        val frameCount = size / (bytesPerSample * ch)
        for (i in 0 until frameCount) {
            val ms = (frames + i) * 1000 / fmt.sampleRate
            var g = 1f
            if (fadeInMs > 0 && ms < fadeInMs) g = ms.toFloat() / fadeInMs
            val remain = durationMs - ms
            if (fadeOutMs > 0 && remain < fadeOutMs) g = minOf(g, (remain.toFloat() / fadeOutMs).coerceAtLeast(0f))
            for (c in 0 until ch) {
                if (bytesPerSample == 2) out.putShort((inBuf.short * g).toInt().toShort())
                else out.putFloat(inBuf.float * g)
            }
        }
        frames += frameCount
        out.flip()
    }
}
