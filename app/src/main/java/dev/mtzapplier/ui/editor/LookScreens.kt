package dev.mtzapplier.ui.editor

import android.graphics.Typeface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.mtzapplier.ui.ExpressiveTextField
import dev.mtzapplier.editor.ThemeParts
import dev.mtzapplier.editor.Catalog
import dev.mtzapplier.editor.FONT_WEIGHTS
import dev.mtzapplier.editor.ImageInfo
import dev.mtzapplier.editor.Images
import dev.mtzapplier.editor.Maml
import dev.mtzapplier.editor.PaletteExtractor
import dev.mtzapplier.editor.Preset
import dev.mtzapplier.editor.SystemVersion
import dev.mtzapplier.editor.Template
import dev.mtzapplier.editor.ThemeDescription
import dev.mtzapplier.editor.ThemeTools
import dev.mtzapplier.editor.ThemeValues
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Properties

/** Title, designer, author, version, description, system version and translations. */
@Composable
fun DetailsScreen() {
    val vm = LocalEditor.current
    val d by rememberRead { ThemeDescription.parse(it.readText(ThemeDescription.FILE)) }
    var adding by remember { mutableStateOf(false) }
    EditorScreen("Details", "What the Themes app shows about the theme", part = ThemeParts.details) {
        val desc = d ?: return@EditorScreen
        item {
            EditorCard {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((tag, label) in listOf("title" to "Title", "designer" to "Designer", "author" to "Author", "version" to "Version")) {
                        CommitTextField(label, desc[tag]) { v -> vm.edit("Change $label".lowercase().replaceFirstChar { it.uppercase() }) { it.description { this[tag] = v } } }
                    }
                    CommitTextField("Description", desc["description"], singleLine = false) { v -> vm.edit("Change description") { it.description { this["description"] = v } } }
                }
            }
        }
        item {
            Group("System version", "Sets the theme's uiVersion. Use Convert to also rename fonts for that system.") {
                EditorCard {
                    val ui = desc["uiVersion"]
                    ChoiceRow(SystemVersion.ALL, SystemVersion.forUiVersion(ui), { it.label }) { v ->
                        vm.edit("Target ${v.label}") { it.description { this["uiVersion"] = v.uiVersion } }
                    }
                    CommitTextField("uiVersion", ui, Modifier.padding(top = 12.dp)) { v -> vm.edit("Change uiVersion") { it.description { this["uiVersion"] = v } } }
                }
            }
        }
        item {
            Group("Translations", "The title and description in other languages, as title_xx_YY.") {
                val tr = desc.translations()
                tr.entries.forEachIndexed { i, (locale, pair) ->
                    EditorCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Translate, contentDescription = null)
                            Text(locale, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 12.dp))
                            IconButton(onClick = { vm.edit("Remove $locale") { it.description { this["title_$locale"] = null; this["description_$locale"] = null } } }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Remove $locale")
                            }
                        }
                        CommitTextField("Title", pair.first) { v -> vm.edit("Change $locale title") { it.description { this["title_$locale"] = v } } }
                        CommitTextField("Description", pair.second, singleLine = false) { v -> vm.edit("Change $locale description") { it.description { this["description_$locale"] = v } } }
                    }
                    if (i < tr.size - 1) Gap(4.dp)
                }
                FilledTonalButton(onClick = { adding = true }, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp)) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text("Add a language", modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
    if (adding) {
        var locale by remember { mutableStateOf("") }
        var title by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Add a language") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExpressiveTextField(locale, { locale = it.trim() }, label = { Text("Locale, such as es_ES or zh_CN") }, singleLine = true)
                    ExpressiveTextField(title, { title = it }, label = { Text("Title in that language") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = ThemeDescription.LOCALIZED.matches("title_$locale") && title.isNotBlank(),
                    onClick = { adding = false; vm.edit("Add $locale") { it.description { this["title_$locale"] = title } } },
                ) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } },
        )
    }
}

