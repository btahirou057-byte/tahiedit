package com.tahiedit.app.ui.editor

import android.Manifest
import android.content.pm.PackageManager
import android.speech.tts.Voice
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.automirrored.rounded.FormatAlignRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MovieFilter
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.tahiedit.app.ai.AutoMontage
import com.tahiedit.app.ai.BackgroundRemover
import com.tahiedit.app.ai.SpeechToText
import com.tahiedit.app.app
import com.tahiedit.app.media.SoundLibrary
import com.tahiedit.app.model.AspectRatio
import com.tahiedit.app.model.AudioClip
import com.tahiedit.app.model.AudioKind
import com.tahiedit.app.model.Clip
import com.tahiedit.app.model.FontStyleKey
import com.tahiedit.app.model.Project
import com.tahiedit.app.model.StickerOverlay
import com.tahiedit.app.model.TextAnim
import com.tahiedit.app.model.TextOverlay
import com.tahiedit.app.ui.components.ChoiceChip
import com.tahiedit.app.ui.components.ColorRow
import com.tahiedit.app.ui.components.GradientButton
import com.tahiedit.app.ui.components.LabeledSlider
import com.tahiedit.app.ui.components.ToolButton
import com.tahiedit.app.ui.components.ToolRow
import com.tahiedit.app.ui.components.formatTime
import java.util.Locale

// ------------------------------------------------------------------ Text

