package dev.mtzapplier.ui.editor

import android.graphics.Bitmap
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.automirrored.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.mtzapplier.ui.ExpressiveTextField
import dev.mtzapplier.editor.Catalog
import dev.mtzapplier.editor.EditorRoute
import dev.mtzapplier.editor.ImageInfo
import dev.mtzapplier.editor.Images
import dev.mtzapplier.editor.Maml
import dev.mtzapplier.editor.NinePatch
import dev.mtzapplier.editor.NinePatchMarkers
import dev.mtzapplier.editor.ThemePath
import dev.mtzapplier.editor.ThemeValues
import dev.mtzapplier.editor.Xml
import java.io.File

/** A file browser over the whole theme: open, add, replace, rename and delete anything. */
@Composable
fun FilesScreen(dir: String) {
    val vm = LocalEditor.current
    val pickers = LocalPickers.current
    val context = LocalContext.current.applicationContext
    val entries by rememberRead(dir) { p ->
        val f = if (dir.isEmpty()) p.root else p.file(dir)
        f.listFiles()?.sortedWith(compareBy<File>({ !it.isDirectory }, { it.name.lowercase() })).orEmpty()
    }
    var newFolder by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var viewing by remember { mutableStateOf<String?>(null) }
    fun child(name: String) = if (dir.isEmpty()) name else "$dir/$name"
    EditorScreen(
        title = if (dir.isEmpty()) "Theme files" else ThemePath.name(dir),
        subtitle = if (dir.isEmpty()) "Folders here are packed as nested zips, except wallpaper, preview, fonts, ringtones, boots and audio" else dir,
        actions = {
            IconButton(onClick = {
                pickers.open(ANY_TYPES) { uri ->
                    val name = vm.library.displayName(uri)?.let { runCatching { ThemePath.clean(it.substringAfterLast('/')) }.getOrNull() } ?: "file"
                    vm.edit("Add $name") { writeFile(it, context, uri, child(name)) }
                }
            }) { Icon(Icons.AutoMirrored.Rounded.NoteAdd, contentDescription = "Add a file") }
            IconButton(onClick = { newFolder = true }) { Icon(Icons.Rounded.CreateNewFolder, contentDescription = "New folder") }
        },
    ) {
        val list = entries ?: return@EditorScreen
        if (list.isEmpty()) item { Text("Empty folder.", modifier = Modifier.padding(8.dp)) }
        items(list, key = { it.path }) { f ->
            val path = child(f.name)
            FileRow(
                f,
                onOpen = {
                    when {
                        f.isDirectory -> vm.navigate(EditorRoute.Files(path))
                        f.name.endsWith(".9.png") -> vm.navigate(EditorRoute.NinePatchFile(path))
                        f.name == "manifest.xml" -> vm.navigate(EditorRoute.MamlFile(path))
                        ImageInfo.isText(f.name) -> vm.navigate(EditorRoute.TextFile(path))
                        ImageInfo.isPicture(f.name) -> viewing = path
                        else -> vm.message("${f.name}: ${f.length() / 1024} KB. Use the menu to replace or delete it.")
                    }
                },
                onReplace = { pickers.open(ANY_TYPES) { uri -> vm.edit("Replace ${f.name}") { writeFile(it, context, uri, path) } } },
                onRename = { renaming = path },
                onDelete = { vm.edit("Delete ${f.name}") { it.delete(path) } },
                onNinePatch = if (f.isFile && f.name.endsWith(".png") && !f.name.endsWith(".9.png")) ({
                    vm.edit("Make ${f.name} a nine-patch") { e ->
                        val b = Images.decode(f.readBytes(), 4096) ?: error("not a picture")
                        val px = NinePatch.addBorder(Images.pixels(b), b.width, b.height)
                        val out = Bitmap.createBitmap(b.width + 2, b.height + 2, Bitmap.Config.ARGB_8888)
                        out.setPixels(px, 0, b.width + 2, 0, 0, b.width + 2, b.height + 2)
                        val target = path.removeSuffix(".png") + ".9.png"
                        e.write(target, Images.png(out))
                        e.delete(path)
                    }
                }) else null,
            )
        }
    }
    if (newFolder) NameDialog("New folder", "", onDismiss = { newFolder = false }) { name ->
        newFolder = false
        // A folder exists once it has a file; start it with an empty theme_values.xml.
        vm.edit("New folder $name") { it.writeText("${child(name)}/${ThemeValues.FILE}", ThemeValues().toXml()) }
    }
    renaming?.let { path ->
        NameDialog("Rename", ThemePath.name(path), onDismiss = { renaming = null }) { name ->
            renaming = null
            vm.edit("Rename to $name") { it.move(path, child(name)) }
        }
    }
    viewing?.let { path -> PictureDialog(path) { viewing = null } }
}

