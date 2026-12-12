package dev.mtzapplier

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import dev.mtzapplier.convert.ConvertEvent
import dev.mtzapplier.convert.ConvertViewModel
import dev.mtzapplier.editor.EditorEvent
import dev.mtzapplier.editor.EditorRoute
import dev.mtzapplier.editor.EditorViewModel
import dev.mtzapplier.ui.AboutScreen
import dev.mtzapplier.ui.AppTheme
import dev.mtzapplier.ui.LocalNavBarSpace
import dev.mtzapplier.ui.MainScreen
import dev.mtzapplier.ui.NavBarSpace
import dev.mtzapplier.ui.NavTab
import dev.mtzapplier.ui.PillNavBar
import dev.mtzapplier.ui.convert.ConvertScreen
import dev.mtzapplier.ui.editor.EditorTab

private val TABS = listOf(
    NavTab("Apply", Icons.Outlined.Palette, Icons.Rounded.Palette),
    NavTab("Editor", Icons.Outlined.Edit, Icons.Rounded.Edit),
    NavTab("Convert", Icons.Outlined.SwapHoriz, Icons.Rounded.SwapHoriz),
)

private const val APPLY_TAB = 0
private const val EDITOR_TAB = 1

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()
    private val editor: EditorViewModel by viewModels()
    private val converter: ConvertViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            AppTheme {
                var about by rememberSaveable { mutableStateOf(false) }
                var tab by rememberSaveable { mutableIntStateOf(0) }
                val snackbar = remember { SnackbarHostState() }
                LaunchedEffect(Unit) {
                    editor.messages.collect { m ->
                        snackbar.currentSnackbarData?.dismiss()
                        val result = snackbar.showSnackbar(m.text, actionLabel = if (m.undoable) "Undo" else null, duration = SnackbarDuration.Short)
                        if (result == SnackbarResult.ActionPerformed) editor.undo()
                    }
                }
                LaunchedEffect(Unit) {
                    converter.messages.collect { m ->
                        snackbar.currentSnackbarData?.dismiss()
                        snackbar.showSnackbar(m, duration = SnackbarDuration.Long)
                    }
                }
                LaunchedEffect(Unit) {
                    converter.events.collect { e ->
                        when (e) {
                            is ConvertEvent.Launch -> open(e.intent)
                            is ConvertEvent.Apply -> {
                                askForNotifications()
                                model.openAndApply(Uri.fromFile(e.file))
                                tab = APPLY_TAB
                            }
                            is ConvertEvent.Edit -> {
                                editor.importFile(e.file)
                                tab = EDITOR_TAB
                            }
                        }
                    }
                }
                LaunchedEffect(Unit) {
                    editor.events.collect { e ->
                        when (e) {
                            is EditorEvent.Launch -> open(e.intent)
                            is EditorEvent.Apply -> {
                                askForNotifications()
                                model.openAndApply(Uri.fromFile(e.file))
                                tab = APPLY_TAB
                            }
                        }
                    }
                }
                BackHandler(enabled = about) { about = false }
                BackHandler(enabled = !about && tab == EDITOR_TAB && editor.routes.size <= 1) { tab = APPLY_TAB }
                BackHandler(enabled = !about && tab > EDITOR_TAB) { tab = APPLY_TAB }
                val showNav = !about && (tab != EDITOR_TAB || editor.route == EditorRoute.Library)
                Box(Modifier.fillMaxSize()) {
                    AnimatedContent(
                        targetState = about,
                        transitionSpec = {
                            val direction = if (targetState) 1 else -1
                            (slideInHorizontally { it / 4 * direction } + fadeIn()) togetherWith
                                (slideOutHorizontally { -it / 4 * direction } + fadeOut())
                        },
                        label = "screen",
                    ) { showAbout ->
                        if (showAbout) {
                            AboutScreen(onBack = { about = false }, onOpenIntent = ::open)
                        } else {
                            CompositionLocalProvider(LocalNavBarSpace provides if (showNav) NavBarSpace else 0.dp) {
                                AnimatedContent(targetState = tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tab") { t ->
                                    if (t == APPLY_TAB) {
                                        MainScreen(
                                            model = model,
                                            // Applying turns Keep theme on too, and both need its notification shown.
                                            onApply = { method ->
                                                askForNotifications()
                                                model.apply(method)
                                            },
                                            onKeeper = { on ->
                                                if (on) askForNotifications()
                                                model.setKeeper(on)
                                            },
                                            onOpenIntent = ::open,
                                            onAbout = { about = true },
                                            onEdit = {
                                                editor.importApplied()
                                                tab = EDITOR_TAB
                                            },
                                        )
                                    } else if (t == EDITOR_TAB) {
                                        EditorTab(editor)
                                    } else {
                                        ConvertScreen(converter)
                                    }
                                }
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible = showNav,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        PillNavBar(
                            tabs = TABS,
                            selected = tab,
                            onSelect = { tab = it },
                            modifier = Modifier.navigationBarsPadding().padding(bottom = 16.dp),
                        )
                    }
                    SnackbarHost(
                        snackbar,
                        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                            .padding(bottom = if (showNav) NavBarSpace else 16.dp),
                    )
                }
            }
        }
    }

    /** Opens a settings page or link; a phone without an app for it just does nothing. */
    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
    }

    /** Keep theme's notification is hidden on Android 13+ until the user allows notifications. */
    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
    }

    /** A theme opened with this app from a file manager, or shared to it. */
    private fun handle(intent: Intent?) {
        val uri: Uri? = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
        if (uri != null) model.open(uri)
    }
}
