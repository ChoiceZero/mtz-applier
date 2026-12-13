package dev.mtzapplier.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mtzapplier.ui.ExpressiveTextField
import dev.mtzapplier.editor.ThemeParts
import dev.mtzapplier.editor.AppEntry
import dev.mtzapplier.editor.Catalog
import dev.mtzapplier.editor.EditorRoute
import dev.mtzapplier.editor.FancyIcons
import dev.mtzapplier.editor.IconArt
import dev.mtzapplier.editor.IconEffect
import dev.mtzapplier.editor.IconPack
import dev.mtzapplier.editor.IconPacks
import dev.mtzapplier.editor.IconShape
import dev.mtzapplier.editor.IconTools
import dev.mtzapplier.editor.Images
import dev.mtzapplier.editor.Previews
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The icon set: sources, the look of other apps, batch effects, Monet and dynamic icons. */
@Composable
fun IconsScreen() {
    val vm = LocalEditor.current
    val pickers = LocalPickers.current
    val context = LocalContext.current.applicationContext
    val revision by vm.revision.collectAsStateWithLifecycle()
    val packs by produceState(emptyList<IconPack>()) { value = withContext(Dispatchers.IO) { IconPacks.installed(context) } }
    val themed by rememberRead { IconTools.themed(it) }
    val sample by produceState(emptyList<Bitmap>(), revision) {
        value = withContext(Dispatchers.IO) {
            val p = vm.project.value ?: return@withContext emptyList()
            vm.apps().take(12).mapNotNull { Previews.iconFor(context, p, it.pkg, 144) }
        }
    }
    var effect by remember { mutableStateOf(IconEffect(shape = IconShape.Squircle)) }
    var unthemedShape by remember { mutableStateOf<IconShape?>(IconShape.Squircle) }
    var plate by remember { mutableStateOf<Int?>(null) }
    var monetBg by remember { mutableStateOf(0xFFDCE3FF.toInt()) }
    var monetFg by remember { mutableStateOf(0xFF2B3A70.toInt()) }
    var dynBg by remember { mutableStateOf(0xFFFFFFFF.toInt()) }
    var dynFg by remember { mutableStateOf(0xFFD32F2F.toInt()) }
    var picking by remember { mutableStateOf<String?>(null) }

    EditorScreen("Icons", "${themed?.size ?: 0} app icons in the theme", part = ThemeParts.icons) {
        item {
            EditorCard {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (b in sample) BitmapImage(b, Modifier.size(52.dp), ContentScale.Fit)
                }
                Text("How your home screen apps look with this theme.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
            }
        }
        item {
            Group("Get icons") {
                val rows = 4
                SettingRow(0, rows, "Pick per app", "Choose a picture or two layers for any app", leading = { Icon(Icons.Rounded.Apps, null) }, onClick = { vm.navigate(EditorRoute.IconApps) })
                SettingRow(1, rows, "From a zip of pictures", "Named by package (com.android.chrome.png) or app name", leading = { Icon(Icons.Rounded.FolderZip, null) }, onClick = {
                    pickers.open(arrayOf("application/zip", "application/octet-stream")) { uri ->
                        vm.work("Importing icons…") { p -> "Added ${IconTools.importZip(context, p, uri, vm.apps())} icons" }
                    }
                })
                SettingRow(2, rows, "From a folder", "Every picture in a folder you pick", leading = { Icon(Icons.Rounded.Folder, null) }, onClick = {
                    pickers.folder { uri -> vm.work("Importing icons…") { p -> "Added ${IconTools.importFolder(context, p, uri, vm.apps())} icons" } }
                })
                SettingRow(3, rows, "From the apps' own icons", "Every app's icon, reshaped with the effects below", leading = { Icon(Icons.Rounded.AutoFixHigh, null) }, onClick = {
                    val e = effect
                    vm.work("Making icons…") { p -> "Made ${IconTools.fromSystem(context, p, vm.apps(), e)} icons" }
                })
            }
        }
        item {
            Group("From an installed icon pack") {
                if (packs.isEmpty()) {
                    Text("No icon packs installed. Install one (ADW/Nova format) from the store to use its icons.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp))
                }
                packs.forEachIndexed { i, pack ->
                    SettingRow(i, packs.size, pack.label, "Use its icons, background and mask", leading = { Icon(Icons.Rounded.Layers, null) }, onClick = {
                        vm.work("Reading ${pack.label}…") { p -> "Added ${IconTools.applyPack(context, p, pack, vm.apps())} icons from ${pack.label}" }
                    })
                }
            }
        }
        item {
            Group("Apps without an icon", "The launcher puts these in the shape below, on the plate color.") {
                EditorCard {
                    ChoiceRow(listOf<IconShape?>(null) + IconShape.entries, unthemedShape, { it?.label ?: "None" }) { unthemedShape = it }
                    ColorLine("Plate", plate) { picking = "plate" }
                    Button(onClick = {
                        val s = unthemedShape; val c = plate
                        vm.edit("Set the look of other apps") { IconTools.unthemed(it, s, c, null) }
                    }, shapes = ButtonDefaults.shapes()) { Text("Apply") }
                }
            }
        }
        item {
            Group("Batch effects", "Applied to every icon in the theme at once. Undo brings the old ones back.") {
                EditorCard {
                    Text("Shape", style = MaterialTheme.typography.labelLarge)
                    ChoiceRow(listOf<IconShape?>(null) + IconShape.entries, effect.shape, { it?.label ?: "Keep" }) { effect = effect.copy(shape = it) }
                    LabeledSlider("Artwork size", effect.scale, 0.5f..1f, display = "${(effect.scale * 100).toInt()} %") { effect = effect.copy(scale = it) }
                    LabeledSlider("Saturation", effect.saturation, 0f..2f, display = "%.1f".format(effect.saturation)) { effect = effect.copy(saturation = it) }
                    ColorLine("Plate behind the artwork", effect.background) { picking = "effectBg" }
                    ColorLine("Tint (one color)", effect.tint) { picking = "tint" }
                    ColorLine("Border", effect.border) { picking = "border" }
                    SwitchLine("Shadow", effect.shadow) { effect = effect.copy(shadow = it) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { val e = effect; vm.work("Applying effects…") { p -> "Changed ${IconTools.batch(p, e)} icons" } }, enabled = (themed?.size ?: 0) > 0, shapes = ButtonDefaults.shapes()) { Text("Apply to all icons") }
                        FilledTonalButton(onClick = { effect = IconEffect() }, shapes = ButtonDefaults.shapes()) { Text("Clear") }
                    }
                }
            }
        }
        item {
            Group("Monet style", "Two-tone icons from each app's monochrome layer (Android 13+) or artwork.") {
                EditorCard {
                    ColorLine("Background", monetBg) { picking = "monetBg" }
                    ColorLine("Foreground", monetFg) { picking = "monetFg" }
                    Text("Shape", style = MaterialTheme.typography.labelLarge)
                    ChoiceRow(IconShape.entries, effect.shape ?: IconShape.Circle, { it.label }) { effect = effect.copy(shape = it) }
                    Button(onClick = {
                        val bg = monetBg; val fg = monetFg; val shape = effect.shape ?: IconShape.Circle
                        vm.work("Making Monet icons…") { p -> "Made ${IconTools.monet(context, p, vm.apps(), bg, fg, shape)} Monet icons" }
                    }, shapes = ButtonDefaults.shapes()) { Text("Make Monet icons") }
                }
            }
        }
        item {
            Group("Dynamic icons", "A calendar that shows today's date and a clock that shows the time.") {
                EditorCard {
                    ColorLine("Background", dynBg) { picking = "dynBg" }
                    ColorLine("Text", dynFg) { picking = "dynFg" }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { val b = dynBg; val f = dynFg; vm.edit("Add dynamic icons") { IconTools.dynamic(it, calendar = true, clock = true, b, f) } }, shapes = ButtonDefaults.shapes()) { Text("Add both") }
                        FilledTonalButton(onClick = { vm.edit("Remove dynamic icons") { IconTools.dynamic(it, calendar = false, clock = false, 0, 0) } }, shapes = ButtonDefaults.shapes()) { Text("Remove") }
                    }
                    SettingRow(0, 1, "Edit the calendar's code", FancyIcons.path(FancyIcons.CALENDAR), onClick = { vm.navigate(EditorRoute.MamlFile(FancyIcons.path(FancyIcons.CALENDAR))) })
                }
            }
        }
        item {
            Group("Clean up") {
                SettingRow(0, 2, "Icon files", "Browse ${Catalog.ICON_DIR}", onClick = { vm.navigate(EditorRoute.Files(Catalog.ICON_DIR)) })
                SettingRow(1, 2, "Remove all icons", "Takes icons out of the theme", trailing = null, onClick = { vm.edit("Remove icons") { it.delete(Catalog.ICONS) } })
            }
        }
    }
    picking?.let { which ->
        val initial = when (which) {
            "plate" -> plate; "effectBg" -> effect.background; "tint" -> effect.tint; "border" -> effect.border
            "monetBg" -> monetBg; "monetFg" -> monetFg; "dynBg" -> dynBg; else -> dynFg
        }
        val clearable = which in setOf("plate", "effectBg", "tint", "border")
        ColorPickerDialog(
            "Color", initial, onDismiss = { picking = null },
            onClear = if (clearable) ({
                when (which) { "plate" -> plate = null; "effectBg" -> effect = effect.copy(background = null); "tint" -> effect = effect.copy(tint = null); "border" -> effect = effect.copy(border = null) }
                picking = null
            }) else null,
        ) { c ->
            when (which) {
                "plate" -> plate = c; "effectBg" -> effect = effect.copy(background = c); "tint" -> effect = effect.copy(tint = c)
                "border" -> effect = effect.copy(border = c); "monetBg" -> monetBg = c; "monetFg" -> monetFg = c; "dynBg" -> dynBg = c; else -> dynFg = c
            }
            picking = null
        }
    }
}

