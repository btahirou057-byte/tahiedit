package com.tahiedit.app.ui.home

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.tahiedit.app.data.ThemeMode
import com.tahiedit.app.media.GalleryItem
import com.tahiedit.app.model.MediaKind
import com.tahiedit.app.model.ProjectSummary
import com.tahiedit.app.templates.TemplateCategory
import com.tahiedit.app.templates.Templates
import com.tahiedit.app.templates.VideoTemplate
import com.tahiedit.app.ui.components.ChoiceChip
import com.tahiedit.app.ui.components.GradientButton
import com.tahiedit.app.ui.components.SectionTitle
import com.tahiedit.app.ui.components.formatTime
import com.tahiedit.app.ui.theme.BrandGradient
import com.tahiedit.app.ui.theme.Coral
import com.tahiedit.app.ui.theme.Violet
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class HomeTab(val label: String) { HOME("Accueil"), TEMPLATES("Modèles"), GALLERY("Galerie"), PROJECTS("Projets") }

@Composable
fun HomeScreen(
    vm: HomeViewModel,
    themeMode: ThemeMode,
    darkNow: Boolean,
    onToggleTheme: () -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenAccount: () -> Unit,
    onOpenAutoMontage: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(HomeTab.HOME) }
    val busy by vm.busy.collectAsState()
    val message by vm.message.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    var templateSheet by remember { mutableStateOf<VideoTemplate?>(null) }

    LaunchedEffect(message) {
        message?.let { snackbar.showSnackbar(it); vm.clearMessage() }
    }

    val pickMany = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        if (uris.isNotEmpty()) vm.createProject(uris, null, onOpenProject)
    }
    val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.createProject(listOf(uri), null, onOpenProject)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                HomeTab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = {
                            Icon(
                                when (t) {
                                    HomeTab.HOME -> Icons.Rounded.Home
                                    HomeTab.TEMPLATES -> Icons.Rounded.Dashboard
                                    HomeTab.GALLERY -> Icons.Rounded.PhotoLibrary
                                    HomeTab.PROJECTS -> Icons.Rounded.VideoLibrary
                                }, t.label,
                            )
                        },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad).background(MaterialTheme.colorScheme.background)) {
            when (tab) {
                HomeTab.HOME -> HomeTabContent(
                    vm, darkNow, onToggleTheme, onOpenAccount, onOpenProject,
                    onNewProject = { pickMany.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                    onEmptyProject = { vm.createProject(emptyList(), null, onOpenProject) },
                    onEditVideo = { pickVideo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                    onAutoMontage = onOpenAutoMontage,
                    onTemplates = { tab = HomeTab.TEMPLATES },
                    onProjects = { tab = HomeTab.PROJECTS },
                    onTemplate = { templateSheet = it },
                )
                HomeTab.TEMPLATES -> TemplatesTab { templateSheet = it }
                HomeTab.GALLERY -> GalleryTab(vm) { uris -> vm.createProject(uris, null, onOpenProject) }
                HomeTab.PROJECTS -> ProjectsTab(vm, onOpenProject)
            }
        }
    }

    templateSheet?.let { t ->
        TemplateSheet(t, onDismiss = { templateSheet = null }) { uris ->
            templateSheet = null
            vm.createFromTemplate(t, uris, onOpenProject)
        }
    }

    busy?.let { BusyDialog(it.title, it.progress, it.detail, onCancel = { vm.cancelBusy() }) }
}

