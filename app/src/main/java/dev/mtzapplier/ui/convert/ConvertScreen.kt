package dev.mtzapplier.ui.convert

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import dev.mtzapplier.convert.ConvertOptions
import dev.mtzapplier.convert.IconPackSources
import dev.mtzapplier.convert.IconShape
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mtzapplier.ui.ExpressiveTextField
import dev.mtzapplier.convert.ConvertAction
import dev.mtzapplier.convert.ConvertSource
import dev.mtzapplier.convert.ConvertViewModel
import dev.mtzapplier.convert.PackFormat
import dev.mtzapplier.editor.IconPack
import dev.mtzapplier.editor.Images
import dev.mtzapplier.editor.InstalledApps
import dev.mtzapplier.ui.LocalNavBarSpace
import dev.mtzapplier.ui.editor.ANY_TYPES
import dev.mtzapplier.ui.editor.BitmapImage
import dev.mtzapplier.ui.editor.EditorCard
import dev.mtzapplier.ui.editor.Group
import dev.mtzapplier.ui.editor.SettingRow
import dev.mtzapplier.ui.editor.rememberBitmap
import dev.mtzapplier.ui.editor.rememberPickers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The formats a pack can be converted to, in the order the screen offers them. */
private val OUTPUTS = listOf(PackFormat.Mtz, PackFormat.Adw, PackFormat.Pictures, PackFormat.MiuiIcons)

private fun PackFormat.icon(): ImageVector = when (this) {
    PackFormat.Mtz -> Icons.Rounded.Palette
    PackFormat.MiuiIcons -> Icons.Rounded.Widgets
    PackFormat.Adw -> Icons.Rounded.Apps
    PackFormat.Pictures -> Icons.Rounded.Image
    PackFormat.Apk -> Icons.Rounded.FolderZip
}

