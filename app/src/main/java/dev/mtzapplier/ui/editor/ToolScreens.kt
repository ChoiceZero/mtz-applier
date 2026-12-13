package dev.mtzapplier.ui.editor

import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mtzapplier.editor.ThemeParts
import dev.mtzapplier.editor.Catalog
import dev.mtzapplier.editor.CheckIssue
import dev.mtzapplier.editor.EditorRoute
import dev.mtzapplier.editor.Previews
import dev.mtzapplier.editor.ProjectSummary
import dev.mtzapplier.editor.ThemeChecker
import dev.mtzapplier.editor.ThemeDescription
import dev.mtzapplier.editor.ThemeTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Checks the theme against the theme rules and links each finding to where it can be fixed. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CheckerScreen() {
    val vm = LocalEditor.current
    val issues by rememberRead { ThemeChecker.check(it) }
    EditorScreen("Theme checker", "Rules the Themes app and its store apply") {
        val list = issues
        if (list == null) {
            item { LoadingIndicator() }
            return@EditorScreen
        }
        val errors = list.count { it.level == CheckIssue.Level.Error }
        item {
            EditorCard(color = if (errors > 0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (errors > 0) Icons.Rounded.Error else Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(32.dp))
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(if (errors > 0) "$errors to fix before export" else "Ready to export", style = MaterialTheme.typography.titleLarge)
                        Text("${plural(list.count { it.level == CheckIssue.Level.Warning }, "warning")} · ${plural(list.count { it.level == CheckIssue.Level.Tip }, "tip")}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
        for (level in CheckIssue.Level.entries) {
            val group = list.filter { it.level == level }
            if (group.isEmpty()) continue
            item(key = level.name) {
                Group(when (level) { CheckIssue.Level.Error -> "Errors"; CheckIssue.Level.Warning -> "Warnings"; CheckIssue.Level.Tip -> "Tips" }) {
                    group.forEachIndexed { i, issue ->
                        SettingRow(
                            i, group.size, issue.title, issue.detail,
                            leading = {
                                Icon(
                                    when (level) { CheckIssue.Level.Error -> Icons.Rounded.Error; CheckIssue.Level.Warning -> Icons.Rounded.Warning; CheckIssue.Level.Tip -> Icons.Rounded.Lightbulb },
                                    contentDescription = null,
                                    tint = if (level == CheckIssue.Level.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            trailing = null,
                            onClick = fixFor(issue)?.let { route -> { vm.navigate(route) } },
                        )
                    }
                }
            }
        }
    }
}

private fun fixFor(issue: CheckIssue): EditorRoute? {
    val path = issue.path
    return when {
        path == ThemeDescription.FILE -> EditorRoute.Details
        issue.title == "No preview images" -> EditorRoute.Previews
        issue.title.startsWith("Font name") -> EditorRoute.Convert
        issue.title == "No icon mask" -> EditorRoute.Icons
        issue.title == "No home wallpaper" -> EditorRoute.Section("wallpaper")
        path == null -> null
        path.endsWith(".xml") && path.endsWith("manifest.xml") -> EditorRoute.MamlFile(path)
        path.endsWith(".xml") -> EditorRoute.TextFile(path)
        path.endsWith(".9.png") -> EditorRoute.NinePatchFile(path)
        else -> EditorRoute.Files(path.substringBeforeLast('/', ""))
    }
}

/** Makes the store preview pictures from the current edits. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PreviewsScreen() {
    val vm = LocalEditor.current
    val context = LocalContext.current.applicationContext
    val revision by vm.revision.collectAsStateWithLifecycle()
    val renders by produceState<List<Pair<String, Bitmap>>?>(null, revision) {
        value = withContext(Dispatchers.IO) {
            val p = vm.project.value ?: return@withContext emptyList()
            val apps = vm.apps()
            listOfNotNull(
                "Home" to Previews.home(context, p, apps, 540, 1200),
                "Lock screen" to Previews.lock(p, 540, 1200),
                "Icons" to Previews.icons(context, p, apps, 540, 1200),
                Previews.font(p, 540, 1200)?.let { "Font" to it },
            )
        }
    }
    val saved by rememberRead { p -> p.files("preview") }
    EditorScreen("Preview images", "What the Themes app shows before applying", part = ThemeParts.previews) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                val list = renders
                if (list == null) LoadingIndicator()
                list?.forEach { (label, b) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        BitmapImage(b, Modifier.size(150.dp, 333.dp).clip(RoundedCornerShape(20.dp)))
                        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
        item {
            Button(onClick = { vm.work("Making previews…") { p -> Previews.save(context, p, vm.apps()); "Saved preview images" } }, shapes = ButtonDefaults.shapes()) {
                Text("Save as the theme's previews")
            }
        }
        item {
            Group("In the theme") {
                val list = saved.orEmpty()
                if (list.isEmpty()) Text("None yet.", modifier = Modifier.padding(horizontal = 8.dp))
                list.forEachIndexed { i, path -> SettingRow(i, list.size, path.substringAfterLast('/'), null, trailing = null, onClick = { vm.navigate(EditorRoute.Files("preview")) }) }
            }
        }
    }
}

/** Takes parts from another theme: a file, or a theme in the library. */
@Composable
fun CombineScreen() {
    val vm = LocalEditor.current
    val pickers = LocalPickers.current
    val projects by vm.projects.collectAsStateWithLifecycle()
    val current by vm.project.collectAsStateWithLifecycle()
    var source by remember { mutableStateOf<Pair<String, File>?>(null) }
    val chosen = remember { mutableStateListOf<String>() }
    EditorScreen("Combine themes", "Take parts from another theme; they replace this theme's") {
        val src = source
        if (src == null) {
            item {
                FilledTonalButton(onClick = {
                    pickers.open(ANY_TYPES) { uri ->
                        vm.work("Opening…") { _ ->
                            val dir = vm.library.unpackTemp(uri)
                            source = (vm.library.displayName(uri) ?: "Theme") to dir
                            null
                        }
                    }
                }, shapes = ButtonDefaults.shapes()) { Text("Choose a .mtz file") }
            }
            item {
                Group("Or a theme in your library") {
                    val others = projects.filter { it.id != current?.id }
                    if (others.isEmpty()) Text("No other themes yet.", modifier = Modifier.padding(horizontal = 8.dp))
                    others.forEachIndexed { i, p ->
                        SettingRow(i, others.size, p.title, p.parts.joinToString(" · ") { Catalog.componentLabel(it) }, onClick = {
                            vm.library.project(p.id)?.let { source = p.title to it.root }
                        })
                    }
                }
            }
        } else {
            val parts = src.second.listFiles()?.map { it.name }?.filter { it != ThemeDescription.FILE }?.sorted().orEmpty()
            item { Text("From ${src.first}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 8.dp)) }
            items(parts, key = { it }) { part ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .toggleable(value = part in chosen, role = Role.Checkbox) { if (it) chosen += part else chosen -= part },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = part in chosen, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                    Column {
                        Text(Catalog.componentLabel(part), style = MaterialTheme.typography.bodyLarge)
                        Text(part, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        val take = chosen.toList(); val dir = src.second
                        vm.edit("Combine ${plural(take.size, "part")} from ${src.first}") { ThemeTools.combine(it, dir, take) }
                        vm.back()
                    }, enabled = chosen.isNotEmpty(), shapes = ButtonDefaults.shapes()) { Text("Take ${plural(chosen.size, "part")}") }
                    FilledTonalButton(onClick = { source = null; chosen.clear() }, shapes = ButtonDefaults.shapes()) { Text("Another theme") }
                }
            }
        }
    }
}

/** Two themes side by side: previews, details and parts. */
@Composable
fun CompareScreen(a: String, b: String) {
    val vm = LocalEditor.current
    val context = LocalContext.current
    val data by produceState<List<Triple<ProjectSummary, Bitmap, ThemeDescription>>?>(null, a, b) {
        value = withContext(Dispatchers.IO) {
            val apps = vm.apps()
            listOf(a, b).mapNotNull { id ->
                val p = vm.library.project(id) ?: return@mapNotNull null
                Triple(vm.library.summary(p), Previews.home(context, p, apps, 360, 800), ThemeDescription.parse(p.readText(ThemeDescription.FILE)))
            }
        }
    }
    EditorScreen("Compare", null, showHistory = false) {
        val list = data ?: return@EditorScreen
        if (list.size < 2) return@EditorScreen
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for ((s, bmp, _) in list) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        BitmapImage(bmp, Modifier.fillMaxWidth().aspectRatio(9f / 20f).clip(RoundedCornerShape(20.dp)))
                        Text(s.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                        Text(Formatter.formatShortFileSize(context, s.size), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item {
            Group("Details") {
                val tags = listOf("designer", "author", "version", "uiVersion")
                tags.forEachIndexed { i, t ->
                    val va = list[0].third[t] ?: "—"; val vb = list[1].third[t] ?: "—"
                    SettingRow(i, tags.size, t, "$va   ·   $vb" + if (va != vb) "   (differs)" else "", trailing = null)
                }
            }
        }
        item {
            Group("Parts") {
                val all = (list[0].first.parts + list[1].first.parts).distinct().sorted()
                all.forEachIndexed { i, part ->
                    val inA = part in list[0].first.parts; val inB = part in list[1].first.parts
                    SettingRow(i, all.size, Catalog.componentLabel(part), "${if (inA) "✓" else "✗"} ${list[0].first.title}   ·   ${if (inB) "✓" else "✗"} ${list[1].first.title}", trailing = null)
                }
            }
        }
    }
}

private fun plural(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"
