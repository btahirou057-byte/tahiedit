package com.tahiedit.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import android.view.Surface
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tahiedit.app.ai.AutoEnhance
import com.tahiedit.app.ai.AutoMontage
import com.tahiedit.app.ai.BeatDetector
import com.tahiedit.app.ai.NoiseReducer
import com.tahiedit.app.ai.SceneDetector
import com.tahiedit.app.engine.CompositionFactory
import com.tahiedit.app.engine.ExportManager
import com.tahiedit.app.engine.ExportState
import com.tahiedit.app.engine.PreviewEngine
import com.tahiedit.app.media.MediaProbe
import com.tahiedit.app.media.SoundLibrary
import com.tahiedit.app.model.Adjustments
import com.tahiedit.app.model.AspectRatio
import com.tahiedit.app.model.AudioClip
import com.tahiedit.app.model.AudioKind
import com.tahiedit.app.model.ChromaKey
import com.tahiedit.app.model.ClipAnimation
import com.tahiedit.app.model.CropRect
import com.tahiedit.app.model.ExportSettings
import com.tahiedit.app.model.FitMode
import com.tahiedit.app.model.Keyframe
import com.tahiedit.app.model.Project
import com.tahiedit.app.model.SmartFx
import com.tahiedit.app.model.StickerOverlay
import com.tahiedit.app.model.TextAnim
import com.tahiedit.app.model.TextOverlay
import com.tahiedit.app.model.Transition
import com.tahiedit.app.model.TransitionType
import com.tahiedit.app.templates.Templates
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import kotlin.math.abs

