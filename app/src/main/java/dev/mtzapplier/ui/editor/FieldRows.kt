package dev.mtzapplier.ui.editor

import android.content.Context
import android.media.MediaPlayer
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.mtzapplier.editor.ThemeParts
import dev.mtzapplier.editor.Field
import dev.mtzapplier.editor.Images
import dev.mtzapplier.editor.Maml
import dev.mtzapplier.editor.Section
import dev.mtzapplier.editor.ThemeEdit
import dev.mtzapplier.editor.ThemePath
import dev.mtzapplier.editor.ThemeProject
import dev.mtzapplier.editor.ThemeValues
import java.io.File

/** Decodes the picture at [uri] and writes it to [path], scaled to [w]×[h] when given. */
fun writePicture(e: ThemeEdit, context: Context, uri: Uri, path: String, w: Int?, h: Int?) {
    val src = Images.decode(context, uri)
    val scaled = when {
        w == null || h == null -> src
        w >= 720 || h >= 720 -> Images.cover(src, w, h)
        else -> Images.fit(src, w, h)
    }
    e.write(path, Images.encodeFor(path, scaled))
}

/** Copies the file at [uri] to [path] as is. */
fun writeFile(e: ThemeEdit, context: Context, uri: Uri, path: String) {
    val bytes = checkNotNull(context.contentResolver.openInputStream(uri)) { "couldn't open the file" }.use { it.readBytes() }
    e.write(path, bytes)
}

/** Everything a section screen shows, read in one go. */
private class SectionState(val values: Map<Pair<String, Boolean>, ThemeValues>, val files: Map<String, File?>, val hidden: Set<String>)

private val SOUND_EXTS = listOf("mp3", "ogg", "m4a", "wav", "flac", "aac")

private fun soundFile(p: ThemeProject, base: String): File? = SOUND_EXTS.map { p.file("$base.$it") }.firstOrNull { it.isFile }