@Composable
fun TextPanel(vm: EditorViewModel, t: TextOverlay, startTab: Int = 0) {
    var tab by remember(t.id) { mutableIntStateOf(startTab) }
    TabRow(tab, containerColor = Color.Transparent) {
        listOf("Texte", "Police", "Style", "Animation").forEachIndexed { i, l ->
            Tab(tab == i, { tab = i }, text = { Text(l) })
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
        when (tab) {
            0 -> {
                var value by remember(t.id) { mutableStateOf(t.text) }
                var recorded by remember(t.id) { mutableStateOf(false) }
                OutlinedTextField(
                    value, { v ->
                        if (!recorded) { vm.checkpoint(); recorded = true }
                        value = v; vm.updateText(t.id, false) { it.copy(text = v) }
                    },
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp), minLines = 2, maxLines = 4,
                    label = { Text(if (t.isSubtitle) "Sous-titre" else "Texte") },
                )
                LabeledSlider("Taille", t.sizeRel * 1000, 15f..160f, { "${it.toInt()}" }, onStart = { vm.checkpoint() }) { v ->
                    vm.updateText(t.id, false) { it.copy(sizeRel = v / 1000f, scale = 1f) }
                }
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Alignement", modifier = Modifier.weight(1f))
                    ToolButton(Icons.AutoMirrored.Rounded.FormatAlignLeft, "Gauche", selected = t.align == 0) { vm.updateText(t.id) { it.copy(align = 0) } }
                    ToolButton(Icons.Rounded.FormatAlignCenter, "Centre", selected = t.align == 1) { vm.updateText(t.id) { it.copy(align = 1) } }
                    ToolButton(Icons.AutoMirrored.Rounded.FormatAlignRight, "Droite", selected = t.align == 2) { vm.updateText(t.id) { it.copy(align = 2) } }
                }
                Row(Modifier.padding(horizontal = 8.dp)) {
                    TextButton(onClick = { vm.updateText(t.id) { it.copy(x = 0.5f, y = if (it.isSubtitle) 0.84f else 0.5f, rotation = 0f, scale = 1f) } }) { Text("Recentrer") }
                    TextButton(onClick = { vm.updateText(t.id) { it.copy(endMs = vm.project.value?.durationMs ?: it.endMs, startMs = 0) } }) { Text("Toute la vidéo") }
                }
            }
            1 -> {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FontStyleKey.entries.forEach { f ->
                        val sel = t.font == f
                        Box(
                            Modifier.clip(RoundedCornerShape(12.dp))
                                .background(if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                                .clickable { vm.updateText(t.id) { it.copy(font = f) } }.padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Text(
                                f.label, color = if (sel) Color.White else MaterialTheme.colorScheme.onSurface, fontSize = 16.sp,
                                fontFamily = when (f.family) {
                                    "serif" -> FontFamily.Serif
                                    "monospace" -> FontFamily.Monospace
                                    "cursive" -> FontFamily.Cursive
                                    else -> FontFamily.SansSerif
                                },
                                fontWeight = if (f.bold) FontWeight.Bold else FontWeight.Normal,
                                fontStyle = if (f.italic) FontStyle.Italic else FontStyle.Normal,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Couleur du texte", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp))
                ColorRow(t.color) { c -> vm.updateText(t.id) { it.copy(color = c) } }
            }
            2 -> {
                Text("Styles prêts", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextPresets.forEach { pr ->
                        Box(
                            Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF3A3A44))
                                .clickable { vm.updateText(t.id) { pr.apply(it) } }.padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text(
                                pr.label, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                color = Color(pr.color.toInt()),
                                modifier = if (pr.bg ushr 24 != 0L) Modifier.background(Color(pr.bg.toInt()), RoundedCornerShape(6.dp)).padding(horizontal = 4.dp) else Modifier,
                            )
                        }
                    }
                }
                LabeledSlider("Opacité", t.opacity * 100, 0f..100f, { "${it.toInt()} %" }, onStart = { vm.checkpoint() }) { v -> vm.setOpacity(v / 100f, false) }
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Néon (lueur)", modifier = Modifier.weight(1f))
                    Switch(t.glow, { v -> vm.updateText(t.id) { it.copy(glow = v) } })
                }
                Text("Fond", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp))
                ColorRow(t.backgroundColor, allowNone = true) { c -> vm.updateText(t.id) { it.copy(backgroundColor = if (c ushr 24 == 0L) 0 else (c and 0xFFFFFF) or 0xCC000000) } }
                Text("Contour", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp))
                ColorRow(t.strokeColor) { c -> vm.updateText(t.id) { it.copy(strokeColor = c, strokeWidth = if (it.strokeWidth == 0f) 1f else it.strokeWidth) } }
                LabeledSlider("Épaisseur du contour", t.strokeWidth * 100, 0f..300f, { "${it.toInt()}" }, onStart = { vm.checkpoint() }) { v ->
                    vm.updateText(t.id, false) { it.copy(strokeWidth = v / 100f) }
                }
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Ombre portée", modifier = Modifier.weight(1f))
                    Switch(t.shadow, { v -> vm.updateText(t.id) { it.copy(shadow = v) } })
                }
            }
            else -> {
                Text("Entrée", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp)) {
                    TextAnim.entries.forEach { a -> ChoiceChip(a.label, t.animIn == a) { vm.updateText(t.id) { it.copy(animIn = a) } } }
                }
                Text("Sortie", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp)) {
                    TextAnim.entries.filter { it != TextAnim.TYPEWRITER }.forEach { a -> ChoiceChip(a.label, t.animOut == a) { vm.updateText(t.id) { it.copy(animOut = a) } } }
                }
                Text(
                    "Durée à l'écran : ${formatTime(t.endMs - t.startMs, true)} — ajustez-la avec les poignées sur la timeline.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

// ------------------------------------------------------------------ Stickers

private val EmojiSets = listOf(
    "Populaires" to "😂❤️🔥😍👍🎉✨😎🥰😭🙏💯👀🤩😱🥳💪👏🤣😅😇🤔😴",
    "Fête" to "🎂🎈🎉🎊🎁🥂🍾🎆🎇🪩🎶🎵🎤💃🕺👑🌟⭐💫",
    "Amour" to "💍💐💖💕💞💓💗💘💝🌹🥀💌😘😻🫶👩‍❤️‍👨",
    "Nature" to "🌈☀️🌙⛅🌊🌴🌸🌻🍀🍁❄️🔥⚡🌍🦋🐶🐱",
    "Objets" to "📸🎬🎥📱💻🎧🚗✈️🏆⚽🏀💰💎📣🔔⏰📍✅❌⚠️➡️⬅️⬆️⬇️",
)

@Composable
fun StickersPanel(vm: EditorViewModel) {
    var set by remember { mutableIntStateOf(0) }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.addStickerFromImage(uri) }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        ChoiceChip("🖼 Image du téléphone", false) { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        EmojiSets.forEachIndexed { i, (name, _) -> ChoiceChip(name, set == i) { set = i } }
    }
    val emojis = remember(set) { splitEmojis(EmojiSets[set].second) }
    LazyVerticalGrid(GridCells.Adaptive(48.dp), Modifier.height(200.dp).padding(horizontal = 8.dp)) {
        items(emojis) { e ->
            Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).clickable { vm.addSticker(emoji = e) }, contentAlignment = Alignment.Center) {
                Text(e, fontSize = 28.sp)
            }
        }
    }
}

