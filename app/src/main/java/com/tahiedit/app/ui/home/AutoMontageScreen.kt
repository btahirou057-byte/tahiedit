package com.tahiedit.app.ui.home

import android.net.Uri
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.tahiedit.app.ai.AutoMontage
import com.tahiedit.app.media.MediaProbe
import com.tahiedit.app.media.SoundLibrary
import com.tahiedit.app.model.AspectRatio
import com.tahiedit.app.ui.components.ChoiceChip
import com.tahiedit.app.ui.components.GradientButton

@Composable
fun AutoMontageScreen(vm: HomeViewModel, onBack: () -> Unit, onOpenProject: (String) -> Unit) {
    val context = LocalContext.current
    val media = remember { mutableStateListOf<Uri>() }
    var style by remember { mutableStateOf(AutoMontage.Style.DYNAMIC) }
    var target by remember { mutableStateOf(30_000L) }
    var aspect by remember { mutableStateOf(AspectRatio.R9_16) }
    var loop by remember { mutableStateOf<SoundLibrary.Sound?>(SoundLibrary.loops.first()) }
    var musicUri by remember { mutableStateOf<Uri?>(null) }
    var title by remember { mutableStateOf("") }
    val busy by vm.busy.collectAsState()

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        uris.forEach { if (it !in media) media.add(it) }
    }
    val pickMusic = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { musicUri = uri; loop = null }
    }

    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Retour") }
            Text("Montage automatique IA", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            "L'IA analyse vos vidéos (changements de scène, mouvement), garde les meilleurs moments, coupe sur le rythme de la musique et ajoute transitions et style.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(16.dp))
        Label("1. Vos médias (${media.size})")
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .clickable { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.PhotoLibrary, "Ajouter", tint = MaterialTheme.colorScheme.primary) }
            media.forEach { u ->
                AsyncImage(
                    model = ImageRequest.Builder(context).data(u).size(200).videoFrameMillis(500).build(),
                    contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).clickable { media.remove(u) },
                )
            }
        }
        if (media.isNotEmpty()) Text("Touchez un média pour le retirer.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)

        Label("2. Style")
        AutoMontage.Style.entries.forEach { s ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (style == s) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable { style = s }.padding(14.dp),
            ) {
                Column {
                    Text(s.label, style = MaterialTheme.typography.titleSmall)
                    Text(s.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Label("3. Durée et format")
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            listOf(15_000L to "15 s", 30_000L to "30 s", 60_000L to "1 min", 120_000L to "2 min").forEach { (v, l) ->
                ChoiceChip(l, target == v) { target = v }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            AspectRatio.entries.forEach { a -> ChoiceChip("${a.label} · ${a.hint.substringBefore(',')}", aspect == a) { aspect = a } }
        }
        Label("4. Musique")
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            ChoiceChip("Aucune", loop == null && musicUri == null) { loop = null; musicUri = null }
            SoundLibrary.loops.forEach { s -> ChoiceChip("${s.emoji} ${s.name}", loop == s) { loop = s; musicUri = null } }
        }
        Row(
            Modifier.padding(16.dp, 8.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable { pickMusic.launch(arrayOf("audio/*")) }.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.LibraryMusic, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(musicUri?.let { "🎵 " + MediaProbe.displayName(context, it) } ?: "Choisir une musique du téléphone")
        }
        Label("5. Titre (facultatif)")
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true, placeholder = { Text("Ex. : Vacances 2026") })
        Spacer(Modifier.height(20.dp))
        GradientButton(
            "Créer le montage", Modifier.fillMaxWidth().padding(horizontal = 16.dp), Icons.Rounded.AutoAwesome,
            enabled = media.isNotEmpty() && busy == null,
        ) {
            vm.autoMontage(media.toList(), style, target, aspect, musicUri, loop, title, onOpenProject)
        }
        Spacer(Modifier.height(32.dp))
    }
    }
    busy?.let { BusyDialog(it.title, it.progress, it.detail, onCancel = { vm.cancelBusy() }) }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp))
}
