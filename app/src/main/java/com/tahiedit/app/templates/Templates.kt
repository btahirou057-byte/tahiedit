package com.tahiedit.app.templates

import android.content.Context
import android.net.Uri
import com.tahiedit.app.media.SoundLibrary
import com.tahiedit.app.model.Adjustments
import com.tahiedit.app.model.AspectRatio
import com.tahiedit.app.model.AudioClip
import com.tahiedit.app.model.AudioKind
import com.tahiedit.app.model.Clip
import com.tahiedit.app.model.ClipAnimation
import com.tahiedit.app.model.FitMode
import com.tahiedit.app.model.FontStyleKey
import com.tahiedit.app.model.Project
import com.tahiedit.app.model.SmartFx
import com.tahiedit.app.model.StickerOverlay
import com.tahiedit.app.model.TextAnim
import com.tahiedit.app.model.TextOverlay
import com.tahiedit.app.model.Transition
import com.tahiedit.app.model.TransitionType
import com.tahiedit.app.model.newId

enum class TemplateCategory(val label: String, val emoji: String) {
    TIKTOK("TikTok", "🎵"),
    YOUTUBE("YouTube", "▶️"),
    INSTAGRAM("Instagram", "📸"),
    FACEBOOK("Facebook", "👍"),
    BIRTHDAY("Anniversaire", "🎂"),
    WEDDING("Mariage", "💍"),
    ADS("Publicité", "📣"),
    PRO("Professionnel", "💼"),
}

data class TemplateSlot(
    val durationMs: Long,
    val transition: TransitionType = TransitionType.NONE,
    val anim: ClipAnimation = ClipAnimation.NONE,
)

data class TemplateText(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val y: Float = 0.5f,
    val sizeRel: Float = 0.06f,
    val font: FontStyleKey = FontStyleKey.MODERN,
    val color: Long = 0xFFFFFFFF,
    val background: Long = 0x00000000,
    val animIn: TextAnim = TextAnim.POP,
    val animOut: TextAnim = TextAnim.FADE,
    val stroke: Float = 0f,
)

data class TemplateSticker(val emoji: String, val startMs: Long, val endMs: Long, val x: Float, val y: Float, val size: Float = 0.14f)

data class VideoTemplate(
    val id: String,
    val name: String,
    val category: TemplateCategory,
    val description: String,
    val aspect: AspectRatio,
    val slots: List<TemplateSlot>,
    val filter: String = "none",
    val adjust: Adjustments = Adjustments(),
    val texts: List<TemplateText> = emptyList(),
    val stickers: List<TemplateSticker> = emptyList(),
    val musicLoopId: String? = null,
    val musicBpm: Int = 120,
    val smartFx: SmartFx = SmartFx(),
    val colors: Pair<Long, Long>,
) {
    val durationMs get() = slots.sumOf { it.durationMs }
    val mediaCount get() = slots.size
}

object Templates {

    private fun beatSlots(count: Int, bpm: Int, beatsPerSlot: Int, transitions: List<TransitionType>, anims: List<ClipAnimation> = listOf(ClipAnimation.NONE)) =
        (0 until count).map {
            TemplateSlot((60_000L * beatsPerSlot / bpm), transitions[it % transitions.size], anims[it % anims.size])
        }

