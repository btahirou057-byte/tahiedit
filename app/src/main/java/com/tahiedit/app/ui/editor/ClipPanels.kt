package com.tahiedit.app.ui.editor

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.tahiedit.app.engine.Filters
import com.tahiedit.app.model.Adjustments
import com.tahiedit.app.model.ChromaKey
import com.tahiedit.app.model.Clip
import com.tahiedit.app.model.ClipAnimation
import com.tahiedit.app.model.CropRect
import com.tahiedit.app.model.FitMode
import com.tahiedit.app.model.Transition
import com.tahiedit.app.model.TransitionType
import com.tahiedit.app.ui.components.ChoiceChip
import com.tahiedit.app.ui.components.ColorRow
import com.tahiedit.app.ui.components.LabeledSlider
import com.tahiedit.app.ui.components.ToolButton
import java.util.Locale

@Composable
fun SpeedPanel(vm: EditorViewModel, clip: Clip) {
    if (clip.isImage) {
        Text("Durée de la photo", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(16.dp, 4.dp))
        LabeledSlider(
            "Durée", clip.durationMs / 1000f, 0.5f..15f, { String.format(Locale.FRANCE, "%.1f s", it) },
            onStart = { vm.checkpoint() },
        ) { v -> vm.updateClip(clip.id, false) { it.copy(trimEndMs = it.trimStartMs + (v * 1000).toLong()) } }
        return
    }
    val presets = listOf(0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 3f, 4f)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        presets.forEach { s -> ChoiceChip("${s}x", clip.speed == s) { vm.updateClip(clip.id) { it.copy(speed = s) } } }
    }
    Spacer(Modifier.height(8.dp))
    LabeledSlider(
        "Vitesse", clip.speed, 0.1f..8f, { String.format(Locale.FRANCE, "%.2fx", it) },
        onStart = { vm.checkpoint() },
    ) { v -> vm.updateClip(clip.id, false) { it.copy(speed = (Math.round(v * 20) / 20f).coerceIn(0.1f, 8f)) } }
    Text(
        "Durée : ${String.format(Locale.FRANCE, "%.1f", (clip.trimEndMs - clip.trimStartMs) / 1000f)} s → ${String.format(Locale.FRANCE, "%.1f", clip.durationMs / 1000f)} s · le son suit la vitesse",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp),
    )
}