private fun splitEmojis(s: String): List<String> {
    val out = ArrayList<String>()
    val it = java.text.BreakIterator.getCharacterInstance()
    it.setText(s)
    var start = it.first()
    var end = it.next()
    while (end != java.text.BreakIterator.DONE) {
        out.add(s.substring(start, end)); start = end; end = it.next()
    }
    return out.filter { it.isNotBlank() }
}

@Composable
fun StickerEditPanel(vm: EditorViewModel, s: StickerOverlay) {
    Text("Animation", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 16.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp)) {
        TextAnim.entries.filter { it != TextAnim.TYPEWRITER }.forEach { a -> ChoiceChip(a.label, s.anim == a) { vm.updateSticker(s.id) { it.copy(anim = a) } } }
    }
    LabeledSlider("Taille", s.scale * 100, 20f..400f, { "${it.toInt()} %" }, onStart = { vm.checkpoint() }) { v -> vm.updateSticker(s.id, false) { it.copy(scale = v / 100f) } }
    LabeledSlider("Rotation", s.rotation, 0f..360f, { "${it.toInt()}°" }, onStart = { vm.checkpoint() }) { v -> vm.updateSticker(s.id, false) { it.copy(rotation = v) } }
    LabeledSlider("Opacité", s.opacity * 100, 0f..100f, { "${it.toInt()} %" }, onStart = { vm.checkpoint() }) { v -> vm.setOpacity(v / 100f, false) }
    Text("Astuce : déplacez, pincez et tournez l'autocollant directement sur l'aperçu.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
}

// ------------------------------------------------------------------ Audio

@Composable
fun AudioAddPanel(vm: EditorViewModel, onRecord: () -> Unit, onTts: () -> Unit) {
    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.addAudio(uri, AudioKind.MUSIC) }
    val pickVideoAudio = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.addAudioFromVideo(uri) }
    ToolRow {
        ToolButton(Icons.Rounded.LibraryMusic, "Musique") { pickAudio.launch(arrayOf("audio/*")) }
        ToolButton(Icons.Rounded.Mic, "Voix off", onClick = onRecord)
        ToolButton(Icons.Rounded.RecordVoiceOver, "Texte → voix", onClick = onTts)
        ToolButton(Icons.Rounded.MovieFilter, "Extraire le son") { pickVideoAudio.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }
    }
    Text("Musiques intégrées (libres de droits)", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(16.dp, 6.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        SoundLibrary.loops.forEach { s -> ChoiceChip("${s.emoji} ${s.name}", false) { vm.addSound(s) } }
    }
    Text("Effets sonores", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(16.dp, 10.dp, 16.dp, 4.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        SoundLibrary.effects.forEach { s -> ChoiceChip("${s.emoji} ${s.name}", false) { vm.addSound(s) } }
    }
}

@Composable
fun AudioEditPanel(vm: EditorViewModel, a: AudioClip) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text("${a.kind.label} · ${a.name}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp), maxLines = 1)
        LabeledSlider("Volume", a.volume * 100, 0f..200f, { "${it.toInt()} %" }, onStart = { vm.checkpoint() }) { v -> vm.updateAudio(a.id, false) { it.copy(volume = v / 100f) } }
        LabeledSlider("Fondu d'entrée", a.fadeInMs / 1000f, 0f..5f, { String.format(Locale.FRANCE, "%.1f s", it) }, onStart = { vm.checkpoint() }) { v -> vm.updateAudio(a.id, false) { it.copy(fadeInMs = (v * 1000).toLong()) } }
        LabeledSlider("Fondu de sortie", a.fadeOutMs / 1000f, 0f..5f, { String.format(Locale.FRANCE, "%.1f s", it) }, onStart = { vm.checkpoint() }) { v -> vm.updateAudio(a.id, false) { it.copy(fadeOutMs = (v * 1000).toLong()) } }
        ToolRow {
            ToolButton(Icons.Rounded.GraphicEq, if (a.beatsMs.isEmpty()) "Rythme" else "${a.beatsMs.size} temps") { vm.detectBeats(a.id) }
            ToolButton(Icons.Rounded.Bolt, "Caler les coupes", enabled = a.beatsMs.isNotEmpty()) { vm.syncClipsToBeats() }
            ToolButton(Icons.Rounded.MusicNote, "Début ici") { vm.updateAudio(a.id) { it.copy(startMs = vm.position) } }
            ToolButton(Icons.Rounded.ViewCarousel, "Piste suivante") { vm.updateAudio(a.id) { it.copy(lane = it.lane + 1) } }
        }
        Text(
            "Glissez le bloc sur la timeline pour le déplacer ; les poignées blanches coupent le début et la fin.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp, 4.dp),
        )
    }
}

