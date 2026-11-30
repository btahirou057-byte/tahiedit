package com.tahiedit.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tahiedit.app.data.ThemeMode
import com.tahiedit.app.ui.account.AccountScreen
import com.tahiedit.app.ui.editor.EditorScreen
import com.tahiedit.app.ui.home.AutoMontageScreen
import com.tahiedit.app.ui.home.HomeScreen
import com.tahiedit.app.ui.home.HomeViewModel
import com.tahiedit.app.ui.theme.TahiTheme
import com.tahiedit.app.ui.theme.isDark
import kotlinx.coroutines.flow.MutableStateFlow

sealed interface Screen {
    data object Home : Screen
    data class Editor(val projectId: String) : Screen
    data object Account : Screen
    data object AutoMontage : Screen
}

class MainActivity : ComponentActivity() {

    /** Media shared to TahiEdit from the gallery ("Modifier avec…"). */
    private val incoming = MutableStateFlow<List<Uri>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        val settings = app.settings
        setContent {
            val mode by settings.theme.collectAsState()
            TahiTheme(mode) {
                val dark = isDark(mode)
                App(
                    themeMode = mode,
                    darkNow = dark,
                    onTheme = settings::setTheme,
                    incoming = incoming,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(
                if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            )
            Intent.ACTION_SEND_MULTIPLE -> (
                if (Build.VERSION.SDK_INT >= 33) intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                ).orEmpty()
            else -> emptyList()
        }
        if (uris.isNotEmpty()) incoming.value = uris
    }
}

@Composable
private fun App(
    themeMode: ThemeMode,
    darkNow: Boolean,
    onTheme: (ThemeMode) -> Unit,
    incoming: MutableStateFlow<List<Uri>>,
) {
    val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
    val homeVm: HomeViewModel = viewModel()
    val shared by incoming.collectAsState()

    fun push(s: Screen) { stack.add(s) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun openProject(id: String) {
        // Replace the auto-montage screen if we came from it.
        if (stack.lastOrNull() == Screen.AutoMontage) stack.removeAt(stack.lastIndex)
        push(Screen.Editor(id))
    }

    LaunchedEffect(shared) {
        if (shared.isNotEmpty()) {
            val uris = shared
            incoming.value = emptyList()
            homeVm.createProject(uris, null) { id -> openProject(id) }
        }
    }

    BackHandler(enabled = stack.size > 1 && stack.last() !is Screen.Editor) { pop() }

    AnimatedContent(stack.last(), label = "screen", transitionSpec = { fadeIn() togetherWith fadeOut() }) { screen ->
        when (screen) {
            Screen.Home -> HomeScreen(
                vm = homeVm,
                themeMode = themeMode,
                darkNow = darkNow,
                onToggleTheme = { onTheme(if (darkNow) ThemeMode.LIGHT else ThemeMode.DARK) },
                onOpenProject = ::openProject,
                onOpenAccount = { push(Screen.Account) },
                onOpenAutoMontage = { push(Screen.AutoMontage) },
            )
            is Screen.Editor -> {
                // Each opened project gets its own ViewModel (player, undo history), released on exit.
                val owner = remember(screen.projectId) {
                    object : ViewModelStoreOwner {
                        override val viewModelStore = ViewModelStore()
                    }
                }
                DisposableEffect(owner) { onDispose { owner.viewModelStore.clear() } }
                CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                    EditorScreen(screen.projectId) {
                        pop()
                        homeVm.refresh()
                    }
                }
            }
            Screen.Account -> AccountScreen(themeMode, onTheme) { pop() }
            Screen.AutoMontage -> AutoMontageScreen(homeVm, onBack = { pop() }, onOpenProject = ::openProject)
        }
    }
}