/** Palette roles, each feeding several system colors, and a palette taken from the wallpaper. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ColorsScreen() {
    val vm = LocalEditor.current
    var dark by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Catalog.Role?>(null) }
    val current by rememberRead(dark) { p ->
        Catalog.Role.entries.associateWith { role ->
            Catalog.roleTargets[role].orEmpty().firstNotNullOfOrNull { (c, n) -> Maml.color(ThemeValues.parse(p.readText(ThemeValues.path(c, dark)))["color", n]) }
        }
    }
    val wallpaperColors by rememberRead {
        Images.decode(it.file(Catalog.WALLPAPER), 256)?.let { b -> PaletteExtractor.extract(Images.pixels(b)) }.orEmpty()
    }
    EditorScreen("Colors", "The theme's palette and the system colors it sets", part = ThemeParts.colors) {
        item { DarkModeSwitch(dark) { dark = it } }
        item {
            Group("Palette", "Each color is used in several places: Control Center, volume, notifications, folders, labels, apps.") {
                val roles = Catalog.Role.entries
                roles.forEachIndexed { i, role ->
                    val c = current?.get(role)
                    val uses = Catalog.roleTargets[role].orEmpty().joinToString(", ") { it.second.replace('_', ' ') }
                    SettingRow(i, roles.size, role.label, uses, trailing = { Swatch(c) }, onClick = { editing = role })
                }
            }
        }
        item {
            Group("From the wallpaper") {
                EditorCard {
                    val colors = wallpaperColors.orEmpty()
                    if (colors.isEmpty()) {
                        Text("Add a home wallpaper to take colors from it.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (c in colors) Swatch(c, size = 40.dp) }
                        Button(
                            onClick = {
                                vm.edit("Palette from wallpaper") { e ->
                                    ThemeTools.applyPalette(e, PaletteExtractor.roles(colors, dark = false), dark = false)
                                    ThemeTools.applyPalette(e, PaletteExtractor.roles(colors, dark = true), dark = true)
                                }
                            },
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.padding(top = 16.dp),
                        ) {
                            Icon(Icons.Rounded.Wallpaper, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                            Text("Use for light and dark mode", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        }
        item {
            Group("More system colors") {
                SettingRow(0, 3, "Status bar & panels", "Every color of the system UI", onClick = { vm.navigate(dev.mtzapplier.editor.EditorRoute.Section("statusbar")) })
                SettingRow(1, 3, "Launcher", "Labels, folders and drawer", onClick = { vm.navigate(dev.mtzapplier.editor.EditorRoute.Section("launcher")) })
                SettingRow(2, 3, "Theme keys", "Any color by name", onClick = { vm.navigate(dev.mtzapplier.editor.EditorRoute.Keys) })
            }
        }
    }
    editing?.let { role ->
        ColorPickerDialog(role.label, current?.get(role), suggestions = wallpaperColors.orEmpty(), onDismiss = { editing = null }) { c ->
            editing = null
            vm.edit("Set ${role.label.lowercase()} color") { ThemeTools.applyPalette(it, mapOf(role to c), dark) }
        }
    }
}

private fun presetDir(context: android.content.Context) = File(context.filesDir, "editor/presets").apply { mkdirs() }

/** One-tap looks, built in and saved by the user. */
@Composable
fun PresetsScreen() {
    val vm = LocalEditor.current
    val context = LocalContext.current.applicationContext
    var reload by remember { mutableStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    val mine by produceState(emptyList<Pair<File, Preset>>(), reload) {
        value = withContext(Dispatchers.IO) {
            presetDir(context).listFiles()?.mapNotNull { f -> Preset.fromProps(Properties().apply { f.inputStream().use { load(it) } })?.let { f to it } }.orEmpty()
        }
    }
    val current by rememberRead { p ->
        fun roles(dark: Boolean) = Catalog.Role.entries.mapNotNull { role ->
            Catalog.roleTargets[role].orEmpty().firstNotNullOfOrNull { (c, n) -> Maml.color(ThemeValues.parse(p.readText(ThemeValues.path(c, dark)))["color", n]) }?.let { role to it }
        }.toMap()
        roles(false) to roles(true)
    }
    fun apply(preset: Preset) = vm.edit("Apply ${preset.name}") { e ->
        ThemeTools.applyPalette(e, preset.light, false)
        ThemeTools.applyPalette(e, preset.dark, true)
    }
    EditorScreen("Presets", "Apply a whole palette, for light and dark mode, in one tap", part = ThemeParts.colors) {
        item {
            Group("Built in") {
                Preset.BUILT_IN.forEachIndexed { i, preset -> PresetRow(i, Preset.BUILT_IN.size, preset) { apply(preset) } }
            }
        }
        item {
            Group("Yours") {
                if (mine.isEmpty()) Text("Save the colors of a theme you like to use them in others.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp))
                mine.forEachIndexed { i, (file, preset) ->
                    PresetRow(i, mine.size, preset, onDelete = { file.delete(); reload++ }) { apply(preset) }
                }
                FilledTonalButton(onClick = { saving = true }, enabled = current?.first?.isNotEmpty() == true, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Text("Save this theme's colors", modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
    if (saving) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { saving = false },
            title = { Text("Save preset") },
            text = { ExpressiveTextField(name, { name = it }, label = { Text("Name") }, singleLine = true) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    saving = false
                    val (light, dark) = current ?: return@TextButton
                    File(presetDir(context), "${System.currentTimeMillis()}.properties").outputStream().use { Preset(name.trim(), light, dark).toProps().store(it, null) }
                    reload++
                    vm.message("Saved preset ${name.trim()}.")
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { saving = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PresetRow(i: Int, n: Int, preset: Preset, onDelete: (() -> Unit)? = null, onApply: () -> Unit) {
    SettingRow(
        i, n, preset.name, "Tap to apply",
        leading = {
            Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                for (r in listOf(Catalog.Role.Primary, Catalog.Role.Accent, Catalog.Role.Background)) Swatch(preset.light[r], size = 28.dp)
            }
        },
        trailing = {
            Row {
                for (r in listOf(Catalog.Role.Primary, Catalog.Role.Background)) Swatch(preset.dark[r], size = 22.dp)
                if (onDelete != null) IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, contentDescription = "Delete ${preset.name}") }
            }
        },
        onClick = onApply,
    )
}

/** The system font: one file or several weights, named for the target system. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FontsScreen() {
    val vm = LocalEditor.current
    val pickers = LocalPickers.current
    val context = LocalContext.current.applicationContext
    val state by rememberRead { p ->
        val ui = ThemeDescription.parse(p.readText(ThemeDescription.FILE))["uiVersion"]
        val target = SystemVersion.forUiVersion(ui) ?: SystemVersion.DEFAULT
        val files = p.files("fonts").map { File(p.root, it) }
        Triple(target, files, ui)
    }
    val main = state?.second?.firstOrNull { it.name in SystemVersion.FONT_NAMES || it.name == "Roboto-Regular.ttf" }
    val typeface by produceState<Typeface?>(null, main?.path, main?.lastModified()) {
        value = withContext(Dispatchers.IO) { main?.let { runCatching { Typeface.createFromFile(it) }.getOrNull() } }
    }
    fun readFont(uri: android.net.Uri): ByteArray {
        val bytes = checkNotNull(context.contentResolver.openInputStream(uri)) { "couldn't open the file" }.use { it.readBytes() }
        require(ImageInfo.isFont(bytes)) { "that file isn't a TrueType or OpenType font" }
        return bytes
    }
    EditorScreen("Fonts", "The system font, in one file or several weights", part = ThemeParts.fonts) {
        val (target, files, _) = state ?: return@EditorScreen
        item {
            EditorCard {
                Text("Aa Bb Cc 123", fontSize = 44.sp, fontFamily = typeface?.let { FontFamily(it) })
                Text(
                    "The quick brown fox jumps over the lazy dog",
                    fontSize = 18.sp,
                    fontFamily = typeface?.let { FontFamily(it) },
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    if (main == null) "No font yet: the system font stays." else "fonts/${main.name} · ${main.length() / 1024} KB",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 16.dp)) {
                    Button(
                        onClick = {
                            pickers.open(arrayOf("font/*", "application/x-font-ttf", "application/octet-stream", "*/*")) { uri ->
                                vm.edit("Set system font") { e ->
                                    val bytes = readFont(uri)
                                    SystemVersion.FONT_NAMES.forEach { n -> if (e.project.exists("fonts/$n")) e.delete("fonts/$n") }
                                    e.write("fonts/${target.font}", bytes)
                                }
                            }
                        },
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(Icons.Rounded.FontDownload, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Text(if (main == null) "Choose a font" else "Replace", modifier = Modifier.padding(start = 8.dp))
                    }
                    if (files.isNotEmpty()) {
                        FilledTonalButton(onClick = { vm.edit("Remove fonts") { it.delete("fonts") } }, shapes = ButtonDefaults.shapes()) { Text("Remove all") }
                    }
                }
                Text(
                    "Saved as fonts/${target.font}, the name ${target.label} reads. Change the system in Details, or use Convert.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        item {
            Group("Weights", "For systems that read one file per weight (Roboto-Thin.ttf … Roboto-Black.ttf).") {
                FONT_WEIGHTS.forEachIndexed { i, w ->
                    val path = "fonts/Roboto-$w.ttf"
                    val has = files.any { it.name == "Roboto-$w.ttf" }
                    SettingRow(
                        i, FONT_WEIGHTS.size, w, if (has) "Set" else "Tap to choose",
                        trailing = if (has) {
                            { IconButton(onClick = { vm.edit("Remove $w weight") { it.delete(path) } }) { Icon(Icons.Rounded.Delete, contentDescription = "Remove $w") } }
                        } else null,
                        onClick = { pickers.open(arrayOf("*/*")) { uri -> vm.edit("Set $w weight") { it.write(path, readFont(uri)) } } },
                    )
                }
            }
        }
        item {
            Group("Font-only theme") {
                SettingRow(0, 1, "Make a font-only theme", "A new theme with just this font, its details and a font preview", onClick = {
                    vm.createFontOnly(main)
                })
            }
        }
    }
}

/** Sets the theme's uiVersion and font names for another MIUI or HyperOS version. */
@Composable
fun ConvertScreen() {
    val vm = LocalEditor.current
    val ui by rememberRead { ThemeDescription.parse(it.readText(ThemeDescription.FILE))["uiVersion"] }
    EditorScreen("Convert", "For another MIUI or HyperOS version") {
        item {
            Text(
                "Converting sets the theme's uiVersion and renames its system font to the file that version reads. Parts the other version doesn't know are kept.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        item {
            Group("Target") {
                val all = SystemVersion.ALL
                all.forEachIndexed { i, v ->
                    val current = SystemVersion.forUiVersion(ui) == v
                    SettingRow(
                        i, all.size, v.label, "uiVersion ${v.uiVersion} · fonts/${v.font}" + if (current) " · current" else "",
                        onClick = { vm.edit("Convert for ${v.label}") { ThemeTools.convert(it, v) } },
                    )
                }
            }
        }
    }
}