@Composable
fun RecordPanel(vm: EditorViewModel) {
    val context = LocalContext.current
    var recording by remember { mutableStateOf(false) }
    var startedAt by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var level by remember { mutableFloatStateOf(0f) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) vm.toast("Autorisez le micro pour enregistrer votre voix.")
        else { startedAt = vm.position; recording = vm.startRecording() }
    }
    LaunchedEffect(recording) {
        while (recording) {
            elapsed = vm.recorder.elapsedMs()
            level = (vm.recorder.amplitude() / 20000f).coerceIn(0f, 1f)
            kotlinx.coroutines.delay(80)
        }
    }
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (recording) "Enregistrement… ${formatTime(elapsed, true)}" else "La vidéo est lue pendant l'enregistrement pour caler votre voix.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier.size(72.dp + (level * 16).dp).clip(CircleShape).background(if (recording) Color(0xFFE5484D) else MaterialTheme.colorScheme.primary)
                .clickable {
                    if (recording) {
                        recording = false
                        vm.stopRecording(startedAt)
                    } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        startedAt = vm.position
                        recording = vm.startRecording()
                    } else permission.launch(Manifest.permission.RECORD_AUDIO)
                },
            contentAlignment = Alignment.Center,
        ) { Icon(if (recording) Icons.Rounded.Stop else Icons.Rounded.Mic, null, tint = Color.White, modifier = Modifier.size(34.dp)) }
    }
}

@Composable
fun TtsPanel(vm: EditorViewModel) {
    var text by remember { mutableStateOf("") }
    var lang by remember { mutableStateOf(Locale.FRENCH) }
    var rate by remember { mutableFloatStateOf(1f) }
    var pitch by remember { mutableFloatStateOf(1f) }
    var subtitle by remember { mutableStateOf(true) }
    var voices by remember { mutableStateOf<List<Voice>>(emptyList()) }
    var voice by remember { mutableStateOf<Voice?>(null) }
    LaunchedEffect(lang) {
        val engine = vm.ttsEngine()
        if (engine.awaitReady()) { voices = engine.voices(lang); voice = voices.firstOrNull() }
    }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), minLines = 2, maxLines = 5, label = { Text("Texte à dire") })
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(16.dp, 8.dp)) {
            listOf(Locale.FRENCH to "Français", Locale.ENGLISH to "English", Locale("es") to "Español", Locale("pt") to "Português", Locale("ar") to "العربية", Locale.GERMAN to "Deutsch").forEach { (l, n) ->
                ChoiceChip(n, lang.language == l.language) { lang = l }
            }
        }
        if (voices.size > 1) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                voices.take(12).forEachIndexed { i, v -> ChoiceChip("Voix ${i + 1}" + if (v.isNetworkConnectionRequired) " (en ligne)" else "", voice == v) { voice = v } }
            }
        }
        LabeledSlider("Débit", rate, 0.5f..2f, { String.format(Locale.FRANCE, "%.1fx", it) }) { rate = it }
        LabeledSlider("Hauteur", pitch, 0.5f..2f, { String.format(Locale.FRANCE, "%.1f", it) }) { pitch = it }
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Ajouter aussi en sous-titre", Modifier.weight(1f)); Switch(subtitle, { subtitle = it })
        }
        GradientButton("Générer la voix", Modifier.fillMaxWidth().padding(16.dp), Icons.Rounded.RecordVoiceOver) {
            vm.textToSpeech(text, lang, voice, rate, pitch, subtitle)
        }
    }
}

// ------------------------------------------------------------------ Format