    val all: List<VideoTemplate> = listOf(
        // TikTok
        VideoTemplate(
            "tt_beat", "Beat Drop", TemplateCategory.TIKTOK, "Coupes sur le rythme, zooms et flashs",
            AspectRatio.R9_16,
            beatSlots(8, 128, 2, listOf(TransitionType.ZOOM_IN, TransitionType.FLASH_WHITE, TransitionType.SHAKE, TransitionType.SPIN), listOf(ClipAnimation.NONE, ClipAnimation.PULSE)),
            filter = "pop",
            texts = listOf(TemplateText("ATTENDS LA FIN 👀", 100, 1800, 0.18f, 0.055f, FontStyleKey.HEAVY, animIn = TextAnim.BOUNCE, stroke = 1f)),
            musicLoopId = "loop_dance", musicBpm = 128, smartFx = SmartFx(beatPulse = true),
            colors = 0xFFFF2D87 to 0xFF7C3AED,
        ),
        VideoTemplate(
            "tt_pov", "POV", TemplateCategory.TIKTOK, "Texte POV en haut, transitions glissées",
            AspectRatio.R9_16,
            beatSlots(5, 120, 4, listOf(TransitionType.SLIDE_UP, TransitionType.SLIDE_LEFT)),
            filter = "vivid",
            texts = listOf(TemplateText("POV : tu découvres ce lieu", 0, 4000, 0.15f, 0.045f, FontStyleKey.MODERN, 0xFF000000, 0xFFFFFFFF, TextAnim.TYPEWRITER)),
            musicLoopId = "loop_pop", musicBpm = 120,
            colors = 0xFF06B6D4 to 0xFF3B82F6,
        ),
        // YouTube
        VideoTemplate(
            "yt_intro", "Intro de chaîne", TemplateCategory.YOUTUBE, "Intro 16:9 avec titre et abonnement",
            AspectRatio.R16_9,
            listOf(TemplateSlot(2500, TransitionType.ZOOM_IN, ClipAnimation.KEN_BURNS_IN), TemplateSlot(2500, TransitionType.FLASH_WHITE), TemplateSlot(3000, TransitionType.NONE, ClipAnimation.KEN_BURNS_OUT)),
            filter = "cinema",
            texts = listOf(
                TemplateText("MA CHAÎNE", 300, 4500, 0.45f, 0.11f, FontStyleKey.HEAVY, animIn = TextAnim.ZOOM, stroke = 1.2f),
                TemplateText("Abonne-toi 🔔", 5200, 8000, 0.8f, 0.06f, FontStyleKey.MODERN, 0xFFFFFFFF, 0xFFE11D48, TextAnim.POP),
            ),
            musicLoopId = "loop_pop", musicBpm = 120,
            colors = 0xFFEF4444 to 0xFF111827,
        ),
        VideoTemplate(
            "yt_vlog", "Vlog", TemplateCategory.YOUTUBE, "Vlog du jour, ambiance chill",
            AspectRatio.R16_9,
            beatSlots(6, 90, 4, listOf(TransitionType.FADE_BLACK, TransitionType.SLIDE_LEFT), listOf(ClipAnimation.KEN_BURNS_IN, ClipAnimation.NONE)),
            filter = "film",
            texts = listOf(TemplateText("Vlog · Jour 1", 300, 3500, 0.82f, 0.06f, FontStyleKey.HAND, animIn = TextAnim.SLIDE_LEFT)),
            musicLoopId = "loop_chill", musicBpm = 90,
            colors = 0xFFF59E0B to 0xFF78350F,
        ),
        // Instagram
        VideoTemplate(
            "ig_reel", "Reel Lifestyle", TemplateCategory.INSTAGRAM, "Reel aéré, fondus et couleurs douces",
            AspectRatio.R9_16,
            beatSlots(6, 95, 4, listOf(TransitionType.FLASH_WHITE, TransitionType.ZOOM_OUT), listOf(ClipAnimation.KEN_BURNS_IN, ClipAnimation.KEN_BURNS_OUT)),
            filter = "rose",
            texts = listOf(TemplateText("good vibes only ✨", 400, 3500, 0.5f, 0.06f, FontStyleKey.SERIF_ITALIC, animIn = TextAnim.FADE)),
            musicLoopId = "loop_hiphop", musicBpm = 95,
            colors = 0xFFF472B6 to 0xFFF59E0B,
        ),
        VideoTemplate(
            "ig_carousel", "Post carré", TemplateCategory.INSTAGRAM, "Diaporama 1:1 élégant",
            AspectRatio.R1_1,
            beatSlots(5, 90, 4, listOf(TransitionType.FADE_BLACK), listOf(ClipAnimation.PAN_LEFT, ClipAnimation.PAN_RIGHT)),
            filter = "fade",
            texts = listOf(TemplateText("Nos meilleurs moments", 300, 3500, 0.85f, 0.055f, FontStyleKey.SERIF, animIn = TextAnim.SLIDE_UP)),
            musicLoopId = "loop_chill", musicBpm = 90,
            colors = 0xFFA78BFA to 0xFFFBCFE8,
        ),
        // Facebook
        VideoTemplate(
            "fb_story", "Story Facebook", TemplateCategory.FACEBOOK, "Story 9:16 avec titre animé",
            AspectRatio.R9_16,
            beatSlots(4, 120, 4, listOf(TransitionType.SLIDE_LEFT)),
            filter = "vivid",
            texts = listOf(TemplateText("Quelle journée ! 😍", 300, 3000, 0.2f, 0.055f, FontStyleKey.CASUAL, 0xFFFFFFFF, 0xCC1877F2, TextAnim.POP)),
            musicLoopId = "loop_pop", musicBpm = 120,
            colors = 0xFF1877F2 to 0xFF60A5FA,
        ),
        VideoTemplate(
            "fb_post", "Souvenirs 4:5", TemplateCategory.FACEBOOK, "Format 4:5 pour le fil d'actualité",
            AspectRatio.R4_5,
            beatSlots(5, 90, 4, listOf(TransitionType.FADE_BLACK, TransitionType.ZOOM_IN), listOf(ClipAnimation.KEN_BURNS_IN)),
            filter = "warm",
            texts = listOf(TemplateText("Souvenirs", 300, 3200, 0.5f, 0.09f, FontStyleKey.HAND, animIn = TextAnim.FADE)),
            musicLoopId = "loop_chill", musicBpm = 90,
            colors = 0xFF2563EB to 0xFFFBBF24,
        ),
        // Anniversaire
        VideoTemplate(
            "bday_party", "Joyeux anniversaire", TemplateCategory.BIRTHDAY, "Confettis, ballons et titre festif",
            AspectRatio.R9_16,
            beatSlots(6, 120, 4, listOf(TransitionType.FLASH_WHITE, TransitionType.SPIN, TransitionType.ZOOM_IN), listOf(ClipAnimation.POP_IN, ClipAnimation.KEN_BURNS_IN)),
            filter = "vivid",
            texts = listOf(
                TemplateText("Joyeux Anniversaire !", 200, 4000, 0.22f, 0.07f, FontStyleKey.CASUAL, 0xFFFFD60A, animIn = TextAnim.BOUNCE, stroke = 1.2f),
                TemplateText("Je t'aime ❤️", 8000, 12000, 0.8f, 0.06f, FontStyleKey.HAND, animIn = TextAnim.POP),
            ),
            stickers = listOf(
                TemplateSticker("🎂", 300, 4000, 0.5f, 0.75f, 0.18f),
                TemplateSticker("🎈", 0, 12000, 0.12f, 0.1f),
                TemplateSticker("🎉", 4000, 12000, 0.85f, 0.12f),
            ),
            musicLoopId = "loop_pop", musicBpm = 120, smartFx = SmartFx(beatFlash = true),
            colors = 0xFFFFD60A to 0xFFFF6B6B,
        ),
        VideoTemplate(
            "bday_memories", "Rétro anniversaire", TemplateCategory.BIRTHDAY, "Les années défilent, look vintage",
            AspectRatio.R1_1,
            beatSlots(8, 95, 4, listOf(TransitionType.FADE_BLACK, TransitionType.FLASH_WHITE), listOf(ClipAnimation.KEN_BURNS_IN, ClipAnimation.KEN_BURNS_OUT)),
            filter = "vintage", adjust = Adjustments(grain = 0.4f, vignette = 0.4f),
            texts = listOf(TemplateText("Happy Birthday", 300, 4000, 0.5f, 0.09f, FontStyleKey.HAND, 0xFFFFF1C1, animIn = TextAnim.TYPEWRITER)),
            musicLoopId = "loop_hiphop", musicBpm = 95,
            colors = 0xFFB45309 to 0xFFFDE68A,
        ),
        // Mariage
        VideoTemplate(
            "wed_elegant", "Mariage élégant", TemplateCategory.WEDDING, "Fondus lents, typographie classique",
            AspectRatio.R16_9,
            beatSlots(7, 90, 6, listOf(TransitionType.FADE_BLACK, TransitionType.FLASH_WHITE), listOf(ClipAnimation.KEN_BURNS_IN, ClipAnimation.PAN_RIGHT, ClipAnimation.KEN_BURNS_OUT)),
            filter = "fade", adjust = Adjustments(vignette = 0.35f),
            texts = listOf(
                TemplateText("Sarah & Karim", 500, 5000, 0.45f, 0.09f, FontStyleKey.SERIF_ITALIC, animIn = TextAnim.FADE),
                TemplateText("12 · 06 · 2026", 1200, 5000, 0.58f, 0.04f, FontStyleKey.CLEAN, animIn = TextAnim.FADE),
            ),
            stickers = listOf(TemplateSticker("💍", 500, 5000, 0.5f, 0.3f, 0.1f)),
            musicLoopId = "loop_chill", musicBpm = 90,
            colors = 0xFFF5F5F4 to 0xFFD6B98C,
        ),
        VideoTemplate(
            "wed_story", "Save the date", TemplateCategory.WEDDING, "Annonce verticale pour les invités",
            AspectRatio.R9_16,
            beatSlots(4, 90, 6, listOf(TransitionType.FADE_BLACK), listOf(ClipAnimation.KEN_BURNS_IN)),
            filter = "gold",
            texts = listOf(
                TemplateText("Save the date", 300, 6000, 0.2f, 0.075f, FontStyleKey.HAND, 0xFFFDE68A, animIn = TextAnim.FADE),
                TemplateText("Nous nous marions !", 6500, 15000, 0.8f, 0.05f, FontStyleKey.SERIF, animIn = TextAnim.SLIDE_UP),
            ),
            musicLoopId = "loop_chill", musicBpm = 90,
            colors = 0xFFD4AF37 to 0xFF1F2937,
        ),
        // Publicité
        VideoTemplate(
            "ad_promo", "Promo flash", TemplateCategory.ADS, "Offre spéciale avec prix et appel à l'action",
            AspectRatio.R9_16,
            beatSlots(5, 128, 4, listOf(TransitionType.ZOOM_IN, TransitionType.SLIDE_LEFT, TransitionType.FLASH_WHITE), listOf(ClipAnimation.POP_IN, ClipAnimation.KEN_BURNS_IN)),
            filter = "pop",
            texts = listOf(
                TemplateText("-50%", 200, 3500, 0.3f, 0.14f, FontStyleKey.HEAVY, 0xFFFFFFFF, 0xFFDC2626, TextAnim.ZOOM),
                TemplateText("Offre limitée", 1000, 6000, 0.45f, 0.05f, FontStyleKey.CONDENSED, animIn = TextAnim.SLIDE_LEFT),
                TemplateText("Commandez maintenant →", 6000, 9300, 0.85f, 0.05f, FontStyleKey.MODERN, 0xFF000000, 0xFFFFD60A, TextAnim.BOUNCE),
            ),
            musicLoopId = "loop_dance", musicBpm = 128, smartFx = SmartFx(beatPulse = true),
            colors = 0xFFDC2626 to 0xFFFFD60A,
        ),
        VideoTemplate(
            "ad_product", "Produit vedette", TemplateCategory.ADS, "Mise en valeur produit 1:1",
            AspectRatio.R1_1,
            beatSlots(4, 120, 4, listOf(TransitionType.ZOOM_OUT, TransitionType.SPIN), listOf(ClipAnimation.KEN_BURNS_IN, ClipAnimation.ROTATE_IN)),
            filter = "vivid", adjust = Adjustments(sharpen = 0.3f),
            texts = listOf(
                TemplateText("NOUVEAU", 200, 3000, 0.15f, 0.07f, FontStyleKey.HEAVY, 0xFF111827, 0xFFFFFFFF, TextAnim.POP),
                TemplateText("Disponible en boutique", 5000, 8000, 0.85f, 0.05f, FontStyleKey.MODERN, animIn = TextAnim.SLIDE_UP),
            ),
            musicLoopId = "loop_pop", musicBpm = 120,
            colors = 0xFF111827 to 0xFF10B981,
        ),
        // Professionnel
        VideoTemplate(
            "pro_corporate", "Présentation entreprise", TemplateCategory.PRO, "Sobre, 16:9, titres et sous-titres",
            AspectRatio.R16_9,
            beatSlots(5, 90, 6, listOf(TransitionType.SLIDE_LEFT, TransitionType.FADE_BLACK), listOf(ClipAnimation.PAN_LEFT, ClipAnimation.KEN_BURNS_IN)),
            filter = "cool",
            texts = listOf(
                TemplateText("Votre entreprise", 300, 4500, 0.42f, 0.08f, FontStyleKey.CONDENSED, animIn = TextAnim.SLIDE_UP),
                TemplateText("Innovation · Qualité · Service", 1000, 4500, 0.55f, 0.04f, FontStyleKey.CLEAN, animIn = TextAnim.FADE),
                TemplateText("contact@exemple.com", 16000, 20000, 0.85f, 0.045f, FontStyleKey.MODERN, 0xFFFFFFFF, 0xAA0F172A, TextAnim.FADE),
            ),
            musicLoopId = "loop_chill", musicBpm = 90,
            colors = 0xFF0F172A to 0xFF38BDF8,
        ),
        VideoTemplate(
            "pro_linkedin", "Annonce LinkedIn", TemplateCategory.PRO, "Format carré, message clair",
            AspectRatio.R1_1,
            beatSlots(4, 120, 6, listOf(TransitionType.FADE_BLACK), listOf(ClipAnimation.KEN_BURNS_IN)),
            filter = "none", adjust = Adjustments(contrast = 0.08f, sharpen = 0.2f),
            texts = listOf(
                TemplateText("Nous recrutons !", 300, 4000, 0.2f, 0.07f, FontStyleKey.MODERN, 0xFFFFFFFF, 0xDD0A66C2, TextAnim.POP),
                TemplateText("Rejoignez l'équipe", 4000, 12000, 0.85f, 0.05f, FontStyleKey.CLEAN, animIn = TextAnim.SLIDE_UP),
            ),
            musicLoopId = "loop_pop", musicBpm = 120,
            colors = 0xFF0A66C2 to 0xFFE0F2FE,
        ),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id }