@Composable
fun BusyDialog(title: String, progress: Float?, detail: String, onCancel: (() -> Unit)?) {
    AlertDialog(
        onDismissRequest = {},
        confirmButton = {},
        dismissButton = { if (onCancel != null && progress != null) TextButton(onClick = onCancel) { Text("Annuler") } },
        title = { Text(title) },
        text = {
            Column {
                if (progress != null) {
                    androidx.compose.material3.LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("${(progress * 100).toInt()} %  $detail", style = MaterialTheme.typography.bodySmall)
                } else {
                    androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
    )
}

@Composable
private fun HomeTabContent(
    vm: HomeViewModel,
    darkNow: Boolean,
    onToggleTheme: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenProject: (String) -> Unit,
    onNewProject: () -> Unit,
    onEmptyProject: () -> Unit,
    onEditVideo: () -> Unit,
    onAutoMontage: () -> Unit,
    onTemplates: () -> Unit,
    onProjects: () -> Unit,
    onTemplate: (VideoTemplate) -> Unit,
) {
    val projects by vm.summaries.collectAsState()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(BrandGradient), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.PlayArrow, null, tint = Color.White)
            }
            Spacer(Modifier.width(10.dp))
            Text(
                "TahiEdit",
                style = TextStyle(brush = BrandGradient, fontSize = 26.sp, fontWeight = FontWeight.Black),
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onToggleTheme) {
                Icon(if (darkNow) Icons.Rounded.LightMode else Icons.Rounded.DarkMode, "Thème")
            }
            IconButton(onClick = onOpenAccount) { Icon(Icons.Rounded.AccountCircle, "Compte") }
        }

        // Hero: new project.
        Box(
            Modifier.padding(16.dp).fillMaxWidth().height(150.dp).clip(RoundedCornerShape(24.dp))
                .background(Brush.linearGradient(listOf(Violet, Coral, Color(0xFFFFB25B))))
                .clickable(onClick = onNewProject),
        ) {
            Column(Modifier.align(Alignment.CenterStart).padding(20.dp)) {
                Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Add, null, tint = Color.White, modifier = Modifier.size(30.dp))
                }
                Spacer(Modifier.height(10.dp))
                Text("Nouveau projet", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                Text("Vidéos et photos de votre téléphone", color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium)
            }
            TextButton(onClick = onEmptyProject, modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)) {
                Text("Projet vide", color = Color.White)
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickAction(Icons.Rounded.Videocam, "Modifier une vidéo", Modifier.weight(1f), onEditVideo)
            QuickAction(Icons.Rounded.AutoAwesome, "Montage IA", Modifier.weight(1f), onAutoMontage)
            QuickAction(Icons.Rounded.Dashboard, "Modèles", Modifier.weight(1f), onTemplates)
        }

        Spacer(Modifier.height(12.dp))
        SectionTitle("Projets récents", action = if (projects.isNotEmpty()) "Tout voir" else null, onAction = onProjects)
        if (projects.isEmpty()) {
            Text(
                "Vos montages apparaîtront ici. Ils sont enregistrés automatiquement et vous pouvez les reprendre à tout moment.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        } else {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(projects.take(12), key = { it.id }) { p ->
                    ProjectCard(p, vm, Modifier.width(140.dp), onOpenProject)
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        SectionTitle("Modèles populaires", action = "Tout voir", onAction = onTemplates)
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(Templates.all, key = { it.id }) { t -> TemplateCard(t, Modifier.width(130.dp)) { onTemplate(t) } }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun QuickAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectCard(p: ProjectSummary, vm: HomeViewModel, modifier: Modifier, onOpen: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    Column(modifier) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.8f).clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .combinedClickable(onClick = { onOpen(p.id) }, onLongClick = { menu = true }),
        ) {
            if (p.thumbnailPath != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current).data(java.io.File(p.thumbnailPath))
                        .memoryCacheKey(p.thumbnailPath + p.updatedAt).diskCacheKey(p.thumbnailPath + p.updatedAt).build(),
                    contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(Icons.Rounded.MovieCreation, null, modifier = Modifier.align(Alignment.Center).size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                formatTime(p.durationMs), color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 5.dp, vertical = 2.dp),
            )
            Box(Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.MoreVert, "Options", tint = Color.White)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Ouvrir") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) }, onClick = { menu = false; onOpen(p.id) })
                    DropdownMenuItem(text = { Text("Renommer") }, leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, null) }, onClick = { menu = false; renaming = true })
                    DropdownMenuItem(text = { Text("Dupliquer") }, leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) }, onClick = { menu = false; vm.duplicate(p.id) })
                    DropdownMenuItem(text = { Text("Supprimer") }, leadingIcon = { Icon(Icons.Rounded.Delete, null) }, onClick = { menu = false; confirmDelete = true })
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            "${p.aspect.label} · ${p.clipCount} clip${if (p.clipCount > 1) "s" else ""} · " +
                SimpleDateFormat("d MMM", Locale.FRANCE).format(Date(p.updatedAt)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
        )
    }
    if (renaming) {
        var name by remember { mutableStateOf(p.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Renommer le projet") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { vm.rename(p.id, name); renaming = false }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Annuler") } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Supprimer « ${p.name} » ?") },
            text = { Text("Le projet sera supprimé. Vos vidéos et photos d'origine ne sont pas touchées.") },
            confirmButton = { TextButton(onClick = { vm.delete(p.id); confirmDelete = false }) { Text("Supprimer", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Annuler") } },
        )
    }
}

@Composable
fun TemplateCard(t: VideoTemplate, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(0.72f).clip(RoundedCornerShape(16.dp))
                .background(Brush.linearGradient(listOf(Color(t.colors.first), Color(t.colors.second)))),
        ) {
            Text(t.category.emoji, fontSize = 30.sp, modifier = Modifier.align(Alignment.Center))
            Text(
                t.aspect.label, color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.35f)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
            Text(
                "${t.mediaCount} médias · ${formatTime(t.durationMs)}", color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(t.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(t.category.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TemplatesTab(onTemplate: (VideoTemplate) -> Unit) {
    var cat by rememberSaveable { mutableStateOf<TemplateCategory?>(null) }
    val list = Templates.all.filter { cat == null || it.category == cat }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text("Modèles vidéo", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                LazyRow {
                    item { ChoiceChip("Tous", cat == null) { cat = null } }
                    items(TemplateCategory.entries) { c -> ChoiceChip("${c.emoji} ${c.label}", cat == c) { cat = c } }
                }
            }
        }
        items(list, key = { it.id }) { t -> TemplateCard(t) { onTemplate(t) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateSheet(t: VideoTemplate, onDismiss: () -> Unit, onPicked: (List<Uri>) -> Unit) {
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(t.mediaCount.coerceAtLeast(2))) { uris ->
        if (uris.isNotEmpty()) onPicked(uris)
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(64.dp).clip(RoundedCornerShape(16.dp))
                        .background(Brush.linearGradient(listOf(Color(t.colors.first), Color(t.colors.second)))),
                    contentAlignment = Alignment.Center,
                ) { Text(t.category.emoji, fontSize = 28.sp) }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(t.name, style = MaterialTheme.typography.titleLarge)
                    Text("${t.category.label} · ${t.aspect.label} · ${formatTime(t.durationMs)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(t.description, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                "Choisissez jusqu'à ${t.mediaCount} vidéos ou photos : elles seront placées dans les ${t.mediaCount} plans du modèle " +
                    "avec ses transitions, son style${if (t.musicLoopId != null) ", sa musique" else ""} et ses textes, que vous pourrez ensuite modifier.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            GradientButton("Choisir mes médias", Modifier.fillMaxWidth(), Icons.Rounded.PhotoLibrary) {
                pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            }
        }
    }
}

@Composable
private fun GalleryTab(vm: HomeViewModel, onCreate: (List<Uri>) -> Unit) {
    val context = LocalContext.current
    val perms = remember {
        when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES)
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }
    fun hasAccess() = perms.any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    var granted by remember { mutableStateOf(hasAccess()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasAccess()
        if (granted) vm.loadGallery()
    }
    LaunchedEffect(granted) { if (granted) vm.loadGallery() }
    val items by vm.gallery.collectAsState()
    val selected = remember { mutableStateListOf<Uri>() }

    Box(Modifier.fillMaxSize().statusBarsPadding()) {
        if (!granted) {
            Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(12.dp))
                Text("Accédez à vos vidéos et photos", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    "TahiEdit lit vos médias directement sur le téléphone pour les monter. Rien n'est envoyé sur internet.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(16.dp))
                Button(onClick = { launcher.launch(perms) }) { Text("Autoriser l'accès") }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(110.dp),
                contentPadding = PaddingValues(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 90.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Galerie du téléphone", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                        if (Build.VERSION.SDK_INT >= 34) TextButton(onClick = { launcher.launch(perms) }) { Text("Plus de médias") }
                    }
                }
                if (items.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text("Aucun média trouvé.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(items, key = { it.uri.toString() }) { item ->
                    GalleryCell(item, selected.indexOf(item.uri)) {
                        if (item.uri in selected) selected.remove(item.uri) else selected.add(item.uri)
                    }
                }
            }
            if (selected.isNotEmpty()) {
                GradientButton(
                    "Créer un projet (${selected.size})", Modifier.align(Alignment.BottomCenter).padding(16.dp),
                    Icons.Rounded.MovieCreation,
                ) {
                    onCreate(selected.toList()); selected.clear()
                }
            }
        }
    }
}

@Composable
private fun GalleryCell(item: GalleryItem, order: Int, onClick: () -> Unit) {
    Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(4.dp)).clickable(onClick = onClick)) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(item.uri).size(256).apply {
                if (item.kind == MediaKind.VIDEO) videoFrameMillis(500)
            }.build(),
            contentDescription = item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        )
        if (item.kind == MediaKind.VIDEO) {
            Text(
                formatTime(item.durationMs), color = Color.White, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
            )
        }
        if (order >= 0) {
            Box(Modifier.fillMaxSize().border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp)))
            Box(
                Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) { Text("${order + 1}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
        } else {
            Icon(Icons.Rounded.CheckCircle, null, tint = Color.White.copy(alpha = 0.0f), modifier = Modifier.align(Alignment.TopEnd))
        }
    }
}

@Composable
private fun ProjectsTab(vm: HomeViewModel, onOpen: (String) -> Unit) {
    val projects by vm.summaries.collectAsState()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text("Mes projets (${projects.size})", style = MaterialTheme.typography.headlineSmall)
        }
        if (projects.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Aucun projet pour l'instant.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(projects, key = { it.id }) { p -> ProjectCard(p, vm, Modifier, onOpen) }
    }
}