/**
 * End-to-end checks of the real engine on a device/emulator: exports with every kind of edit,
 * live preview playback and the on-device AI tools.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EngineTest {

    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val instr = InstrumentationRegistry.getInstrumentation()

    private fun image(name: String, bg: Int, shape: Int): Uri {
        val dir = File(ctx.filesDir, "test").apply { mkdirs() }
        val f = File(dir, "$name.jpg")
        val b = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(bg)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = shape }
        c.drawCircle(640f, 360f, 220f, p)
        p.color = Color.WHITE; p.textSize = 90f
        c.drawText(name, 80f, 140f, p)
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return Uri.fromFile(f)
    }

    private fun clipOf(uri: Uri, durationMs: Long = 3000) =
        MediaProbe.clipFrom(ctx, uri, durationMs) ?: error("cannot read $uri")

    private fun export(p: Project, timeoutS: Int = 300): ExportState.Done {
        val em = ExportManager(ctx)
        instr.runOnMainSync { em.start(p) }
        val deadline = System.currentTimeMillis() + timeoutS * 1000L
        while (System.currentTimeMillis() < deadline) {
            when (val s = em.state.value) {
                is ExportState.Done -> return s
                is ExportState.Failed -> fail("Export failed: ${s.message}")
                else -> Thread.sleep(250)
            }
        }
        instr.runOnMainSync { em.cancel() }
        fail("Export timed out")
        throw IllegalStateException()
    }

    private fun durationOf(f: File): Long {
        val r = MediaMetadataRetriever()
        r.setDataSource(f.absolutePath)
        val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
        assertEquals("yes", r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO))
        r.release()
        return d
    }

    private fun music(): AudioClip {
        val f = SoundLibrary.fileFor(ctx, SoundLibrary.loops.first())
        val dur = MediaProbe.audioDurationMs(ctx, Uri.fromFile(f))
        assertTrue("loop duration $dur", dur > 10_000)
        return AudioClip(uri = Uri.fromFile(f).toString(), name = "loop", sourceDurationMs = dur, fadeInMs = 500, fadeOutMs = 800, volume = 0.8f)
    }

    private fun baseProject(): Project {
        val a = clipOf(image("Rouge", Color.rgb(200, 30, 40), Color.YELLOW))
        val b = clipOf(image("Bleu", Color.rgb(20, 60, 200), Color.GREEN))
        val c = clipOf(image("Vert", Color.rgb(20, 160, 60), Color.MAGENTA))
        val sfx = SoundLibrary.fileFor(ctx, SoundLibrary.effects.first())
        return Project(
            name = "test", aspect = AspectRatio.R9_16,
            clips = listOf(
                a.copy(filter = "vivid", animation = ClipAnimation.KEN_BURNS_IN, transitionOut = Transition(TransitionType.FADE_BLACK, 600)),
                b.copy(filter = "cinema", fit = FitMode.FILL, animation = ClipAnimation.POP_IN, transitionOut = Transition(TransitionType.ZOOM_IN, 500)),
                c.copy(adjust = Adjustments(brightness = 0.1f, contrast = 0.2f, saturation = 30f, vignette = 0.5f, sharpen = 0.4f), transitionOut = Transition(TransitionType.SPIN)),
            ),
            texts = listOf(
                TextOverlay(text = "Bonjour TahiEdit", startMs = 200, endMs = 4000, y = 0.3f, animIn = TextAnim.POP, strokeWidth = 1f, backgroundColor = 0x99000000),
                TextOverlay(text = "Sous-titre", startMs = 3000, endMs = 8500, y = 0.85f, isSubtitle = true, animIn = TextAnim.TYPEWRITER, rotation = 10f),
            ),
            stickers = listOf(StickerOverlay(emoji = "🎉", startMs = 0, endMs = 9000, x = 0.8f, y = 0.15f, rotation = 20f)),
            audio = listOf(
                music().let { it.copy(trimEndMs = minOf(it.sourceDurationMs, 9000)) },
                AudioClip(uri = Uri.fromFile(sfx).toString(), name = "sfx", kind = AudioKind.SFX, lane = 1, startMs = 2500, sourceDurationMs = MediaProbe.audioDurationMs(ctx, Uri.fromFile(sfx))),
            ),
            smartFx = SmartFx(beatPulse = true),
            export = ExportSettings(resolution = 720, fps = 30),
        )
    }

    @Test
    fun a_exportPhotosWithTransitionsTextsStickersAndMusic() {
        val p = baseProject().let { it.copy(audio = it.audio.map { a -> if (a.lane == 0) a.copy(beatsMs = (0 until 16).map { i -> i * 500L }) else a }) }
        val done = export(p)
        val d = durationOf(done.file)
        Log.i(TAG, "export a: ${done.file} ${done.sizeBytes} bytes ${d} ms")
        assertTrue("duration $d", abs(d - p.durationMs) < 500)
        assertTrue(done.sizeBytes > 50_000)
        baseVideo = done.file.copyTo(File(ctx.filesDir, "test/base.mp4"), overwrite = true)
    }

    @Test
    fun b_exportVideoWithSpeedTrimCropAndEffects() {
        val src = baseVideo ?: File(ctx.filesDir, "test/base.mp4").takeIf { it.exists() } ?: run { a_exportPhotosWithTransitionsTextsStickersAndMusic(); baseVideo!! }
        val v = clipOf(Uri.fromFile(src))
        assertTrue("video clip has duration", v.sourceDurationMs > 5000)
        val clean = File(ctx.filesDir, "test/clean.wav")
        NoiseReducer.process(ctx, Uri.fromFile(src), clean, 0.7f)
        assertTrue(clean.length() > 10_000)
        val edited = v.copy(
            trimStartMs = 1000, trimEndMs = 5000, speed = 2f, rotation = 90, flipH = true,
            crop = CropRect(0.1f, 0.1f, 0.9f, 0.9f), filter = "bw", invert = true, pixelate = 0.2f,
            adjust = Adjustments(0.1f, 0.2f, 10f, 20f, 0.3f, 0.5f, 0.5f, 0.5f, 0.3f),
            chromaKey = ChromaKey(enabled = true), cleanAudioPath = clean.absolutePath,
            transitionOut = Transition(TransitionType.SLIDE_LEFT),
        )
        val slow = v.copy(id = "slow", trimStartMs = 0, trimEndMs = 1000, speed = 0.5f, volume = 1.5f, transitionOut = Transition(TransitionType.SHAKE))
        val img = clipOf(image("Fin", Color.BLACK, Color.CYAN), 1500)
        val p = Project(name = "b", aspect = AspectRatio.R16_9, clips = listOf(edited, slow, img), export = ExportSettings(480, 24, 0))
        val done = export(p)
        val d = durationOf(done.file)
        Log.i(TAG, "export b: ${d} ms (expected ${p.durationMs})")
        assertTrue("duration $d vs ${p.durationMs}", abs(d - p.durationMs) < 600)
    }

    @Test
    fun c_previewPlaysProject() {
        val p = baseProject()
        var engine: PreviewEngine? = null
        val st = SurfaceTexture(false).apply { setDefaultBufferSize(720, 1280) }
        val surface = Surface(st)
        instr.runOnMainSync {
            engine = PreviewEngine(ctx).also {
                it.setSurface(surface, 720, 1280)
                it.update(p)
            }
        }
        Thread.sleep(2500)
        instr.runOnMainSync { engine!!.play() }
        Thread.sleep(3000)
        var pos = 0L
        var err: String? = null
        instr.runOnMainSync { pos = engine!!.position.value; err = engine!!.error.value; engine!!.seekTo(7000) }
        Log.i(TAG, "preview position after 3s: $pos error=$err")
        assertNull(err)
        assertTrue("position $pos", pos > 1000)
        Thread.sleep(500)
        instr.runOnMainSync { engine!!.release() }
        surface.release(); st.release()
    }

    @Test
    fun d_beatDetectionFindsTempo() {
        val loop = SoundLibrary.loops.first { it.id == "loop_pop" } // 120 BPM
        val r = BeatDetector.detect(ctx, Uri.fromFile(SoundLibrary.fileFor(ctx, loop)))
        Log.i(TAG, "bpm=${r.bpm} beats=${r.beatsMs.size}")
        assertTrue("bpm ${r.bpm}", abs(r.bpm - 120f) < 6f || abs(r.bpm - 60f) < 4f || abs(r.bpm - 240f) < 8f)
        assertTrue(r.beatsMs.size > 8)
    }

    @Test
    fun e_sceneDetectionAndEnhance() {
        val src = File(ctx.filesDir, "test/base.mp4")
        if (!src.exists()) a_exportPhotosWithTransitionsTextsStickersAndMusic()
        val v = clipOf(Uri.fromFile(src))
        val a = SceneDetector.analyze(ctx, Uri.fromFile(src), 0, v.sourceDurationMs)
        Log.i(TAG, "cuts=${a.cuts}")
        assertTrue("expected scene cuts, got ${a.cuts}", a.cuts.isNotEmpty())
        val report = AutoEnhance.analyze(ctx, v)
        assertTrue(report.notes.isNotEmpty())
        val auto = AutoMontage.build(ctx, listOf(v), AutoMontage.Style.DYNAMIC, 6000, null, "Titre", { false }) {}
        assertTrue(auto.clips.isNotEmpty())
    }

    @Test
    fun f_everyTemplateBuildsAComposition() {
        val media = listOf(
            clipOf(image("T1", Color.DKGRAY, Color.RED)),
            clipOf(image("T2", Color.LTGRAY, Color.BLUE)),
        )
        for (t in Templates.all) {
            val p = Templates.apply(ctx, t, media, t.name)
            val (w, h) = p.aspect.sizeFor(720)
            assertNotNull(CompositionFactory.build(ctx, p, CompositionFactory.Options(w, h, 30, forExport = true)))
        }
        // Export one template end to end.
        val p = Templates.apply(ctx, Templates.byId("bday_party")!!, media, "tpl").copy(export = ExportSettings(480, 30))
        val done = export(p)
        assertTrue(abs(durationOf(done.file) - p.durationMs) < 600)
    }

    @Test
    fun g_projectsAreSavedAndReloaded() = runBlocking {
        val repo = (ctx as TahiApp).repository
        val p = baseProject().copy(name = "Sauvegarde")
        repo.save(p)
        val back = repo.load(p.id)
        assertNotNull(back)
        assertEquals(p.clips, back!!.clips)
        assertEquals(p.texts, back.texts)
        assertTrue(repo.summaries.value.any { it.id == p.id })
        repo.delete(p.id)
        assertNull(repo.load(p.id))
    }

    @Test
    fun h_keyframesCanvasNeonAndAudioExtraction() {
        val src = File(ctx.filesDir, "test/base.mp4")
        if (!src.exists()) a_exportPhotosWithTransitionsTextsStickersAndMusic()
        // Landscape photo in a 9:16 project with a blurred canvas, animated by keyframes.
        val photo = clipOf(image("Canevas", Color.rgb(250, 120, 0), Color.BLUE), 3000).copy(
            keyframes = listOf(Keyframe(0, 0f, 0f, 1f), Keyframe(2500, 0.1f, -0.05f, 1.4f, 15f)),
        )
        val video = clipOf(Uri.fromFile(src)).let { it.copy(trimEndMs = minOf(3000, it.sourceDurationMs), transform = Keyframe(0, 0f, 0.05f, 0.8f)) }
        val wav = File(ctx.filesDir, "test/extract.wav")
        com.tahiedit.app.media.AudioDecoder.extractToWav(ctx, Uri.fromFile(src), wav)
        val wavDur = MediaProbe.audioDurationMs(ctx, Uri.fromFile(wav))
        assertTrue("extracted $wavDur", wavDur > 5000)
        val peaks = runBlocking { com.tahiedit.app.media.Waveforms.peaks(ctx, Uri.fromFile(wav).toString()) }
        assertNotNull(peaks); assertTrue(peaks!!.size > 100)
        val p = Project(
            name = "h", aspect = AspectRatio.R9_16, clips = listOf(photo, video),
            canvas = com.tahiedit.app.model.CanvasStyle(com.tahiedit.app.model.CanvasType.BLUR),
            muteClips = true,
            texts = listOf(TextOverlay(text = "Néon", startMs = 0, endMs = 5000, glow = true, color = 0xFFFF4FD8, opacity = 0.8f,
                keyframes = listOf(Keyframe(0, 0.3f, 0.3f), Keyframe(4000, 0.7f, 0.7f, 2f, 30f, 0.5f)))),
            audio = listOf(AudioClip(uri = Uri.fromFile(wav).toString(), name = "x", sourceDurationMs = wavDur, startMs = 500)),
            export = ExportSettings(480, 30),
        )
        val done = export(p)
        assertTrue(abs(durationOf(done.file) - p.durationMs) < 600)
        val c = CompositionFactory.build(ctx, p.copy(canvas = com.tahiedit.app.model.CanvasStyle(com.tahiedit.app.model.CanvasType.COLOR)), CompositionFactory.Options(480, 854, 30, false))
        assertNotNull(c)
    }

    companion object {
        private const val TAG = "EngineTest"
        var baseVideo: File? = null
    }
}
