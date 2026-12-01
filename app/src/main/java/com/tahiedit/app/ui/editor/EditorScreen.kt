package com.tahiedit.app.ui.editor

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.PictureInPicture
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Diamond
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CallMerge
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FilterVintage
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.ViewModelProvider
import androidx.compose.ui.platform.LocalContext
import android.app.Application
import com.tahiedit.app.model.Project
import com.tahiedit.app.ui.components.GradientButton
import com.tahiedit.app.ui.components.PanelHeader
import com.tahiedit.app.ui.components.ToolButton
import com.tahiedit.app.ui.components.ToolRow
import com.tahiedit.app.ui.components.formatTime
import com.tahiedit.app.ui.export.ExportSheet
import com.tahiedit.app.ui.home.BusyDialog
import com.tahiedit.app.ui.theme.BrandGradient

enum class PanelKind(val title: String) {
    SPEED("Vitesse"), VOLUME("Volume"), FILTERS("Filtres"), ADJUST("Réglages"), EFFECTS("Effets"),
    CROP("Recadrer, pivoter, retourner"), ANIMATION("Animation du clip"), TRANSITION("Transition"),
    CHROMA("Fond vert"), DENOISE("Supprimer le bruit de fond"), BG_REMOVE("Supprimer l'arrière-plan"),
    TEXT("Texte"), STICKERS("Autocollants et emojis"), STICKER_EDIT("Autocollant"),
    AUDIO_ADD("Ajouter du son"), AUDIO_EDIT("Audio"), RECORD("Enregistrer une voix"), TTS("Texte en voix"),
    FORMAT("Format de la vidéo"), AI("Outils IA"), SUBTITLES("Sous-titres automatiques"), AUTOMONTAGE("Montage automatique"),
    CANVAS("Arrière-plan"),
}