/** The Convert tab: an icon pack in, the same icons out in another format. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConvertScreen(vm: ConvertViewModel) {
    val pickers = rememberPickers()
    val source by vm.source.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val packs by vm.packs.collectAsStateWithLifecycle()

    BackHandler(source != null && busy == null) { vm.clear() }
    // Packs installed or removed while the app was away show up on return.
    LifecycleResumeEffect(Unit) {
        vm.refreshPacks()
        onPauseOrDispose {}
    }

    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
            topBar = {
                LargeFlexibleTopAppBar(
                    title = { Text("Convert icons") },
                    subtitle = { Text("Between themes, launcher icon packs and pictures") },
                    actions = {
                        if (source != null) {
                            IconButton(onClick = vm::clear, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close this pack")
                            }
                        }
                    },
                    scrollBehavior = scroll,
                )
            },
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = padding.calculateBottomPadding() + LocalNavBarSpace.current + 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val src = source
                if (src == null) {
                    item(key = "open") {
                        OpenCard(onOpen = { pickers.open(ANY_TYPES) { vm.openFile(it) } })
                    }
                    item(key = "installed") {
                        Group("Installed icon packs", note = if (packs.isEmpty()) null else "ADW, Nova and other launcher icon packs on this phone") {
                            if (packs.isEmpty()) {
                                SettingRow(0, 1, "No icon packs installed", "Open a pack's .apk file instead", trailing = null)
                            }
                            packs.forEachIndexed { i, pack ->
                                SettingRow(
                                    index = i,
                                    count = packs.size,
                                    title = pack.label,
                                    supporting = pack.pkg,
                                    leading = { PackIcon(pack) },
                                    onClick = { vm.openInstalled(pack) },
                                )
                            }
                        }
                    }
                    item(key = "formats") { FormatsNote() }
                } else {
                    item(key = "source-${src.id}") { SourceCard(src) }
                    item(key = "target-${src.id}") { TargetPicker(vm, src, onSave = { name, then -> pickers.create(name, then) }) }
                }
            }
        }

        if (busy != null) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)), contentAlignment = Alignment.Center) {
                Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Row(Modifier.padding(horizontal = 24.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        val p = busy?.progress
                        if (p != null) CircularWavyProgressIndicator(progress = { p }, modifier = Modifier.size(40.dp)) else LoadingIndicator(Modifier.size(40.dp))
                        Column(Modifier.padding(start = 16.dp)) {
                            Text(busy?.label.orEmpty(), style = MaterialTheme.typography.titleMedium)
                            if (p != null) Text("${(p * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OpenCard(onOpen: () -> Unit) {
    EditorCard(color = MaterialTheme.colorScheme.primaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(56.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Open an icon pack", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text(
                    "A theme (.mtz), an icon pack app (.apk) or a zip of icons",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = onOpen, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text("Choose a file")
        }
    }
}

@Composable
private fun PackIcon(pack: IconPack) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, pack.pkg) {
        value = withContext(Dispatchers.IO) { InstalledApps.icon(context, pack.pkg)?.let { Images.fromDrawable(it, 96) } }
    }
    BitmapImage(bitmap, Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit, placeholder = Color.Transparent)
}

@Composable
private fun FormatsNote() {
    Group("What it converts", note = "Any of these in, any of the others out") {
        val rows = listOf(
            PackFormat.Mtz to "Its icons part, with the plate, mask and overlay for other apps",
            PackFormat.Apk to "Installed, or an .apk file: Nova, Lawnchair and ADW packs",
            PackFormat.Adw to "appfilter.xml with its pictures, as in a pack's source",
            PackFormat.Pictures to "PNGs named by package (com.android.chrome.png) or app name",
            PackFormat.MiuiIcons to "The icons zip from inside a theme",
        )
        rows.forEachIndexed { i, (f, text) ->
            SettingRow(i, rows.size, f.label, text, leading = { Icon(f.icon(), contentDescription = null) }, trailing = null)
        }
    }
}

@Composable
private fun SourceCard(src: ConvertSource) {
    val set = src.set
    EditorCard {
        Text(set.title, style = MaterialTheme.typography.headlineSmall)
        Text(
            "${src.format.label} · ${src.origin}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (f in src.sample) {
                val b by rememberBitmap(f, maxSide = 144)
                BitmapImage(b, Modifier.size(48.dp), contentScale = ContentScale.Fit, placeholder = Color.Transparent)
            }
        }
        Spacer(Modifier.height(16.dp))
        val apps = set.byPackage().size
        val extra = buildList {
            add("$apps app${if (apps == 1) "" else "s"}")
            if (set.icons.size > apps) add("${set.icons.size} activities")
            add("${set.drawables.size} pictures")
            if (set.hasFallback) add("a look for other apps")
        }
        Text(extra.joinToString(" · "), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TargetPicker(vm: ConvertViewModel, src: ConvertSource, onSave: (String, (android.net.Uri) -> Unit) -> Unit) {
    val outputs = OUTPUTS.filter { it != src.format }
    var format by rememberSaveable(src.id) { mutableStateOf(outputs.first()) }
    var title by rememberSaveable(src.id) { mutableStateOf(src.set.title) }
    var size by rememberSaveable(src.id) { mutableStateOf<Int?>(null) }
    var shape by rememberSaveable(src.id) { mutableStateOf(IconShape.Keep) }
    var onlyInstalled by rememberSaveable(src.id) { mutableStateOf(false) }
    var keepFallback by rememberSaveable(src.id) { mutableStateOf(true) }
    val options = ConvertOptions(size, shape, onlyInstalled, keepFallback)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Group("Convert to") {
            outputs.forEachIndexed { i, f ->
                SettingRow(
                    index = i,
                    count = outputs.size,
                    title = f.label,
                    supporting = f.description,
                    leading = { Icon(f.icon(), contentDescription = null) },
                    trailing = { RadioButton(selected = f == format, onClick = null) },
                    onClick = { format = f },
                )
            }
        }
        Group("Options") {
            OptionCard(0, 3, "Icon size", "Pixels on each side") {
                val usual = IconPackSources.sizeFor(format)
                val sizes = listOf<Int?>(null) + ConvertOptions.SIZES.filter { it != usual }
                ConnectedChoice(sizes, size, label = { it?.toString() ?: "$usual" }, describe = { if (it == null) "$usual, usual" else "$it pixels" }) { size = it }
            }
            OptionCard(1, 3, "Icon shape", "Cut every app icon to one shape") {
                ConnectedChoice(IconShape.entries, shape, label = { it.short() }, describe = { it.label }) { shape = it }
            }
            SettingRow(
                index = 2,
                count = if (src.set.hasFallback) 4 else 3,
                title = "Only apps on this phone",
                supporting = "Leave out icons for apps that aren't installed",
                trailing = { Switch(checked = onlyInstalled, onCheckedChange = null) },
                onClick = { onlyInstalled = !onlyInstalled },
            )
            if (src.set.hasFallback) {
                SettingRow(
                    index = 3,
                    count = 4,
                    title = "Keep the look for other apps",
                    supporting = "The plate, mask and overlay for apps without an icon",
                    trailing = { Switch(checked = keepFallback, onCheckedChange = null) },
                    onClick = { keepFallback = !keepFallback },
                )
            }
        }
        ExpressiveTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text(if (format == PackFormat.Mtz) "Theme name" else "File name") },
            leadingIcon = { Icon(if (format == PackFormat.Mtz) Icons.Rounded.Palette else Icons.Rounded.Description, contentDescription = null) },
            supportingText = { Text(vm.outputName(format, title)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        AnimatedVisibility(format == PackFormat.Adw) {
            Text(
                "Icons are matched to apps by activity. Apps that aren't on this phone keep their picture but " +
                    "aren't in appfilter.xml. To install the pack, build it with an icon pack template.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { onSave(vm.outputName(format, title)) { uri -> vm.convert(format, title, options, ConvertAction.Save, uri) } },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Save")
            }
            FilledTonalButton(onClick = { vm.convert(format, title, options, ConvertAction.Share) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Share")
            }
        }
        AnimatedVisibility(format == PackFormat.Mtz) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { vm.convert(format, title, options, ConvertAction.Apply) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Apply")
                }
                OutlinedButton(onClick = { vm.convert(format, title, options, ConvertAction.Edit) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text("Edit")
                }
            }
        }
    }
}

private fun IconShape.short() = when (this) {
    IconShape.Keep -> "Keep"
    IconShape.Circle -> "Circle"
    IconShape.Squircle -> "Squircle"
    IconShape.Rounded -> "Square"
}

/** A segmented row holding a title over a control. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OptionCard(index: Int, count: Int, title: String, note: String, content: @Composable () -> Unit) {
    val shapes = ListItemDefaults.segmentedShapes(index = index, count = count)
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = shapes.shape, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

/** Connected toggle buttons, one per option: the chosen one fills and rounds out. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <T> ConnectedChoice(options: List<T>, selected: T, label: (T) -> String, describe: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
        options.forEachIndexed { i, o ->
            ToggleButton(
                checked = o == selected,
                onCheckedChange = { onSelect(o) },
                shapes = when (i) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = ToggleButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                contentPadding = PaddingValues(horizontal = 4.dp),
                modifier = Modifier.weight(1f).semantics {
                    role = Role.RadioButton
                    contentDescription = describe(o)
                },
            ) {
                Text(label(o), maxLines = 1, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
