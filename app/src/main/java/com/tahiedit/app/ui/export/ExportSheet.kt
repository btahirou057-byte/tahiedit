package com.tahiedit.app.ui.export

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.tahiedit.app.engine.ExportManager
import com.tahiedit.app.engine.ExportState
import com.tahiedit.app.model.Project
import com.tahiedit.app.ui.components.ChoiceChip
import com.tahiedit.app.ui.components.GradientButton
import com.tahiedit.app.ui.components.formatSize
import com.tahiedit.app.ui.components.formatTime
import com.tahiedit.app.ui.editor.EditorViewModel
import java.io.File

private data class ShareTarget(val name: String, val pkg: String, val emoji: String, val color: Long)

private val targets = listOf(
    ShareTarget("TikTok", "com.zhiliaoapp.musically", "🎵", 0xFF111111),
    ShareTarget("TikTok", "com.ss.android.ugc.trill", "🎵", 0xFF111111),
    ShareTarget("Instagram", "com.instagram.android", "📸", 0xFFE1306C),
    ShareTarget("YouTube", "com.google.android.youtube", "▶️", 0xFFFF0000),
    ShareTarget("Facebook", "com.facebook.katana", "👍", 0xFF1877F2),
    ShareTarget("WhatsApp", "com.whatsapp", "💬", 0xFF25D366),
    ShareTarget("Snapchat", "com.snapchat.android", "👻", 0xFFFFC300),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportSheet(vm: EditorViewModel, project: Project, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val state by vm.exporter.state.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { if (state !is ExportState.Running) { if (state !is ExportState.Idle) vm.exporter.reset(); onDismiss() } },
        sheetState = sheet,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            when (val s = state) {
                ExportState.Idle -> Settings(vm, project)
                is ExportState.Running -> {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(progress = { s.progress }, modifier = Modifier.size(120.dp), strokeWidth = 8.dp)
                            Text("${(s.progress * 100).toInt()} %", style = MaterialTheme.typography.headlineSmall)
                        }
                        Spacer(Modifier.height(16.dp))
                        Text("Exportation en cours", style = MaterialTheme.typography.titleLarge)
                        Text(s.stage, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Gardez l'application ouverte jusqu'à la fin.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        OutlinedButton(onClick = { vm.exporter.cancel() }) { Text("Annuler") }
                    }
                }
                is ExportState.Done -> Done(context, s, onClose = { vm.exporter.reset(); onDismiss() })
                is ExportState.Failed -> {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(56.dp))
                        Text("L'exportation a échoué", style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(6.dp))
                        Text(s.message, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = { vm.exporter.reset() }) { Text("Modifier les réglages") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Settings(vm: EditorViewModel, project: Project) {
    val s = project.export
    val can4k = remember { ExportManager.supports4k() }
    val (w, h) = project.aspect.sizeFor(if (s.resolution >= 2160 && !can4k) 1080 else s.resolution)
    val can60 = remember(w, h) { ExportManager.supportsFps(w, h, 60) }
    Text("Exporter la vidéo", style = MaterialTheme.typography.titleLarge)
    Text(
        "MP4 (H.264 + AAC) · ${project.aspect.label} · ${formatTime(project.durationMs)}",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(16.dp))
    Text("Résolution", style = MaterialTheme.typography.titleSmall)
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        listOf(480 to "480p", 720 to "720p", 1080 to "1080p", 2160 to "4K").forEach { (r, l) ->
            val enabled = r < 2160 || can4k
            ChoiceChip(if (enabled) l else "$l (non pris en charge)", s.resolution == r) {
                if (enabled) vm.setExportSettings(s.copy(resolution = r))
            }
        }
    }
    Text("Images par seconde", style = MaterialTheme.typography.titleSmall)
    Row(Modifier.padding(vertical = 6.dp)) {
        listOf(24, 30, 60).forEach { f ->
            val enabled = f < 60 || can60
            ChoiceChip(if (enabled) "$f i/s" else "60 i/s (non pris en charge)", s.fps == f) { if (enabled) vm.setExportSettings(s.copy(fps = f)) }
        }
    }
    if (s.fps == 60) {
        Text("60 i/s conserve la fluidité des vidéos filmées en 60 i/s (une vidéo à 30 i/s reste à 30 images réelles).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text("Qualité", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
    Row(Modifier.padding(vertical = 6.dp)) {
        listOf(0 to "Économique", 1 to "Recommandée", 2 to "Haute").forEach { (q, l) -> ChoiceChip(l, s.quality == q) { vm.setExportSettings(s.copy(quality = q)) } }
    }
    val bitrate = ExportManager.bitrateFor(minOf(w, h), s.fps, s.quality) + 192_000
    val estimate = bitrate.toLong() * project.durationMs / 8000
    Text(
        "Sortie : ${w}×${h} · ~${bitrate / 1_000_000} Mb/s · taille estimée ${formatSize(estimate)}",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(20.dp))
    GradientButton("Exporter et enregistrer dans la galerie", Modifier.fillMaxWidth(), Icons.Rounded.FileUpload, enabled = project.clips.isNotEmpty()) {
        vm.startExport()
    }
}

@Composable
private fun Done(context: Context, s: ExportState.Done, onClose: () -> Unit) {
    val shareUri = remember(s.file) {
        runCatching { FileProvider.getUriForFile(context, context.packageName + ".files", s.file) }.getOrElse { s.galleryUri }
    }
    val installed = remember {
        targets.filter { t -> context.packageManager.getLaunchIntentForPackage(t.pkg) != null }.distinctBy { it.name }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF34D399), modifier = Modifier.size(64.dp))
        Text("Vidéo enregistrée !", style = MaterialTheme.typography.titleLarge)
        Text(
            "Galerie > Movies/TahiEdit · ${formatSize(s.sizeBytes)} · ${formatTime(s.durationMs)}",
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(16.dp))
        if (installed.isNotEmpty()) {
            Text("Partager sur", style = MaterialTheme.typography.titleSmall, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                installed.forEach { t ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { share(context, shareUri, t.pkg) }) {
                        Box(Modifier.size(52.dp).clip(CircleShape).background(Color(t.color)), contentAlignment = Alignment.Center) { Text(t.emoji, fontSize = 22.sp) }
                        Text(t.name, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { open(context, shareUri) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.PlayCircle, null); Spacer(Modifier.width(6.dp)); Text("Lire")
            }
            OutlinedButton(onClick = { share(context, shareUri, null) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Share, null); Spacer(Modifier.width(6.dp)); Text("Partager")
            }
        }
        TextButton(onClick = onClose) { Text("Terminé") }
    }
}

private fun share(context: Context, uri: Uri, pkg: String?) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "video/mp4"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (pkg != null) setPackage(pkg)
    }
    try {
        context.startActivity(if (pkg != null) send else Intent.createChooser(send, "Partager la vidéo").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (e: ActivityNotFoundException) {
        context.startActivity(Intent.createChooser(send.setPackage(null), "Partager la vidéo"))
    }
}

private fun open(context: Context, uri: Uri) {
    val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { context.startActivity(i) }
}

@Suppress("unused")
private fun File.sizeLabel() = formatSize(length())