@Composable
fun FormatPanel(vm: EditorViewModel, project: Project) {
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AspectRatio.entries.forEach { a ->
            val sel = project.aspect == a
            Column(
                Modifier.clip(RoundedCornerShape(14.dp))
                    .background(if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clickable { vm.setAspect(a) }.padding(12.dp).width(92.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val bw = if (a.w >= a.h) 44.dp else (44 * a.w / a.h).dp
                val bh = if (a.h >= a.w) 44.dp else (44 * a.h / a.w).dp
                Box(Modifier.size(bw, bh).clip(RoundedCornerShape(4.dp)).background(if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline))
                Spacer(Modifier.height(6.dp))
                Text(a.label, style = MaterialTheme.typography.titleSmall)
                Text(a.hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
        }
    }
    Text(
        "Chaque clip est ajusté au format (bandes noires) ou le remplit : réglez-le dans Recadrer > Ajuster / Remplir.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp),
    )
}

// ------------------------------------------------------------------ AI

@Composable
fun AiPanel(
    vm: EditorViewModel,
    clip: Clip?,
    project: Project,
    onSubtitles: () -> Unit,
    onTts: () -> Unit,
    onDenoise: () -> Unit,
    onBgRemove: () -> Unit,
    onAutoMontage: () -> Unit,
    onChroma: () -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        ToolRow {
            ToolButton(Icons.Rounded.ClosedCaption, "Sous-titres auto", onClick = onSubtitles)
            ToolButton(Icons.Rounded.RecordVoiceOver, "Texte → voix", onClick = onTts)
            ToolButton(Icons.Rounded.GraphicEq, "Supprimer bruit", enabled = clip != null && !clip.isImage, onClick = onDenoise)
            ToolButton(Icons.Rounded.AutoFixHigh, "Améliorer", enabled = clip != null) { clip?.let { vm.enhance(it.id) } }
            ToolButton(Icons.Rounded.PersonRemove, "Retirer le fond", enabled = clip != null) { if (clip?.isImage == true) onBgRemove() else onChroma() }
            ToolButton(Icons.Rounded.ViewCarousel, "Scènes", enabled = clip != null && !clip.isImage) { clip?.let { vm.detectScenes(it.id) } }
            ToolButton(Icons.Rounded.AutoAwesome, "Montage auto", enabled = project.clips.isNotEmpty(), onClick = onAutoMontage)
        }
        if (clip == null) {
            Text("Sélectionnez un clip sur la timeline pour les outils qui s'appliquent à un clip.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp, 4.dp))
        }
        Text("Effets intelligents", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(16.dp, 10.dp, 16.dp, 4.dp))
        val hasBeats = project.timelineBeats().isNotEmpty()
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Pulsation sur le rythme")
                Text(if (hasBeats) "Zoom bref à chaque temps de la musique" else "Nécessite une musique analysée (Audio > Rythme)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(project.smartFx.beatPulse, { v -> vm.setSmartFx { it.copy(beatPulse = v) } }, enabled = hasBeats)
        }
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Flash sur le rythme", Modifier.weight(1f))
            Switch(project.smartFx.beatFlash, { v -> vm.setSmartFx { it.copy(beatFlash = v) } }, enabled = hasBeats)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp)) {
            ChoiceChip("🎞 Ken Burns auto sur les photos", false) { vm.autoKenBurns() }
            ChoiceChip("✨ Transitions auto", false) { vm.autoTransitions() }
            ChoiceChip("🥁 Caler les coupes sur le rythme", false) { vm.syncClipsToBeats() }
        }
    }
}

@Composable
fun SubtitlesPanel(vm: EditorViewModel) {
    val context = LocalContext.current
    var lang by remember { mutableStateOf(SpeechToText.languages.firstOrNull { it.code == context.app.settings.subtitleLanguage } ?: SpeechToText.languages[0]) }
    var replace by remember { mutableStateOf(true) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(
            "La parole des clips et des voix off est transcrite sur le téléphone (reconnaissance vocale hors ligne), puis découpée en sous-titres modifiables.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp, 4.dp),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp)) {
            SpeechToText.languages.forEach { l -> ChoiceChip(l.label + if (vm.modelInstalled(l)) " ✓" else "", lang == l) { lang = l } }
        }
        if (!vm.modelInstalled(lang)) {
            Text("Premier usage : téléchargement unique du modèle ${lang.label} (~${lang.sizeMb} Mo).", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        }
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Remplacer les sous-titres existants", Modifier.weight(1f)); Switch(replace, { replace = it })
        }
        GradientButton("Générer les sous-titres", Modifier.fillMaxWidth().padding(16.dp), Icons.Rounded.ClosedCaption) {
            vm.autoSubtitles(lang, replace)
        }
        TextButton(onClick = { vm.addText("Sous-titre", subtitle = true) }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Ajouter un sous-titre manuellement") }
    }
}

@Composable
fun DenoisePanel(vm: EditorViewModel, clip: Clip) {
    var strength by remember { mutableFloatStateOf(0.6f) }
    Text(
        "Réduction du bruit de fond (vent, souffle, ronronnement) par filtrage spectral, calculée sur le téléphone.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp, 4.dp),
    )
    LabeledSlider("Intensité", strength * 100, 10f..100f, { "${it.toInt()} %" }) { strength = it / 100f }
    Row(Modifier.padding(horizontal = 8.dp)) {
        Button(onClick = { vm.denoise(clip.id, strength) }, modifier = Modifier.padding(8.dp)) { Text("Supprimer le bruit") }
        if (clip.cleanAudioPath != null) TextButton(onClick = { vm.updateClip(clip.id) { it.copy(cleanAudioPath = null) } }, modifier = Modifier.padding(8.dp)) { Text("Son d'origine") }
    }
}

@Composable
fun BgRemovePanel(vm: EditorViewModel, clip: Clip) {
    var color by remember { mutableStateOf(0xFFFFFFFFL) }
    Text(
        "Détection de la personne par IA (sur le téléphone), puis remplacement de l'arrière-plan.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp, 4.dp),
    )
    ColorRow(color) { color = it }
    ToolRow {
        ToolButton(Icons.Rounded.Image, "Fond couleur") { vm.removeBackground(clip.id, BackgroundRemover.Mode.COLOR, color.toInt()) }
        ToolButton(Icons.Rounded.AutoFixHigh, "Fond flou") { vm.removeBackground(clip.id, BackgroundRemover.Mode.BLUR, 0) }
        ToolButton(Icons.Rounded.PersonRemove, "Détourer") { vm.removeBackground(clip.id, BackgroundRemover.Mode.TRANSPARENT, 0) }
    }
}

@Composable
fun AutoMontagePanel(vm: EditorViewModel) {
    var style by remember { mutableStateOf(AutoMontage.Style.DYNAMIC) }
    var target by remember { mutableLongStateOf(30_000L) }
    var title by remember { mutableStateOf("") }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Text(
            "Recrée le montage à partir des médias du projet : meilleurs moments, coupes sur la musique analysée, transitions et style.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp, 4.dp),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            AutoMontage.Style.entries.forEach { s -> ChoiceChip(s.label, style == s) { style = s } }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(12.dp, 6.dp)) {
            listOf(15_000L to "15 s", 30_000L to "30 s", 60_000L to "1 min").forEach { (v, l) -> ChoiceChip(l, target == v) { target = v } }
        }
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, label = { Text("Titre (facultatif)") })
        GradientButton("Créer le montage", Modifier.fillMaxWidth().padding(16.dp), Icons.Rounded.AutoAwesome) { vm.autoMontage(style, target, title) }
    }
}