    /** Creates a project from a template and the user's media (re-used in a loop if fewer). */
    fun apply(context: Context, t: VideoTemplate, media: List<Clip>, name: String): Project {
        require(media.isNotEmpty())
        val clips = t.slots.mapIndexed { i, slot ->
            val m = media[i % media.size]
            val base = if (m.isImage) {
                m.copy(trimStartMs = 0, trimEndMs = slot.durationMs)
            } else {
                val len = minOf(slot.durationMs, m.sourceDurationMs)
                // Different part of the video each time the same media is re-used.
                val pass = i / media.size
                val maxStart = (m.sourceDurationMs - len).coerceAtLeast(0)
                val start = if (maxStart == 0L) 0 else (maxStart * ((pass * 0.37 + 0.15) % 1.0)).toLong()
                m.copy(trimStartMs = start, trimEndMs = start + len)
            }
            base.copy(
                id = newId(), filter = t.filter, adjust = t.adjust, animation = slot.anim,
                fit = FitMode.FILL,
                transitionOut = Transition(slot.transition, 450),
            )
        }
        val total = clips.sumOf { it.durationMs }
        val texts = t.texts.map {
            TextOverlay(
                text = it.text, startMs = it.startMs.coerceAtMost(total - 300), endMs = it.endMs.coerceAtMost(total),
                y = it.y, sizeRel = it.sizeRel, font = it.font, color = it.color, backgroundColor = it.background,
                animIn = it.animIn, animOut = it.animOut, strokeWidth = it.stroke,
            )
        }.filter { it.endMs - it.startMs > 300 }
        val stickers = t.stickers.map {
            StickerOverlay(emoji = it.emoji, startMs = it.startMs.coerceAtMost(total - 300), endMs = it.endMs.coerceAtMost(total), x = it.x, y = it.y, sizeRel = it.size)
        }.filter { it.endMs - it.startMs > 300 }
        val audio = ArrayList<AudioClip>()
        t.musicLoopId?.let { id ->
            val sound = SoundLibrary.loops.first { it.id == id }
            val f = SoundLibrary.fileFor(context, sound)
            val loopLen = 60_000L * 32 / t.musicBpm // 8 bars of 4 beats
            val beatMs = 60_000.0 / t.musicBpm
            val beats = (0 until 32).map { (it * beatMs).toLong() }
            var start = 0L
            while (start < total) {
                val len = minOf(loopLen, total - start)
                audio.add(
                    AudioClip(
                        uri = Uri.fromFile(f).toString(), name = sound.name, kind = AudioKind.MUSIC, lane = 0,
                        startMs = start, sourceDurationMs = loopLen, trimStartMs = 0, trimEndMs = len,
                        volume = 0.8f, fadeOutMs = if (start + len >= total) 800 else 0, beatsMs = beats,
                    )
                )
                start += len
            }
        }
        return Project(
            name = name, aspect = t.aspect, clips = clips, texts = texts, stickers = stickers,
            audio = audio, smartFx = t.smartFx, templateId = t.id,
        )
    }
}