@Composable
fun VolumePanel(vm: EditorViewModel, clip: Clip) {
    if (!clip.hasAudio || clip.isImage) {
        Text("Ce clip n'a pas de son.", modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    LabeledSlider("Volume", clip.volume * 100, 0f..200f, { "${it.toInt()} %" }, onStart = { vm.checkpoint() }) { v ->
        vm.updateClip(clip.id, false) { it.copy(volume = v / 100f) }
    }
    Row(Modifier.padding(horizontal = 16.dp)) {
        ChoiceChip("Muet", clip.volume == 0f) { vm.updateClip(clip.id) { it.copy(volume = if (it.volume == 0f) 1f else 0f) } }
        ChoiceChip("100 %", clip.volume == 1f) { vm.updateClip(clip.id) { it.copy(volume = 1f) } }
        if (clip.cleanAudioPath != null) {
            ChoiceChip("Son d'origine (annuler débruitage)", false) { vm.updateClip(clip.id) { it.copy(cleanAudioPath = null) } }
        }
    }
}

@Composable
fun FiltersPanel(vm: EditorViewModel, clip: Clip) {
    val context = LocalContext.current
    val req = remember(clip.uri, clip.trimStartMs) {
        ImageRequest.Builder(context).data(Uri.parse(clip.uri)).size(220).apply {
            if (!clip.isImage) videoFrameMillis(clip.trimStartMs + 300)
        }.build()
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Filters.all.forEach { f ->
            val sel = clip.filter == f.id
            Column(
                Modifier.width(72.dp).clickable { vm.updateClip(clip.id) { it.copy(filter = f.id) } },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AsyncImage(
                    model = req, contentDescription = f.name, contentScale = ContentScale.Crop,
                    colorFilter = ColorFilter.colorMatrix(ColorMatrix(Filters.toColorMatrix(f.m))),
                    modifier = Modifier.size(68.dp).clip(RoundedCornerShape(12.dp))
                        .border(if (sel) 3.dp else 0.dp, if (sel) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                )
                Text(f.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    TextButton(onClick = { vm.edit { p -> p.copy(clips = p.clips.map { it.copy(filter = clip.filter) }) }; vm.toast("Filtre appliqué à tous les clips.") }, modifier = Modifier.padding(horizontal = 8.dp)) {
        Text("Appliquer à tous les clips")
    }
}

@Composable
fun AdjustPanel(vm: EditorViewModel, clip: Clip) {
    val a = clip.adjust
    fun set(f: (Adjustments) -> Adjustments) = vm.updateClip(clip.id, false) { it.copy(adjust = f(it.adjust)) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        LabeledSlider("Luminosité", a.brightness * 100, -100f..100f, onStart = { vm.checkpoint() }) { v -> set { it.copy(brightness = v / 100f) } }
        LabeledSlider("Contraste", a.contrast * 100, -100f..100f, onStart = { vm.checkpoint() }) { v -> set { it.copy(contrast = v / 100f) } }
        LabeledSlider("Saturation", a.saturation, -100f..100f, onStart = { vm.checkpoint() }) { v -> set { it.copy(saturation = v) } }
        LabeledSlider("Température", a.temperature * 100, -100f..100f, onStart = { vm.checkpoint() }) { v -> set { it.copy(temperature = v / 100f) } }
        LabeledSlider("Teinte", a.hue, -180f..180f, { "${it.toInt()}°" }, onStart = { vm.checkpoint() }) { v -> set { it.copy(hue = v) } }
        Row(Modifier.padding(horizontal = 8.dp)) {
            TextButton(onClick = { vm.updateClip(clip.id) { it.copy(adjust = it.adjust.copy(brightness = 0f, contrast = 0f, saturation = 0f, temperature = 0f, hue = 0f)) } }) {
                Text("Réinitialiser")
            }
            TextButton(onClick = { vm.edit { p -> p.copy(clips = p.clips.map { it.copy(adjust = clip.adjust) }) } }) { Text("Appliquer à tous") }
        }
    }
}

@Composable
fun EffectsPanel(vm: EditorViewModel, clip: Clip) {
    val a = clip.adjust
    fun set(f: (Adjustments) -> Adjustments) = vm.updateClip(clip.id, false) { it.copy(adjust = f(it.adjust)) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        LabeledSlider("Netteté", a.sharpen * 100, 0f..100f, onStart = { vm.checkpoint() }) { v -> set { it.copy(sharpen = v / 100f) } }
        LabeledSlider("Vignette", a.vignette * 100, 0f..100f, onStart = { vm.checkpoint() }) { v -> set { it.copy(vignette = v / 100f) } }
        LabeledSlider("Grain film", a.grain * 100, 0f..100f, onStart = { vm.checkpoint() }) { v -> set { it.copy(grain = v / 100f) } }
        LabeledSlider("Flou", a.blur * 100, 0f..100f, onStart = { vm.checkpoint() }) { v -> set { it.copy(blur = v / 100f) } }
        LabeledSlider("Pixelisation", clip.pixelate * 100, 0f..100f, onStart = { vm.checkpoint() }) { v -> vm.updateClip(clip.id, false) { it.copy(pixelate = v / 100f) } }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Négatif", modifier = Modifier.weight(1f))
            Switch(clip.invert, { v -> vm.updateClip(clip.id) { it.copy(invert = v) } })
        }
    }
}

@Composable
fun CropPanel(vm: EditorViewModel, clip: Clip) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
        ToolButton(Icons.AutoMirrored.Rounded.RotateRight, "Pivoter 90°") { vm.updateClip(clip.id) { it.copy(rotation = (it.rotation + 90) % 360) } }
        ToolButton(Icons.Rounded.Flip, "Miroir H", selected = clip.flipH) { vm.updateClip(clip.id) { it.copy(flipH = !it.flipH) } }
        ToolButton(Icons.Rounded.Flip, "Miroir V", selected = clip.flipV, modifier = Modifier.rotate(90f)) { vm.updateClip(clip.id) { it.copy(flipV = !it.flipV) } }
        ToolButton(Icons.Rounded.RestartAlt, "Réinitialiser") {
            vm.updateClip(clip.id) { it.copy(rotation = 0, flipH = false, flipV = false, crop = CropRect(), transform = com.tahiedit.app.model.Keyframe(0, 0f, 0f), keyframes = emptyList()) }
        }
    }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        FitMode.entries.forEach { m -> ChoiceChip(m.label, clip.fit == m) { vm.updateClip(clip.id) { it.copy(fit = m) } } }
    }
    Text("Recadrage", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(16.dp, 6.dp, 16.dp, 0.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        val presets = listOf(
            "Libre" to null, "9:16" to (9f / 16f), "16:9" to (16f / 9f), "1:1" to 1f, "4:5" to 0.8f, "4:3" to (4f / 3f),
        )
        presets.forEach { (label, r) ->
            ChoiceChip(label, false) {
                if (r == null) vm.updateClip(clip.id) { it.copy(crop = CropRect()) } else vm.updateClip(clip.id) { c -> c.copy(crop = centeredCrop(c, r)) }
            }
        }
    }
    val c = clip.crop
    var zoom by remember(clip.id) { mutableFloatStateOf(1f / (c.right - c.left).coerceAtLeast(0.1f)) }
    LabeledSlider("Zoom / recadrage", zoom, 1f..4f, { String.format(Locale.FRANCE, "%.1fx", it) }, onStart = { vm.checkpoint() }) { z ->
        zoom = z
        vm.updateClip(clip.id, false) { cl ->
            val cx = (cl.crop.left + cl.crop.right) / 2
            val cy = (cl.crop.top + cl.crop.bottom) / 2
            val half = 0.5f / z
            val l = (cx - half).coerceIn(0f, 1f - 2 * half)
            val t = (cy - half).coerceIn(0f, 1f - 2 * half)
            cl.copy(crop = CropRect(l, t, l + 2 * half, t + 2 * half))
        }
    }
    LabeledSlider("Position horizontale", (c.left + c.right) / 2 * 100, 0f..100f, { "${it.toInt()}" }, onStart = { vm.checkpoint() }) { v ->
        vm.updateClip(clip.id, false) { cl ->
            val w = cl.crop.right - cl.crop.left
            val l = (v / 100f - w / 2).coerceIn(0f, 1f - w)
            cl.copy(crop = cl.crop.copy(left = l, right = l + w))
        }
    }
    LabeledSlider("Position verticale", (c.top + c.bottom) / 2 * 100, 0f..100f, { "${it.toInt()}" }, onStart = { vm.checkpoint() }) { v ->
        vm.updateClip(clip.id, false) { cl ->
            val h = cl.crop.bottom - cl.crop.top
            val t = (v / 100f - h / 2).coerceIn(0f, 1f - h)
            cl.copy(crop = cl.crop.copy(top = t, bottom = t + h))
        }
    }
}

/** Largest centred crop of the clip with the given width/height ratio. */
private fun centeredCrop(c: Clip, ratio: Float): CropRect {
    val w = if (c.rotation % 180 == 0) c.width else c.height
    val h = if (c.rotation % 180 == 0) c.height else c.width
    if (w <= 0 || h <= 0) return CropRect()
    val src = w.toFloat() / h
    return if (src > ratio) {
        val fw = ratio / src
        CropRect((1 - fw) / 2, 0f, (1 + fw) / 2, 1f)
    } else {
        val fh = src / ratio
        CropRect(0f, (1 - fh) / 2, 1f, (1 + fh) / 2)
    }
}

@Composable
fun AnimationPanel(vm: EditorViewModel, clip: Clip) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        ClipAnimation.entries.forEach { a -> ChoiceChip(a.label, clip.animation == a) { vm.updateClip(clip.id) { it.copy(animation = a) } } }
    }
    Text(
        "Les animations s'appliquent à l'image entière du clip (idéal pour les photos : effet « Ken Burns »).",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp),
    )
}

@Composable
fun TransitionPanel(vm: EditorViewModel, clip: Clip, isLast: Boolean) {
    if (isLast) {
        Text("Le dernier clip n'a pas de clip suivant : ajoutez un clip pour placer une transition.", modifier = Modifier.padding(16.dp))
        return
    }
    val t = clip.transitionOut
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TransitionType.entries.forEach { type ->
            val sel = t.type == type
            Column(
                Modifier.width(76.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clickable { vm.setTransition(clip.id, t.copy(type = type)) }.padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(transitionEmoji(type), fontSize = 22.sp)
                Text(type.label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, color = if (sel) Color.White else MaterialTheme.colorScheme.onSurface, maxLines = 1)
            }
        }
    }
    if (t.type != TransitionType.NONE) {
        LabeledSlider("Durée", t.durationMs / 1000f, 0.2f..2f, { String.format(Locale.FRANCE, "%.1f s", it) }, onStart = { vm.checkpoint() }) { v ->
            vm.edit(false) { p -> p.copy(clips = p.clips.map { if (it.id == clip.id) it.copy(transitionOut = it.transitionOut.copy(durationMs = (v * 1000).toLong())) else it }) }
        }
    }
    TextButton(onClick = { vm.setTransition(clip.id, t, all = true); vm.toast("Transition appliquée à tous les raccords.") }, modifier = Modifier.padding(horizontal = 8.dp)) {
        Text("Appliquer à tous les raccords")
    }
}

private fun transitionEmoji(t: TransitionType) = when (t) {
    TransitionType.NONE -> "⛔"
    TransitionType.FADE_BLACK -> "🌑"
    TransitionType.FLASH_WHITE -> "⚡"
    TransitionType.ZOOM_IN -> "🔍"
    TransitionType.ZOOM_OUT -> "🔭"
    TransitionType.SLIDE_LEFT -> "⬅️"
    TransitionType.SLIDE_UP -> "⬆️"
    TransitionType.SPIN -> "🌀"
    TransitionType.SHAKE -> "📳"
}

@Composable
fun ChromaPanel(vm: EditorViewModel, clip: Clip) {
    val k = clip.chromaKey
    fun set(f: (ChromaKey) -> ChromaKey) = vm.updateClip(clip.id, false) { it.copy(chromaKey = f(it.chromaKey)) }
    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Supprimer le fond de couleur", modifier = Modifier.weight(1f))
        Switch(k.enabled, { v -> vm.updateClip(clip.id) { it.copy(chromaKey = it.chromaKey.copy(enabled = v)) } })
    }
    if (k.enabled) {
        Row(Modifier.padding(horizontal = 16.dp)) {
            ChoiceChip("Vert", (k.color and 0xFFFFFF) == 0x00FF00L) { set { it.copy(color = 0xFF00FF00) } }
            ChoiceChip("Bleu", (k.color and 0xFFFFFF) == 0x0000FFL) { set { it.copy(color = 0xFF0000FF) } }
        }
        ColorRow(k.color) { c -> set { it.copy(color = c) } }
        LabeledSlider("Intensité", k.similarity * 100, 5f..90f, onStart = { vm.checkpoint() }) { v -> set { it.copy(similarity = v / 100f) } }
        LabeledSlider("Adoucissement", k.smoothness * 100, 1f..50f, onStart = { vm.checkpoint() }) { v -> set { it.copy(smoothness = v / 100f) } }
    }
    Text(
        "Incrustation chromatique en temps réel : filmez devant un fond vert ou bleu uni. Le fond devient noir/transparent dans la vidéo.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp),
    )
}

@Composable
fun Swatch(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(20.dp).clip(RoundedCornerShape(6.dp)).background(color).graphicsLayer { })
}


@Composable
fun CanvasPanel(vm: EditorViewModel, project: com.tahiedit.app.model.Project) {
    val c = project.canvas
    Row(Modifier.padding(horizontal = 16.dp)) {
        com.tahiedit.app.model.CanvasType.entries.forEach { t -> ChoiceChip(t.label, c.type == t) { vm.setCanvas({ it.copy(type = t) }) } }
    }
    when (c.type) {
        com.tahiedit.app.model.CanvasType.COLOR -> ColorRow(c.color) { col -> vm.setCanvas({ it.copy(color = col) }) }
        com.tahiedit.app.model.CanvasType.BLUR -> LabeledSlider("Intensité du flou", c.blur * 100, 0f..100f, onStart = { vm.checkpoint() }) { v ->
            vm.setCanvas({ it.copy(blur = v / 100f) }, record = false)
        }
        else -> Unit
    }
    Text(
        "Remplit les bandes autour des clips en mode « Ajuster » quand leur format diffère de celui du projet. Pincez la vidéo dans l'aperçu pour la zoomer ou la déplacer.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp),
    )
}