/** Ready-made text looks (one tap). */
class TextPreset(val label: String, val color: Long, val bg: Long, val stroke: Long, val strokeWidth: Float, val font: FontStyleKey, val glow: Boolean = false, val shadow: Boolean = false) {
    fun apply(t: TextOverlay) = t.copy(
        color = color, backgroundColor = bg, strokeColor = stroke, strokeWidth = strokeWidth,
        font = font, glow = glow, shadow = shadow,
    )
}

val TextPresets = listOf(
    TextPreset("Classique", 0xFFFFFFFF, 0, 0xFF000000, 0f, FontStyleKey.MODERN, shadow = true),
    TextPreset("Contour", 0xFFFFFFFF, 0, 0xFF000000, 1.6f, FontStyleKey.HEAVY),
    TextPreset("Jaune viral", 0xFFFFE600, 0, 0xFF000000, 1.8f, FontStyleKey.HEAVY),
    TextPreset("Bulle", 0xFF111111, 0xFFFFFFFF, 0xFF000000, 0f, FontStyleKey.MODERN),
    TextPreset("Étiquette", 0xFFFFFFFF, 0xEEE11D48, 0xFF000000, 0f, FontStyleKey.CONDENSED),
    TextPreset("Néon rose", 0xFFFF4FD8, 0, 0xFF000000, 0f, FontStyleKey.CASUAL, glow = true),
    TextPreset("Néon bleu", 0xFF4FD8FF, 0, 0xFF000000, 0f, FontStyleKey.MODERN, glow = true),
    TextPreset("Rétro", 0xFFFF9F1C, 0, 0xFF5B2A86, 1.4f, FontStyleKey.SERIF),
    TextPreset("Élégant", 0xFFFDE68A, 0, 0xFF000000, 0f, FontStyleKey.SERIF_ITALIC, shadow = true),
    TextPreset("Machine", 0xFF00FF9C, 0xCC000000, 0xFF000000, 0f, FontStyleKey.MONO),
)