@Composable
fun EditorScreen(projectId: String, onBack: () -> Unit) {
    val application = LocalContext.current.applicationContext as Application
    val vm: EditorViewModel = viewModel(factory = ViewModelProvider.AndroidViewModelFactory.getInstance(application))
    LaunchedEffect(projectId) { vm.load(projectId) }
    val project by vm.project.collectAsState()
    val selection by vm.selection.collectAsState()
    val task by vm.task.collectAsState()
    val message by vm.message.collectAsState()
    val playing by vm.preview.playing.collectAsState()
    val position by vm.preview.position.collectAsState()
    val canUndo by vm.canUndo.collectAsState()
    val canRedo by vm.canRedo.collectAsState()
    val textEditRequest by vm.textEditRequest.collectAsState()
    var panel by remember { mutableStateOf<PanelKind?>(null) }
    var textTab by remember { mutableIntStateOf(0) }
    var showExport by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    KeepScreenOn()
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        vm.preview.pause()
        vm.saveNow()
    }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.clearMessage() } }
    LaunchedEffect(textEditRequest) { if (textEditRequest > 0) { textTab = 0; panel = PanelKind.TEXT } }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris -> vm.addMedia(uris) }
    val pickReplace = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val c = vm.selectedClip()
        if (uri != null && c != null) vm.replaceClip(c.id, uri)
    }
    val pickOverlay = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) vm.addStickerFromImage(uri) }
    fun addMedia() = pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))

    BackHandler {
        when {
            fullscreen -> fullscreen = false
            panel != null -> panel = null
            selection != Selection.None -> vm.select(Selection.None)
            else -> { vm.saveNow(); onBack() }
        }
    }

    val p = project
    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { Box(Modifier.fillMaxSize()) {
        if (p == null) {
            Text("Chargement…", Modifier.align(Alignment.Center))
        } else Column(Modifier.fillMaxSize().systemBarsPadding()) {
            // Top bar
            if (!fullscreen) Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.saveNow(); onBack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Retour") }
                Text(
                    p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).clickable { renaming = true },
                )
                IconButton(onClick = { vm.undo() }, enabled = canUndo) { Icon(Icons.AutoMirrored.Rounded.Undo, "Annuler") }
                IconButton(onClick = { vm.redo() }, enabled = canRedo) { Icon(Icons.AutoMirrored.Rounded.Redo, "Rétablir") }
                GradientButton("Exporter", Modifier.padding(end = 8.dp), Icons.Rounded.FileUpload) { vm.preview.pause(); showExport = true }
            }

            PreviewArea(vm, p, Modifier.weight(1f).fillMaxWidth())

            // Transport
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${formatTime(position, true)} / ${formatTime(p.durationMs)}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(BrandGradient).clickable { vm.preview.togglePlay() },
                    contentAlignment = Alignment.Center,
                ) { Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Pause" else "Lecture", tint = Color.White) }
                Row(Modifier.weight(1f), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End) {
                    TextButton(onClick = { vm.preview.seekTo(0) }) { Text("⏮") }
                    IconButton(onClick = { fullscreen = !fullscreen }) {
                        Icon(if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (fullscreen) "Quitter le plein écran" else "Plein écran")
                    }
                }
            }

            val current = panel
            if (fullscreen) {
                // Only the preview and transport are visible.
            } else if (current == null) {
                Timeline(
                    vm, p, Modifier.fillMaxWidth().height(200.dp),
                    onAddMedia = ::addMedia,
                    onOpenTransition = { id -> vm.select(Selection.ClipSel(id)); panel = PanelKind.TRANSITION },
                )
                BottomTools(vm, p, selection,
                    open = { k -> panel = k },
                    addMedia = ::addMedia,
                    replace = { pickReplace.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                    openText = { tab -> textTab = tab; panel = PanelKind.TEXT },
                    overlayImage = { pickOverlay.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                )
            } else {
                Column(Modifier.fillMaxWidth().heightIn(min = 160.dp, max = 340.dp).background(MaterialTheme.colorScheme.surfaceContainer)) {
                    PanelHeader(current.title, onDone = { panel = null })
                    PanelContent(vm, p, selection, current, textTab, onOpen = { panel = it }, onClose = { panel = null })
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
    } }

    task?.let { t -> BusyDialog(t.title, t.progress, t.detail, onCancel = if (t.progress != null) ({ vm.cancelTask() }) else null) }

    if (showExport && p != null) ExportSheet(vm, p) { showExport = false }

    if (renaming && p != null) {
        var name by remember { mutableStateOf(p.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Nom du projet") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.rename(name); renaming = false }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun BottomTools(
    vm: EditorViewModel,
    p: Project,
    selection: Selection,
    open: (PanelKind) -> Unit,
    addMedia: () -> Unit,
    replace: () -> Unit,
    openText: (Int) -> Unit,
    overlayImage: () -> Unit,
) {
    Box(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
        when (selection) {
            Selection.None -> ToolRow {
                ToolButton(Icons.Rounded.Add, "Médias", onClick = addMedia)
                ToolButton(Icons.Rounded.MusicNote, "Audio") { open(PanelKind.AUDIO_ADD) }
                ToolButton(Icons.Rounded.Title, "Texte") { vm.addText(); openText(0) }
                ToolButton(Icons.Rounded.EmojiEmotions, "Autocollants") { open(PanelKind.STICKERS) }
                ToolButton(Icons.Rounded.ClosedCaption, "Sous-titres") { open(PanelKind.SUBTITLES) }
                ToolButton(Icons.Rounded.AutoAwesome, "IA") { open(PanelKind.AI) }
                ToolButton(Icons.Rounded.AspectRatio, "Format") { open(PanelKind.FORMAT) }
                ToolButton(Icons.Rounded.Wallpaper, "Arrière-plan") { open(PanelKind.CANVAS) }
                ToolButton(Icons.Rounded.PictureInPicture, "Superposition", onClick = overlayImage)
                ToolButton(Icons.Rounded.ContentCut, "Diviser", enabled = p.clips.isNotEmpty()) { vm.splitAtPlayhead() }
            }
            is Selection.ClipSel -> {
                val clip = p.clips.firstOrNull { it.id == selection.id }
                if (clip != null) ToolRow {
                    ToolButton(Icons.Rounded.Close, "Fermer") { vm.select(Selection.None) }
                    ToolButton(Icons.Rounded.ContentCut, "Diviser") { vm.splitAtPlayhead() }
                    ToolButton(Icons.Rounded.Diamond, "Image clé", selected = vm.hasKeyframeAtPlayhead()) { vm.toggleKeyframe() }
                    ToolButton(Icons.Rounded.Speed, if (clip.isImage) "Durée" else "Vitesse") { open(PanelKind.SPEED) }
                    ToolButton(Icons.AutoMirrored.Rounded.VolumeUp, "Volume", enabled = !clip.isImage) { open(PanelKind.VOLUME) }
                    ToolButton(Icons.Rounded.FilterVintage, "Filtres") { open(PanelKind.FILTERS) }
                    ToolButton(Icons.Rounded.Tune, "Réglages") { open(PanelKind.ADJUST) }
                    ToolButton(Icons.Rounded.AutoFixHigh, "Effets") { open(PanelKind.EFFECTS) }
                    ToolButton(Icons.Rounded.Crop, "Recadrer") { open(PanelKind.CROP) }
                    ToolButton(Icons.Rounded.Animation, "Animation") { open(PanelKind.ANIMATION) }
                    ToolButton(Icons.Rounded.AcUnit, "Figer", enabled = !clip.isImage) { vm.freezeFrame() }
                    ToolButton(Icons.Rounded.Audiotrack, "Extraire audio", enabled = !clip.isImage && clip.hasAudio) { vm.extractAudio(clip.id) }
                    ToolButton(Icons.Rounded.SwapHoriz, "Transition") { open(PanelKind.TRANSITION) }
                    ToolButton(Icons.Rounded.Layers, "Fond vert", enabled = !clip.isImage) { open(PanelKind.CHROMA) }
                    ToolButton(Icons.Rounded.PersonRemove, "Retirer fond", enabled = clip.isImage) { open(PanelKind.BG_REMOVE) }
                    ToolButton(Icons.Rounded.GraphicEq, "Débruiter", enabled = !clip.isImage && clip.hasAudio) { open(PanelKind.DENOISE) }
                    ToolButton(Icons.Rounded.AutoAwesome, "Améliorer") { vm.enhance(clip.id) }
                    ToolButton(Icons.Rounded.ViewCarousel, "Scènes", enabled = !clip.isImage) { vm.detectScenes(clip.id) }
                    ToolButton(Icons.Rounded.FindReplace, "Remplacer", onClick = replace)
                    ToolButton(Icons.Rounded.CallMerge, "Fusionner") { vm.mergeWithNext(clip.id) }
                    ToolButton(Icons.Rounded.ContentCopy, "Dupliquer") { vm.duplicateSelected() }
                    ToolButton(Icons.Rounded.Delete, "Supprimer") { vm.deleteSelected() }
                }
            }
            is Selection.TextSel -> ToolRow {
                ToolButton(Icons.Rounded.Close, "Fermer") { vm.select(Selection.None) }
                ToolButton(Icons.Rounded.Edit, "Modifier") { openText(0) }
                ToolButton(Icons.Rounded.Diamond, "Image clé", selected = vm.hasKeyframeAtPlayhead()) { vm.toggleKeyframe() }
                ToolButton(Icons.Rounded.FontDownload, "Police") { openText(1) }
                ToolButton(Icons.Rounded.Palette, "Style") { openText(2) }
                ToolButton(Icons.Rounded.Animation, "Animation") { openText(3) }
                ToolButton(Icons.Rounded.ContentCut, "Diviser") { vm.splitAtPlayhead() }
                ToolButton(Icons.Rounded.ContentCopy, "Dupliquer") { vm.duplicateSelected() }
                ToolButton(Icons.Rounded.Delete, "Supprimer") { vm.deleteSelected() }
            }
            is Selection.StickerSel -> ToolRow {
                ToolButton(Icons.Rounded.Close, "Fermer") { vm.select(Selection.None) }
                ToolButton(Icons.Rounded.Tune, "Réglages") { open(PanelKind.STICKER_EDIT) }
                ToolButton(Icons.Rounded.Diamond, "Image clé", selected = vm.hasKeyframeAtPlayhead()) { vm.toggleKeyframe() }
                ToolButton(Icons.Rounded.AddPhotoAlternate, "Ajouter") { open(PanelKind.STICKERS) }
                ToolButton(Icons.Rounded.ContentCopy, "Dupliquer") { vm.duplicateSelected() }
                ToolButton(Icons.Rounded.Delete, "Supprimer") { vm.deleteSelected() }
            }
            is Selection.AudioSel -> {
                val a = p.audio.firstOrNull { it.id == selection.id }
                ToolRow {
                    ToolButton(Icons.Rounded.Close, "Fermer") { vm.select(Selection.None) }
                    ToolButton(Icons.Rounded.Tune, "Volume / fondus") { open(PanelKind.AUDIO_EDIT) }
                    ToolButton(Icons.Rounded.GraphicEq, "Rythme") { a?.let { vm.detectBeats(it.id) } }
                    ToolButton(Icons.Rounded.ContentCut, "Diviser") { vm.splitAtPlayhead() }
                    ToolButton(Icons.Rounded.ContentCopy, "Dupliquer") { vm.duplicateSelected() }
                    ToolButton(Icons.Rounded.Delete, "Supprimer") { vm.deleteSelected() }
                }
            }
        }
    }
}

@Composable
private fun PanelContent(
    vm: EditorViewModel,
    p: Project,
    selection: Selection,
    kind: PanelKind,
    textTab: Int,
    onOpen: (PanelKind) -> Unit,
    onClose: () -> Unit,
) {
    val clip = (selection as? Selection.ClipSel)?.let { s -> p.clips.firstOrNull { it.id == s.id } }
    val needsClip = kind in setOf(
        PanelKind.SPEED, PanelKind.VOLUME, PanelKind.FILTERS, PanelKind.ADJUST, PanelKind.EFFECTS, PanelKind.CROP,
        PanelKind.ANIMATION, PanelKind.TRANSITION, PanelKind.CHROMA, PanelKind.DENOISE, PanelKind.BG_REMOVE,
    )
    if (needsClip && clip == null) {
        LaunchedEffect(Unit) { onClose() }
        return
    }
    Column {
        when (kind) {
            PanelKind.SPEED -> SpeedPanel(vm, clip!!)
            PanelKind.VOLUME -> VolumePanel(vm, clip!!)
            PanelKind.FILTERS -> FiltersPanel(vm, clip!!)
            PanelKind.ADJUST -> AdjustPanel(vm, clip!!)
            PanelKind.EFFECTS -> EffectsPanel(vm, clip!!)
            PanelKind.CROP -> CropPanel(vm, clip!!)
            PanelKind.ANIMATION -> AnimationPanel(vm, clip!!)
            PanelKind.TRANSITION -> TransitionPanel(vm, clip!!, p.clips.lastOrNull()?.id == clip.id)
            PanelKind.CHROMA -> ChromaPanel(vm, clip!!)
            PanelKind.DENOISE -> DenoisePanel(vm, clip!!)
            PanelKind.BG_REMOVE -> BgRemovePanel(vm, clip!!)
            PanelKind.TEXT -> {
                val t = (selection as? Selection.TextSel)?.let { s -> p.texts.firstOrNull { it.id == s.id } }
                if (t == null) LaunchedEffect(Unit) { onClose() } else TextPanel(vm, t, textTab)
            }
            PanelKind.STICKERS -> StickersPanel(vm)
            PanelKind.STICKER_EDIT -> {
                val s = (selection as? Selection.StickerSel)?.let { sel -> p.stickers.firstOrNull { it.id == sel.id } }
                if (s == null) LaunchedEffect(Unit) { onClose() } else StickerEditPanel(vm, s)
            }
            PanelKind.AUDIO_ADD -> AudioAddPanel(vm, onRecord = { onOpen(PanelKind.RECORD) }, onTts = { onOpen(PanelKind.TTS) })
            PanelKind.AUDIO_EDIT -> {
                val a = (selection as? Selection.AudioSel)?.let { sel -> p.audio.firstOrNull { it.id == sel.id } }
                if (a == null) LaunchedEffect(Unit) { onClose() } else AudioEditPanel(vm, a)
            }
            PanelKind.RECORD -> RecordPanel(vm)
            PanelKind.TTS -> TtsPanel(vm)
            PanelKind.FORMAT -> FormatPanel(vm, p)
            PanelKind.AI -> AiPanel(
                vm, clip ?: p.clipAt(vm.position)?.let { p.clips[it.first] }, p,
                onSubtitles = { onOpen(PanelKind.SUBTITLES) },
                onTts = { onOpen(PanelKind.TTS) },
                onDenoise = {
                    val c = clip ?: p.clipAt(vm.position)?.let { p.clips[it.first] }
                    if (c != null) { vm.select(Selection.ClipSel(c.id)); onOpen(PanelKind.DENOISE) }
                },
                onBgRemove = {
                    val c = clip ?: p.clipAt(vm.position)?.let { p.clips[it.first] }
                    if (c != null) { vm.select(Selection.ClipSel(c.id)); onOpen(PanelKind.BG_REMOVE) }
                },
                onAutoMontage = { onOpen(PanelKind.AUTOMONTAGE) },
                onChroma = {
                    val c = clip ?: p.clipAt(vm.position)?.let { p.clips[it.first] }
                    if (c != null) { vm.select(Selection.ClipSel(c.id)); onOpen(PanelKind.CHROMA) }
                },
            )
            PanelKind.SUBTITLES -> SubtitlesPanel(vm)
            PanelKind.AUTOMONTAGE -> AutoMontagePanel(vm)
            PanelKind.CANVAS -> CanvasPanel(vm, p)
        }
    }
}
