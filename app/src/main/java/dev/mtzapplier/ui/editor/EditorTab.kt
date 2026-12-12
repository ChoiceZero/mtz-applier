package dev.mtzapplier.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mtzapplier.editor.EditorRoute
import dev.mtzapplier.editor.EditorViewModel

/** The editor tab: the theme library and every editor screen, with its own back stack. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditorTab(vm: EditorViewModel) {
    val pickers = rememberPickers()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val depth = vm.routes.size
    BackHandler(enabled = depth > 1) { vm.back() }
    CompositionLocalProvider(LocalEditor provides vm, LocalPickers provides pickers) {
        Box(Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = vm.route to depth,
                transitionSpec = {
                    val forward = targetState.second >= initialState.second
                    val dir = if (forward) 1 else -1
                    (slideInHorizontally { it / 4 * dir } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 * dir } + fadeOut())
                },
                contentKey = { it.first.toString() + it.second },
                label = "editor",
            ) { (route, _) -> Screen(route) }

            if (busy != null) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)), contentAlignment = Alignment.Center) {
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Row(Modifier.padding(horizontal = 24.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                            LoadingIndicator(Modifier.size(40.dp))
                            Text(busy.orEmpty(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Screen(route: EditorRoute) {
    when (route) {
        EditorRoute.Library -> LibraryScreen()
        EditorRoute.Project -> ProjectScreen()
        EditorRoute.Details -> DetailsScreen()
        is EditorRoute.Section -> dev.mtzapplier.editor.Catalog.sections[route.key]?.let { SectionScreen(it) }
        EditorRoute.LockScreen -> LockScreenEditor()
        EditorRoute.Aod -> AodEditor()
        EditorRoute.ClockWidget -> ClockWidgetEditor()
        EditorRoute.Icons -> IconsScreen()
        EditorRoute.IconApps -> IconAppsScreen()
        EditorRoute.Colors -> ColorsScreen()
        EditorRoute.Presets -> PresetsScreen()
        EditorRoute.Fonts -> FontsScreen()
        EditorRoute.Advanced -> FilesScreen("")
        is EditorRoute.Files -> FilesScreen(route.dir)
        is EditorRoute.TextFile -> TextFileScreen(route.path)
        EditorRoute.Keys -> KeysScreen()
        EditorRoute.Catalogue -> CatalogueScreen()
        is EditorRoute.NinePatchFile -> NinePatchScreen(route.path)
        is EditorRoute.MamlFile -> MamlEditor(route.path)
        EditorRoute.Checker -> CheckerScreen()
        EditorRoute.Previews -> PreviewsScreen()
        EditorRoute.Combine -> CombineScreen()
        EditorRoute.Convert -> ConvertScreen()
        is EditorRoute.Compare -> CompareScreen(route.a, route.b)
    }
}