@Composable
private fun FileRow(f: File, onOpen: () -> Unit, onReplace: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit, onNinePatch: (() -> Unit)?) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val thumb by rememberBitmap(f.takeIf { it.isFile && ImageInfo.isPicture(it.name) }, 96)
    Box {
        Surface(onClick = onOpen, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (thumb != null) {
                    BitmapImage(thumb, Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)), ContentScale.Fit)
                } else {
                    val icon = when {
                        f.isDirectory && f.parentFile?.name == "theme" && f.name !in dev.mtzapplier.editor.ThemeArchive.FOLDERS -> Icons.Rounded.FolderZip
                        f.isDirectory -> Icons.Rounded.Folder
                        ImageInfo.isText(f.name) -> Icons.Rounded.Description
                        ImageInfo.isPicture(f.name) -> Icons.Rounded.Image
                        else -> Icons.AutoMirrored.Rounded.InsertDriveFile
                    }
                    Icon(icon, contentDescription = null, modifier = Modifier.size(40.dp).padding(8.dp))
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(f.name, style = MaterialTheme.typography.bodyLarge)
                    val detail = if (f.isDirectory) {
                        val n = f.walkTopDown().count { it.isFile }
                        val count = if (n == 1) "1 file" else "$n files"
                        Catalog.componentLabel(f.name).takeIf { it != f.name }?.let { "$it · $count" } ?: count
                    } else Formatter.formatShortFileSize(context, f.length())
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More for ${f.name}") }
            }
        }
        DropdownMenu(menu, onDismissRequest = { menu = false }) {
            if (f.isFile) DropdownMenuItem(text = { Text("Replace") }, onClick = { menu = false; onReplace() })
            DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
            if (onNinePatch != null) DropdownMenuItem(text = { Text("Make nine-patch") }, onClick = { menu = false; onNinePatch() })
            DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; onDelete() })
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val valid = runCatching { ThemePath.clean(name) }.isSuccess && '/' !in name
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { ExpressiveTextField(name, { name = it.trim() }, singleLine = true, isError = !valid, label = { Text("Name") }) },
        confirmButton = { TextButton(enabled = valid, onClick = { onDone(name) }) { Text("Done") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun PictureDialog(path: String, onDismiss: () -> Unit) {
    val bmp by rememberRead(path) { Images.decode(it.file(path), 1600) }
    val size by rememberRead(path) { p -> p.read(path)?.let { ImageInfo.size(it) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(ThemePath.name(path)) },
        text = {
            Column {
                BitmapImage(bmp, Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(16.dp)), ContentScale.Fit)
                size?.let { Text("${it.first} × ${it.second}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp)) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** An XML and text editor, which checks XML before saving. */
@Composable
fun TextFileScreen(path: String) {
    val vm = LocalEditor.current
    val saved by rememberRead(path) { it.readText(path) }
    var text by remember(saved) { mutableStateOf(saved.orEmpty()) }
    val problem = if (path.endsWith(".xml") && text.isNotBlank()) Xml.problem(text) else null
    EditorScreen(ThemePath.name(path), path) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    problem?.let { "XML error: $it" } ?: if (text != saved) "Unsaved changes" else "Saved",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(onClick = { text = saved.orEmpty() }, enabled = text != saved, shapes = ButtonDefaults.shapes()) { Text("Revert") }
                Button(onClick = { val t = text; vm.edit("Edit ${ThemePath.name(path)}") { it.writeText(path, t) } }, enabled = text != saved && problem == null, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(start = 8.dp)) { Text("Save") }
            }
        }
        item {
            ExpressiveTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth().heightIn(min = 480.dp),
            )
        }
    }
}

/** Every theme value of every component, light and dark, with add, edit and delete. */
@Composable
fun KeysScreen() {
    val vm = LocalEditor.current
    val all by rememberRead { p ->
        p.files().filter { ThemePath.name(it) == ThemeValues.FILE }.associateWith { ThemeValues.parse(p.readText(it)) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<KeyEdit?>(null) }
    EditorScreen("Theme keys", "Values in theme_values.xml, per app") {
        item {
            ExpressiveTextField(query, { query = it }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, placeholder = { Text("Search keys") }, singleLine = true, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth())
        }
        item {
            FilledTonalButton(onClick = { editing = KeyEdit(Catalog.SYSTEMUI, false, "color", "", "") }, shapes = ButtonDefaults.shapes()) { Text("Add a key") }
        }
        for ((file, values) in all.orEmpty()) {
            val component = file.substringBefore('/')
            val dark = "/nightmode/" in file
            val shown = values.items.filter { query.isBlank() || it.name.contains(query, true) || it.value.contains(query, true) }
            if (shown.isEmpty()) continue
            item(key = file) {
                Group(Catalog.componentLabel(component) + if (dark) " · dark" else "", file) {
                    shown.forEachIndexed { i, v ->
                        SettingRow(
                            i, shown.size, v.name, "${v.type} · ${v.value}",
                            trailing = { if (v.type == "color") Swatch(Maml.color(v.value), size = 28.dp) },
                            onClick = { editing = KeyEdit(component, dark, v.type, v.name, v.value, existing = true) },
                        )
                    }
                }
            }
        }
    }
    editing?.let { k -> KeyDialog(k, onDismiss = { editing = null }) { editing = null } }
}

data class KeyEdit(val component: String, val dark: Boolean, val type: String, val name: String, val value: String, val existing: Boolean = false)

@Composable
fun KeyDialog(k: KeyEdit, onDismiss: () -> Unit, onDone: () -> Unit) {
    val vm = LocalEditor.current
    var component by remember { mutableStateOf(k.component) }
    var type by remember { mutableStateOf(k.type) }
    var name by remember { mutableStateOf(k.name) }
    var value by remember { mutableStateOf(k.value) }
    var dark by remember { mutableStateOf(k.dark) }
    var picking by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (k.existing) k.name else "Add a key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!k.existing) {
                    ExpressiveTextField(component, { component = it.trim() }, label = { Text("App (component)") }, singleLine = true)
                    ChoiceRow(listOf("color", "dimen", "bool", "integer", "string", "drawable"), type, { it }) { type = it }
                    ExpressiveTextField(name, { name = it.trim() }, label = { Text("Name") }, singleLine = true)
                    SwitchLine("Dark mode", dark) { dark = it }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ExpressiveTextField(value, { value = it }, label = { Text("Value") }, singleLine = true, modifier = Modifier.weight(1f))
                    if (type == "color") IconButton(onClick = { picking = true }) { Swatch(Maml.color(value), size = 32.dp) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && component.isNotBlank() && runCatching { ThemePath.clean(component) }.isSuccess, onClick = {
                val c = component; val d = dark; val t = type; val n = name; val v = value
                vm.edit("Set $n") { it.values(c, d) { set(t, n, v) } }
                onDone()
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (k.existing) TextButton(onClick = { vm.edit("Delete ${k.name}") { it.values(k.component, k.dark) { set(k.type, k.name, null) } }; onDone() }) { Text("Delete") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
    if (picking) ColorPickerDialog(name, Maml.color(value), onDismiss = { picking = false }) { value = Maml.hex(it); picking = false }
}

/** The names themes can change, by app; tap one to set it. */
@Composable
fun CatalogueScreen() {
    val vm = LocalEditor.current
    val pickers = LocalPickers.current
    val context = LocalContext.current.applicationContext
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<KeyEdit?>(null) }
    val inTheme by rememberRead { p -> Catalog.entries.filter { e -> if (e.kind == "file") p.exists(e.name.replace("<package>", "_")) else ThemeValues.parse(p.readText(ThemeValues.path(e.component)))[e.kind, e.name] != null }.map { it.name }.toSet() }
    EditorScreen("Resource catalogue", "${Catalog.entries.size} names the editors know") {
        item {
            ExpressiveTextField(query, { query = it }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, placeholder = { Text("Search names") }, singleLine = true, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth())
        }
        val groups = Catalog.entries.filter { query.isBlank() || it.name.contains(query, true) || it.label.contains(query, true) }.groupBy { it.component }
        for ((component, list) in groups) {
            item(key = component) {
                Group(Catalog.componentLabel(component), component) {
                    list.forEachIndexed { i, e ->
                        val set = e.name in inTheme.orEmpty()
                        SettingRow(i, list.size, e.name, e.label + if (set) " · in this theme" else "", trailing = null, onClick = {
                            when {
                                e.kind != "file" -> editing = KeyEdit(e.component, false, e.kind, e.name, "", existing = false)
                                "<package>" in e.name -> vm.navigate(EditorRoute.IconApps)
                                e.name.endsWith(".png") || e.name.endsWith(".jpg") -> pickers.open(IMAGE_TYPES) { uri -> vm.edit("Set ${ThemePath.name(e.name)}") { writePicture(it, context, uri, e.name, null, null) } }
                                e.name.endsWith("manifest.xml") -> vm.navigate(EditorRoute.MamlFile(e.name))
                                else -> pickers.open(ANY_TYPES) { uri -> vm.edit("Set ${ThemePath.name(e.name)}") { writeFile(it, context, uri, e.name) } }
                            }
                        })
                    }
                }
            }
        }
    }
    editing?.let { k -> KeyDialog(k.copy(existing = false), onDismiss = { editing = null }) { editing = null } }
}

/** Edits the stretch and content markers of a `.9.png`. */
@Composable
fun NinePatchScreen(path: String) {
    val vm = LocalEditor.current
    val loaded by rememberRead(path) { p ->
        val b = Images.decode(p.file(path), 4096) ?: return@rememberRead null
        val m = NinePatch.read(Images.pixels(b), b.width, b.height)
        b to m
    }
    val (bmp, saved) = loaded ?: (null to null)
    val cw = (bmp?.width ?: 3) - 2
    val ch = (bmp?.height ?: 3) - 2
    fun range(r: IntRange?, max: Int) = (r?.first ?: 0).toFloat()..((r?.last ?: (max - 1)).toFloat())
    var sx by remember(saved) { mutableStateOf(range(saved?.stretchX?.firstOrNull(), cw)) }
    var sy by remember(saved) { mutableStateOf(range(saved?.stretchY?.firstOrNull(), ch)) }
    var px by remember(saved) { mutableStateOf(range(saved?.paddingX, cw)) }
    var py by remember(saved) { mutableStateOf(range(saved?.paddingY, ch)) }
    EditorScreen("Nine-patch", path) {
        if (bmp == null) {
            item { Text("This picture can't be opened.") }
            return@EditorScreen
        }
        item {
            EditorCard {
                Box(Modifier.fillMaxWidth().aspectRatio(bmp.width.toFloat() / bmp.height.toFloat()).clip(RoundedCornerShape(12.dp))) {
                    val img = remember(bmp) { bmp.asImageBitmap() }
                    Canvas(Modifier.fillMaxSize()) {
                        drawImage(img, srcOffset = IntOffset.Zero, srcSize = IntSize(bmp.width, bmp.height), dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.None)
                        val kx = size.width / bmp.width; val ky = size.height / bmp.height
                        // Stretch areas in pink, content area outlined in blue.
                        drawRect(Color(0x55FF4081), Offset((sx.start + 1) * kx, 0f), Size((sx.endInclusive - sx.start + 1) * kx, size.height))
                        drawRect(Color(0x55FF4081), Offset(0f, (sy.start + 1) * ky), Size(size.width, (sy.endInclusive - sy.start + 1) * ky))
                        drawRect(Color(0xFF2979FF), Offset((px.start + 1) * kx, (py.start + 1) * ky), Size((px.endInclusive - px.start + 1) * kx, (py.endInclusive - py.start + 1) * ky), style = androidx.compose.ui.graphics.drawscope.Stroke(3f))
                    }
                }
                Text("${cw}×$ch px. Pink: what stretches. Blue: where content goes.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
        }
        item {
            EditorCard {
                RangeLine("Stretch, horizontal", sx, cw) { sx = it }
                RangeLine("Stretch, vertical", sy, ch) { sy = it }
                RangeLine("Content, horizontal", px, cw) { px = it }
                RangeLine("Content, vertical", py, ch) { py = it }
                Button(onClick = {
                    val m = NinePatchMarkers(
                        listOf(sx.start.toInt()..sx.endInclusive.toInt()), listOf(sy.start.toInt()..sy.endInclusive.toInt()),
                        px.start.toInt()..px.endInclusive.toInt(), py.start.toInt()..py.endInclusive.toInt(),
                    )
                    vm.edit("Edit nine-patch") { e ->
                        val b = Images.decode(e.project.file(path), 4096) ?: error("can't open it")
                        val pixels = Images.pixels(b)
                        NinePatch.write(pixels, b.width, b.height, m)
                        val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
                        out.setPixels(pixels, 0, b.width, 0, 0, b.width, b.height)
                        e.write(path, Images.png(out))
                    }
                }, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp)) { Text("Save markers") }
            }
        }
    }
}

@Composable
private fun RangeLine(label: String, value: ClosedFloatingPointRange<Float>, max: Int, onChange: (ClosedFloatingPointRange<Float>) -> Unit) {
    Column {
        Row {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            Text("${value.start.toInt()}–${value.endInclusive.toInt()}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        RangeSlider(value = value, onValueChange = onChange, valueRange = 0f..(max - 1).coerceAtLeast(1).toFloat())
    }
}