/** A screen built from a [Section]: colors, sizes, switches, pictures, sounds and files. */
@Composable
fun SectionScreen(section: Section) {
    var dark by rememberSaveable { mutableStateOf(false) }
    val state by rememberRead(section.key, dark) { p ->
        val components = section.groups.flatMap { g -> g.fields }.mapNotNull {
            when (it) { is Field.Color -> it.component; is Field.Dimen -> it.component; is Field.Bool -> it.component; else -> null }
        }.toSet()
        val values = components.flatMap { c -> listOf(c to false, c to true) }.associateWith { (c, d) -> ThemeValues.parse(p.readText(ThemeValues.path(c, d))) }
        val files = HashMap<String, File?>()
        val hidden = HashSet<String>()
        for (g in section.groups) for (f in g.fields) when (f) {
            is Field.Image -> files[f.path] = p.file(f.path).takeIf { it.isFile }
            is Field.File -> files[f.path] = p.file(f.path).takeIf { it.isFile }
            is Field.Sound -> files[f.path] = soundFile(p, f.path)
            is Field.Hide -> if (p.exists(f.path) && Images.isTransparent(p.read(f.path))) hidden += f.path
            else -> Unit
        }
        SectionState(values, files, hidden)
    }
    EditorScreen(section.title, section.subtitle, part = ThemeParts.of(section)) {
        if (section.darkMode) item { DarkModeSwitch(dark) { dark = it } }
        val s = state ?: return@EditorScreen
        for (group in section.groups) {
            item(key = group.title) {
                Group(group.title, group.note) {
                    group.fields.forEachIndexed { i, f -> FieldRow(f, i, group.fields.size, s, dark) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FieldRow(f: Field, index: Int, count: Int, s: SectionState, dark: Boolean) {
    val vm = LocalEditor.current
    val pickers = LocalPickers.current
    val context = LocalContext.current.applicationContext
    when (f) {
        is Field.Color -> {
            val values = s.values[f.component to dark]
            val current = Maml.color(values?.get("color", f.name))
            var open by remember { mutableStateOf(false) }
            SettingRow(index, count, f.label, current?.let { Maml.hex(it) } ?: "Not set", trailing = { Swatch(current) }, onClick = { open = true })
            if (open) {
                ColorPickerDialog(
                    title = f.label,
                    initial = current,
                    onDismiss = { open = false },
                    onClear = {
                        open = false
                        vm.edit("Reset ${f.label.inSentence()}") { it.values(f.component, dark) { set("color", f.name, null) } }
                    },
                ) { c ->
                    open = false
                    vm.edit("Set ${f.label.inSentence()}") { it.values(f.component, dark) { set("color", f.name, Maml.hex(c)) } }
                }
            }
        }
        is Field.Dimen -> {
            val values = s.values[f.component to dark]
            val stored = values?.get("dimen", f.name)?.removeSuffix("dp")?.removeSuffix("sp")?.toFloatOrNull()
            var v by remember(stored) { mutableFloatStateOf(stored ?: f.default.toFloat()) }
            ListItem(
                supportingContent = {
                    Column {
                        Text(if (stored == null) "System default (${f.default} dp)" else "${v.toInt()} dp")
                        Slider(
                            value = v,
                            onValueChange = { v = it },
                            valueRange = f.range.first.toFloat()..f.range.last.toFloat(),
                            steps = (f.range.last - f.range.first - 1).coerceAtLeast(0),
                            onValueChangeFinished = {
                                vm.edit("Set ${f.label.inSentence()}") { it.values(f.component, dark) { set("dimen", f.name, "${v.toInt()}dp") } }
                            },
                        )
                    }
                },
                trailingContent = if (stored != null) {
                    {
                        IconButton(onClick = { vm.edit("Reset ${f.label.inSentence()}") { it.values(f.component, dark) { set("dimen", f.name, null) } } }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Reset")
                        }
                    }
                } else null,
                shapes = ListItemDefaults.segmentedShapes(index, count),
                colors = editorRowColors(),
            ) { Text(f.label) }
        }
        is Field.Bool -> {
            val stored = s.values[f.component to dark]?.get("bool", f.name)?.toBooleanStrictOrNull()
            val on = stored ?: f.default
            ListItem(
                checked = on,
                onCheckedChange = { c -> vm.edit("${if (c) "Turn on" else "Turn off"} ${f.label.inSentence()}") { it.values(f.component, dark) { set("bool", f.name, if (c == f.default) null else c.toString()) } } },
                trailingContent = { Switch(checked = on, onCheckedChange = null) },
                supportingContent = { Text(if (stored == null) "System default" else "Set by the theme") },
                shapes = ListItemDefaults.segmentedShapes(index, count),
                colors = editorRowColors(),
            ) { Text(f.label) }
        }
        is Field.Image -> {
            val file = s.files[f.path]
            val bmp by rememberBitmap(file, 192)
            var menu by remember { mutableStateOf(false) }
            val pick = {
                pickers.open(IMAGE_TYPES) { uri -> vm.edit("Set ${f.label.inSentence()}") { writePicture(it, context, uri, f.path, f.width, f.height) } }
            }
            Column {
                SettingRow(
                    index, count, f.label,
                    supporting = if (file == null) "Tap to choose a picture" else "${f.width ?: "any"}×${f.height ?: "any"} · ${ThemePath.name(f.path)}",
                    leading = {
                        if (file != null) BitmapImage(bmp, Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)), ContentScale.Crop)
                        else Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null)
                    },
                    trailing = null,
                    onClick = { if (file == null) pick() else menu = true },
                )
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Replace") }, onClick = { menu = false; pick() })
                    DropdownMenuItem(text = { Text("Remove") }, onClick = { menu = false; vm.edit("Remove ${f.label.inSentence()}") { it.delete(f.path) } })
                }
            }
        }
        is Field.Sound -> {
            val file = s.files[f.path]
            SettingRow(
                index, count, f.label,
                supporting = file?.name ?: "Tap to choose a sound",
                leading = { Icon(Icons.Rounded.AudioFile, contentDescription = null) },
                trailing = {
                    Row {
                        if (file != null) {
                            PlayButton(file)
                            IconButton(onClick = { vm.edit("Remove ${f.label.inSentence()}") { e -> soundFiles(e, f.path).forEach { e.delete(it) } } }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Remove")
                            }
                        }
                    }
                },
                onClick = {
                    pickers.open(AUDIO_TYPES) { uri ->
                        val ext = vm.library.displayName(uri)?.substringAfterLast('.', "mp3")?.lowercase()?.takeIf { it in SOUND_EXTS } ?: "mp3"
                        vm.edit("Set ${f.label.inSentence()}") { e ->
                            soundFiles(e, f.path).forEach { e.delete(it) }
                            writeFile(e, context, uri, "${f.path}.$ext")
                        }
                    }
                },
            )
        }
        is Field.File -> {
            val file = s.files[f.path]
            SettingRow(
                index, count, f.label,
                supporting = file?.let { "${it.length() / 1024} KB" } ?: "Tap to choose a file",
                leading = { Icon(Icons.Rounded.UploadFile, contentDescription = null) },
                trailing = if (file != null) {
                    {
                        IconButton(onClick = { vm.edit("Remove ${f.label.inSentence()}") { it.delete(f.path) } }, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Remove")
                        }
                    }
                } else null,
                onClick = { pickers.open(arrayOf(f.mime, "application/octet-stream")) { uri -> vm.edit("Set ${f.label.inSentence()}") { writeFile(it, context, uri, f.path) } } },
            )
        }
        is Field.Hide -> {
            val hidden = f.path in s.hidden
            ListItem(
                checked = hidden,
                onCheckedChange = { c ->
                    vm.edit("${if (c) "Hide" else "Show"} ${f.label.inSentence()}") { e -> if (c) e.write(f.path, Images.transparent()) else e.delete(f.path) }
                },
                leadingContent = { Icon(Icons.Rounded.VisibilityOff, contentDescription = null) },
                trailingContent = { Switch(checked = hidden, onCheckedChange = null) },
                supportingContent = { Text(if (hidden) "Hidden" else "Shown") },
                shapes = ListItemDefaults.segmentedShapes(index, count),
                colors = editorRowColors(),
            ) { Text(f.label) }
        }
    }
}

private fun soundFiles(e: ThemeEdit, base: String) = SOUND_EXTS.map { "$base.$it" }.filter { e.project.exists(it) }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlayButton(file: File) {
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(file) { onDispose { player?.release(); player = null } }
    IconButton(
        onClick = {
            val p = player
            if (p != null) {
                p.release(); player = null
            } else {
                player = runCatching {
                    MediaPlayer().apply {
                        setDataSource(file.path)
                        setOnCompletionListener { it.release(); player = null }
                        prepare(); start()
                    }
                }.getOrNull()
            }
        },
        shapes = IconButtonDefaults.shapes(),
    ) { Icon(if (player != null) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, contentDescription = if (player != null) "Stop" else "Play") }
}


/** A label inside a sentence: "Clock" becomes "clock", "NFC" stays "NFC". */
private fun String.inSentence(): String =
    if (length > 1 && this[1].isUpperCase()) this else replaceFirstChar { it.lowercase() }
