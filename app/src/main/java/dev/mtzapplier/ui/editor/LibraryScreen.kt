package dev.mtzapplier.ui.editor

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mtzapplier.editor.Catalog
import dev.mtzapplier.editor.EditorRoute
import dev.mtzapplier.editor.ProjectSummary
import dev.mtzapplier.editor.Template
import dev.mtzapplier.ui.LocalNavBarSpace
import dev.mtzapplier.ui.ShapedBadge

private enum class Sort(val label: String) { Recent("Recent"), Name("Name"), Size("Size") }

/** The editor tab's start: the theme library, search, compare, and new or imported themes. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LibraryScreen() {
    val vm = LocalEditor.current
    val pickers = LocalPickers.current
    val projects by vm.projects.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableStateOf(Sort.Recent) }
    var comparing by rememberSaveable { mutableStateOf(false) }
    val picked = remember { mutableStateListOf<String>() }
    var fabOpen by rememberSaveable { mutableStateOf(false) }
    var newTemplate by remember { mutableStateOf<Template?>(null) }
    var deleting by remember { mutableStateOf<ProjectSummary?>(null) }

    BackHandler(fabOpen) { fabOpen = false }
    BackHandler(comparing) { comparing = false; picked.clear() }

    val shown = projects
        .filter { query.isBlank() || it.title.contains(query, true) || it.designer?.contains(query, true) == true }
        .let { list ->
            when (sort) {
                Sort.Recent -> list
                Sort.Name -> list.sortedBy { it.title.lowercase() }
                Sort.Size -> list.sortedByDescending { it.size }
            }
        }

    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Theme editor") },
                subtitle = { Text(if (comparing) "Pick two themes to compare" else "Make themes or edit existing ones") },
                actions = {
                    if (projects.size >= 2) {
                        IconButton(onClick = { comparing = !comparing; picked.clear() }, shapes = IconButtonDefaults.shapes()) {
                            Icon(if (comparing) Icons.Rounded.Close else Icons.Rounded.Compare, contentDescription = if (comparing) "Stop comparing" else "Compare themes")
                        }
                    }
                },
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = {
            FloatingActionButtonMenu(
                expanded = fabOpen,
                modifier = Modifier.padding(bottom = (LocalNavBarSpace.current - 16.dp).coerceAtLeast(0.dp)),
                button = {
                    ToggleFloatingActionButton(
                        checked = fabOpen,
                        onCheckedChange = { fabOpen = it },
                        modifier = Modifier.semantics { contentDescription = if (fabOpen) "Close menu" else "New theme" },
                    ) {
                        val icon by remember { androidx.compose.runtime.derivedStateOf { if (checkedProgress > 0.5f) Icons.Rounded.Close else Icons.Rounded.Add } }
                        Icon(rememberVectorPainter(icon), contentDescription = null, modifier = Modifier.animateIcon({ checkedProgress }))
                    }
                },
            ) {
                FloatingActionButtonMenuItem(onClick = { fabOpen = false; newTemplate = Template.Light }, icon = { Icon(Icons.Rounded.LightMode, null) }, text = { Text("Light theme") })
                FloatingActionButtonMenuItem(onClick = { fabOpen = false; newTemplate = Template.Dark }, icon = { Icon(Icons.Rounded.DarkMode, null) }, text = { Text("Dark theme") })
                FloatingActionButtonMenuItem(onClick = { fabOpen = false; newTemplate = Template.Blank }, icon = { Icon(Icons.AutoMirrored.Rounded.NoteAdd, null) }, text = { Text("Blank theme") })
                FloatingActionButtonMenuItem(onClick = { fabOpen = false; newTemplate = Template.FontOnly }, icon = { Icon(Icons.Rounded.FontDownload, null) }, text = { Text("Font-only theme") })
                FloatingActionButtonMenuItem(
                    onClick = { fabOpen = false; pickers.open(ANY_TYPES) { vm.import(it) } },
                    icon = { Icon(Icons.Rounded.FileOpen, null) },
                    text = { Text("Open .mtz, .zip or .bak") },
                )
                FloatingActionButtonMenuItem(onClick = { fabOpen = false; vm.importApplied() }, icon = { Icon(Icons.Rounded.Edit, null) }, text = { Text("Edit the theme in Apply") })
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + LocalNavBarSpace.current + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (projects.isNotEmpty()) {
                item {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        placeholder = { Text("Search your themes") },
                        singleLine = true,
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item { ChoiceRow(Sort.entries, sort, { it.label }) { sort = it } }
            }
            if (projects.isEmpty()) {
                item { EmptyLibrary(onNew = { newTemplate = Template.Light }, onOpen = { pickers.open(ANY_TYPES) { vm.import(it) } }) }
            }
            items(shown, key = { it.id }) { p ->
                ProjectCard(
                    p,
                    selected = p.id in picked,
                    onClick = {
                        if (comparing) {
                            if (p.id in picked) picked.remove(p.id) else if (picked.size < 2) picked.add(p.id)
                            if (picked.size == 2) {
                                vm.navigate(EditorRoute.Compare(picked[0], picked[1]))
                                comparing = false
                                picked.clear()
                            }
                        } else {
                            vm.open(p.id)
                        }
                    },
                    onShare = { vm.share(p.id) },
                    onDuplicate = { vm.duplicate(p.id) },
                    onDelete = { deleting = p },
                )
            }
        }
    }

    newTemplate?.let { t -> NewThemeDialog(t, onDismiss = { newTemplate = null }) { title, author -> newTemplate = null; vm.create(t, title, author) } }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete ${p.title}?") },
            text = { Text("The theme and its undo history are removed from the editor. Copies you saved or shared stay.") },
            confirmButton = { TextButton(onClick = { deleting = null; vm.delete(p.id) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyLibrary(onNew: () -> Unit, onOpen: () -> Unit) {
    EditorCard {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            ShapedBadge(MaterialShapes.Flower, MaterialTheme.colorScheme.tertiaryContainer, 112.dp) {
                Icon(Icons.Rounded.Edit, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer, modifier = Modifier.size(44.dp))
            }
            Text("Make your own theme", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 20.dp))
            Text(
                "Start from a light or dark template, or open a .mtz to change its wallpaper, icons, lock screen, status bar, fonts and more. Then save, share or apply it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onNew, shapes = ButtonDefaults.shapes()) { Text("New theme") }
                androidx.compose.material3.FilledTonalButton(onClick = onOpen, shapes = ButtonDefaults.shapes()) { Text("Open a theme") }
            }
        }
    }
}

@Composable
private fun ProjectCard(p: ProjectSummary, selected: Boolean, onClick: () -> Unit, onShare: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit) {
    val context = LocalContext.current
    val thumb by rememberBitmap(p.thumbnail, 360, p.updated)
    var menu by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.extraLarge,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().let { if (selected) it.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.extraLarge) else it },
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            BitmapImage(thumb, Modifier.width(72.dp).height(132.dp).clip(RoundedCornerShape(18.dp)))
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                Text(p.title, style = MaterialTheme.typography.titleLarge, maxLines = 2)
                p.designer?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text(
                    (if (System.currentTimeMillis() - p.updated < DateUtils.MINUTE_IN_MILLIS) "Just now" else DateUtils.getRelativeTimeSpanString(p.updated).toString()) + " · " + Formatter.formatShortFileSize(context, p.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (p.parts.isNotEmpty()) {
                    Text(
                        p.parts.take(4).joinToString(" · ") { Catalog.componentLabel(it) } + if (p.parts.size > 4) " +${p.parts.size - 4}" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More for ${p.title}") }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Share .mtz") }, onClick = { menu = false; onShare() })
                    DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menu = false; onDuplicate() })
                    DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}

@Composable
private fun NewThemeDialog(template: Template, onDismiss: () -> Unit, onCreate: (String, String) -> Unit) {
    var title by rememberSaveable { mutableStateOf("") }
    var author by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New ${template.label.lowercase()} theme") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(template.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(title, { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(author, { author = it }, label = { Text("Designer") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(title, author) }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