/** Every home screen app with the icon it gets; tap one to change it. */
@Composable
fun IconAppsScreen() {
    val vm = LocalEditor.current
    val pickers = LocalPickers.current
    val context = LocalContext.current.applicationContext
    val apps by produceState(emptyList<AppEntry>()) { value = vm.apps() }
    var query by rememberSaveable { mutableStateOf("") }
    var shape by remember { mutableStateOf(IconShape.Squircle) }
    EditorScreen("Pick per app", "${apps.size} apps on this phone") {
        item {
            ExpressiveTextField(
                query, { query = it }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, placeholder = { Text("Search apps") },
                singleLine = true, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Column {
                Text("Shape for two-layer icons", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
                ChoiceRow(IconShape.entries, shape, { it.label }) { shape = it }
            }
        }
        val shown = apps.filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }
        items(shown, key = { it.pkg }) { app ->
            AppIconRow(app, onPicture = {
                pickers.open(IMAGE_TYPES) { uri ->
                    vm.edit("Set ${app.label} icon") { it.write(IconTools.path(app.pkg), Images.png(Images.fit(Images.decode(context, uri), IconArt.SIZE, IconArt.SIZE))) }
                }
            }, onLayers = {
                pickers.open(IMAGE_TYPES) { back ->
                    vm.message("Now pick the foreground layer")
                    pickers.open(IMAGE_TYPES) { front ->
                        val s = shape
                        vm.edit("Set ${app.label} two-layer icon") { e ->
                            val b = Images.decode(context, back); val f = Images.decode(context, front)
                            e.write(IconTools.path(app.pkg), Images.png(IconArt.twoLayer(b, f, s)))
                            e.write(IconTools.layerPath(app.pkg, "background"), Images.png(Images.cover(b, IconArt.SIZE, IconArt.SIZE)))
                            e.write(IconTools.layerPath(app.pkg, "foreground"), Images.png(Images.fit(f, IconArt.SIZE, IconArt.SIZE)))
                        }
                    }
                }
            }, onReset = {
                vm.edit("Reset ${app.label} icon") { e -> e.delete(IconTools.path(app.pkg)); e.delete("${Catalog.ICON_DIR}/layer_animating_icons/${app.pkg}") }
            })
        }
    }
}

@Composable
private fun AppIconRow(app: AppEntry, onPicture: () -> Unit, onLayers: () -> Unit, onReset: () -> Unit) {
    val vm = LocalEditor.current
    val context = LocalContext.current.applicationContext
    val revision by vm.revision.collectAsStateWithLifecycle()
    val icon by produceState<Pair<Bitmap?, Boolean>>(null to false, revision, app.pkg) {
        value = withContext(Dispatchers.IO) {
            val p = vm.project.value ?: return@withContext null to false
            Previews.iconFor(context, p, app.pkg, 144) to p.exists(IconTools.path(app.pkg))
        }
    }
    var menu by remember { mutableStateOf(false) }
    Column {
        androidx.compose.material3.Surface(
            onClick = { menu = true },
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                BitmapImage(icon.first, Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)), ContentScale.Fit)
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(app.label, style = MaterialTheme.typography.titleMedium)
                    Text(app.pkg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(if (icon.second) "Themed" else "System", style = MaterialTheme.typography.labelMedium, color = if (icon.second) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Choose a picture") }, onClick = { menu = false; onPicture() })
            DropdownMenuItem(text = { Text("Two layers (background, then foreground)") }, onClick = { menu = false; onLayers() })
            if (icon.second) DropdownMenuItem(text = { Text("Use the system icon") }, onClick = { menu = false; onReset() })
        }
    }
}

