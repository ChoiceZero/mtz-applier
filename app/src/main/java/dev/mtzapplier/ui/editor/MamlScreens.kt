package dev.mtzapplier.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mtzapplier.ui.ExpressiveTextField
import dev.mtzapplier.editor.ThemeParts
import dev.mtzapplier.editor.AodSpec
import dev.mtzapplier.editor.Catalog
import dev.mtzapplier.editor.ClockStyle
import dev.mtzapplier.editor.ClockWidgetSpec
import dev.mtzapplier.editor.EditorRoute
import dev.mtzapplier.editor.Images
import dev.mtzapplier.editor.LockscreenSpec
import dev.mtzapplier.editor.Maml
import dev.mtzapplier.editor.MamlRenderer
import dev.mtzapplier.editor.ThemePath
import dev.mtzapplier.editor.ThemeProject
import dev.mtzapplier.editor.Xml
import dev.mtzapplier.editor.lockscreenSpecOf
import dev.mtzapplier.editor.toProps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Renders MAML [xml] the way the theme would show it, with pictures from [dir] in [p]. */
private fun renderMaml(p: ThemeProject?, xml: String, dir: String, w: Int, h: Int, wallpaperPath: String = Catalog.LOCK_WALLPAPER, extra: Map<String, Bitmap> = emptyMap()): Pair<Bitmap?, String?> {
    val root = try {
        Maml.parse(xml)
    } catch (e: Xml.Invalid) {
        return null to (e.message ?: "not well-formed XML")
    }
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    c.drawColor(0xFF202330.toInt())
    val wallpaper = p?.let { Images.decode(it.file(wallpaperPath), 1600) ?: Images.decode(it.file(Catalog.WALLPAPER), 1600) }
    MamlRenderer({ src -> extra[src] ?: p?.let { Images.decode(it.file("$dir/$src"), 1600) } }, wallpaper).render(root, c, w, h)
    return out to null
}

/** The lock screen builder: clock, date, dim, depth layer, message and dark mode clock. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LockScreenEditor() {
    val vm = LocalEditor.current
    val pickers = LocalPickers.current
    val context = LocalContext.current.applicationContext
    val project by vm.project.collectAsStateWithLifecycle()
    val revision by vm.revision.collectAsStateWithLifecycle()
    val saved by rememberRead { lockscreenSpecOf(it.metaProps("lockscreen")) to it.exists(LockscreenSpec.MANIFEST) }
    var spec by remember(saved) { mutableStateOf(saved?.first ?: LockscreenSpec()) }
    var dark by rememberSaveable { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) }
    val preview by produceState<Bitmap?>(null, spec, dark, revision) {
        delay(80)
        value = withContext(Dispatchers.IO) { renderMaml(project, spec.toManifest(dark), "lockscreen/advance", 540, 1200).first }
    }
    EditorScreen("Lock screen", "Build a lock screen; save to put it in the theme", part = ThemeParts.lockScreen) {
        item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                BitmapImage(preview, Modifier.width(200.dp).aspectRatio(9f / 20f).clip(RoundedCornerShape(28.dp)))
            }
        }
        item { DarkModeSwitch(dark) { dark = it } }
        item {
            EditorCard {
                Text("Clock", style = MaterialTheme.typography.titleMedium)
                ChoiceRow(ClockStyle.entries, spec.style, { it.label }) { spec = spec.copy(style = it) }
                LabeledSlider("Size", spec.clockSize.toFloat(), 80f..320f, display = "${spec.clockSize}") { spec = spec.copy(clockSize = it.toInt()) }
                LabeledSlider("Height", spec.clockTop.toFloat(), 5f..60f, display = "${spec.clockTop} %") { spec = spec.copy(clockTop = it.toInt()) }
                SwitchLine("24-hour clock", spec.use24h) { spec = spec.copy(use24h = it) }
                ColorLine(if (dark) "Clock color in dark mode" else "Clock color", if (dark) spec.darkClockColor ?: spec.clockColor else spec.clockColor) { picking = if (dark) "darkClock" else "clock" }
            }
        }
        item {
            EditorCard {
                Text("Date and message", style = MaterialTheme.typography.titleMedium)
                SwitchLine("Show the date", spec.showDate) { spec = spec.copy(showDate = it) }
                ExpressiveTextField(spec.dateFormat, { spec = spec.copy(dateFormat = it) }, label = { Text("Date format") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ColorLine("Date color", spec.dateColor) { picking = "date" }
                ExpressiveTextField(spec.message, { spec = spec.copy(message = it) }, label = { Text("Message (owner info)") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
        item {
            EditorCard {
                Text("Wallpaper and depth", style = MaterialTheme.typography.titleMedium)
                LabeledSlider("Dim the wallpaper", spec.dim.toFloat(), 0f..80f, display = "${spec.dim} %") { spec = spec.copy(dim = it.toInt()) }
                SwitchLine("Depth layer over the clock", spec.depthLayer) { spec = spec.copy(depthLayer = it) }
                Text(
                    "The depth layer is a picture with a transparent background (the subject of your wallpaper, cut out) drawn over the clock.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
                    FilledTonalButton(onClick = {
                        pickers.open(IMAGE_TYPES) { uri -> vm.edit("Set lock wallpaper") { writePicture(it, context, uri, Catalog.LOCK_WALLPAPER, 1080, 2400) } }
                    }, shapes = ButtonDefaults.shapes()) { Text("Lock wallpaper") }
                    FilledTonalButton(onClick = {
                        pickers.open(IMAGE_TYPES) { uri ->
                            spec = spec.copy(depthLayer = true)
                            vm.edit("Set depth layer") { it.write(LockscreenSpec.DEPTH_PATH, Images.png(Images.cover(Images.decode(context, uri), 1080, 2400))) }
                        }
                    }, shapes = ButtonDefaults.shapes()) { Text("Depth picture") }
                }
            }
        }
        item {
            val h = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = {
                    val s = spec
                    vm.edit("Save lock screen") { e ->
                        e.writeText(LockscreenSpec.MANIFEST, s.toManifest())
                        if (s.darkClockColor != null) e.writeText(LockscreenSpec.DARK_MANIFEST, s.toManifest(dark = true)) else e.delete(LockscreenSpec.DARK_MANIFEST)
                        if (!s.depthLayer) e.delete(LockscreenSpec.DEPTH_PATH)
                        e.project.setMetaProps("lockscreen", s.toProps())
                    }
                },
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.contentPaddingFor(h),
                modifier = Modifier.fillMaxWidth().heightIn(h),
            ) {
                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(h)))
                Text("Save lock screen", style = ButtonDefaults.textStyleFor(h), modifier = Modifier.padding(start = 8.dp))
            }
        }
        item {
            Group("More") {
                SettingRow(0, 3, "Edit the code", "Change the MAML by hand, with a live preview", leading = { Icon(Icons.Rounded.Code, null) }, onClick = { vm.navigate(EditorRoute.MamlFile(LockscreenSpec.MANIFEST)) })
                SettingRow(1, 3, "Lock screen files", "Pictures and code in lockscreen/", onClick = { vm.navigate(EditorRoute.Files("lockscreen")) })
                SettingRow(2, 3, "Remove the lock screen", if (saved?.second == true) "Use the system's lock screen again" else "The theme has none", trailing = null, onClick = {
                    vm.edit("Remove lock screen") { it.delete("lockscreen") }
                })
            }
        }
    }
    picking?.let { which ->
        val initial = when (which) { "clock" -> spec.clockColor; "darkClock" -> spec.darkClockColor ?: spec.clockColor; else -> spec.dateColor }
        ColorPickerDialog("Color", initial, onDismiss = { picking = null }, onClear = if (which == "darkClock") ({ spec = spec.copy(darkClockColor = null); picking = null }) else null) { c ->
            spec = when (which) { "clock" -> spec.copy(clockColor = c); "darkClock" -> spec.copy(darkClockColor = c); else -> spec.copy(dateColor = c) }
            picking = null
        }
    }
}

@Composable
fun SwitchLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun ColorLine(label: String, color: Int?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        IconButton(onClick = onClick) { Swatch(color, size = 32.dp) }
    }
}

/** The always-on display builder. */
@Composable
fun AodEditor() {
    val vm = LocalEditor.current
    val pickers = LocalPickers.current
    val context = LocalContext.current.applicationContext
    val project by vm.project.collectAsStateWithLifecycle()
    val revision by vm.revision.collectAsStateWithLifecycle()
    var spec by remember { mutableStateOf(AodSpec()) }
    var picking by remember { mutableStateOf(false) }
    val preview by produceState<Bitmap?>(null, spec, revision) {
        value = withContext(Dispatchers.IO) { renderMaml(project, spec.toManifest(), ThemePath.parent(AodSpec.MANIFEST), 540, 1200).first }
    }
    EditorScreen("Always-on display", "A clock and date on black, with an optional picture", part = ThemeParts.aod) {
        item {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                BitmapImage(preview, Modifier.width(200.dp).aspectRatio(9f / 20f).clip(RoundedCornerShape(28.dp)))
            }
        }
        item {
            EditorCard {
                LabeledSlider("Clock size", spec.clockSize.toFloat(), 80f..260f, display = "${spec.clockSize}") { spec = spec.copy(clockSize = it.toInt()) }
                SwitchLine("24-hour clock", spec.use24h) { spec = spec.copy(use24h = it) }
                SwitchLine("Show the date", spec.showDate) { spec = spec.copy(showDate = it) }
                ColorLine("Color", spec.clockColor) { picking = true }
                SwitchLine("Picture", spec.image) { spec = spec.copy(image = it) }
                FilledTonalButton(onClick = {
                    pickers.open(IMAGE_TYPES) { uri ->
                        spec = spec.copy(image = true)
                        vm.edit("Set AOD picture") { it.write(AodSpec.IMAGE_PATH, Images.png(Images.fit(Images.decode(context, uri), 540, 540))) }
                    }
                }, shapes = ButtonDefaults.shapes()) { Text("Choose picture") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { val s = spec; vm.edit("Save always-on display") { e -> e.writeText(AodSpec.MANIFEST, s.toManifest()); if (!s.image) e.delete(AodSpec.IMAGE_PATH) } }, shapes = ButtonDefaults.shapes()) { Text("Save") }
                FilledTonalButton(onClick = { vm.edit("Remove always-on display") { it.delete("com.miui.aod") } }, shapes = ButtonDefaults.shapes()) { Text("Remove") }
            }
        }
    }
    if (picking) ColorPickerDialog("Color", spec.clockColor, onDismiss = { picking = false }) { spec = spec.copy(clockColor = it); picking = false }
}

/** Home screen clock widgets (`clock_2x4`, `clock_2x2`) in MAML. */
@Composable
fun ClockWidgetEditor() {
    val vm = LocalEditor.current
    var spec by remember { mutableStateOf(ClockWidgetSpec()) }
    var picking by remember { mutableStateOf<String?>(null) }
    val existing by rememberRead { p -> listOf("2x4", "2x2").filter { p.exists("clock_$it/manifest.xml") } }
    val preview by produceState<Bitmap?>(null, spec) {
        value = withContext(Dispatchers.IO) {
            val w = if (spec.size == "2x4") 1000 else 480
            renderMaml(null, spec.toManifest().replace("screenWidth=\"1080\"", "screenWidth=\"$w\""), "", w / 2, 240).first
        }
    }
    EditorScreen("Clock widgets", "Clocks for the home screen", part = ThemeParts.clockWidgets) {
        item {
            EditorCard {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    BitmapImage(preview, Modifier.fillMaxWidth(if (spec.size == "2x4") 1f else 0.5f).aspectRatio(if (spec.size == "2x4") 1000f / 480f else 1f).clip(RoundedCornerShape(24.dp)))
                }
                ChoiceRow(listOf("2x4", "2x2"), spec.size, { "$it widget" }) { spec = spec.copy(size = it) }
                SwitchLine("24-hour clock", spec.use24h) { spec = spec.copy(use24h = it) }
                SwitchLine("Show the date", spec.showDate) { spec = spec.copy(showDate = it) }
                ColorLine("Text", spec.color) { picking = "fg" }
                ColorLine("Background", spec.background) { picking = "bg" }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { val s = spec; vm.edit("Save ${s.size} clock") { it.writeText(s.manifestPath, s.toManifest()) } }, shapes = ButtonDefaults.shapes()) { Text("Save ${spec.size} clock") }
            }
        }
        item {
            Group("In the theme") {
                val list = existing.orEmpty()
                if (list.isEmpty()) Text("No clock widgets yet.", modifier = Modifier.padding(horizontal = 8.dp))
                list.forEachIndexed { i, s ->
                    SettingRow(i, list.size, "$s clock", "Tap to remove", trailing = null, onClick = { vm.edit("Remove $s clock") { it.delete("clock_$s") } })
                }
            }
        }
    }
    picking?.let { which ->
        ColorPickerDialog("Color", if (which == "fg") spec.color else spec.background, onDismiss = { picking = null }) { c ->
            spec = if (which == "fg") spec.copy(color = c) else spec.copy(background = c); picking = null
        }
    }
}

/** A MAML code editor with a live preview. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MamlEditor(path: String) {
    val vm = LocalEditor.current
    val project by vm.project.collectAsStateWithLifecycle()
    val revision by vm.revision.collectAsStateWithLifecycle()
    val saved by rememberRead(path) { it.readText(path) }
    var text by remember(saved) { mutableStateOf(saved ?: LockscreenSpec().toManifest()) }
    var result by remember { mutableStateOf<Pair<Bitmap?, String?>>(null to null) }
    LaunchedEffect(text) {
        delay(300)
        result = withContext(Dispatchers.IO) { renderMaml(project, text, ThemePath.parent(path), 540, 1200) }
    }
    EditorScreen("MAML code", path) {
        item {
            Row(verticalAlignment = Alignment.Top) {
                BitmapImage(result.first, Modifier.width(140.dp).aspectRatio(9f / 20f).clip(RoundedCornerShape(20.dp)))
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text("Live preview", style = MaterialTheme.typography.titleMedium)
                    Text(
                        result.second?.let { "Error: $it" } ?: "Shows Image, Text, DateTime, Rectangle, Circle, Group and Wallpaper, with #screen_width and #screen_height.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (result.second != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = { val t = text; vm.edit("Save MAML") { it.writeText(path, t) } },
                        enabled = result.second == null && text != saved,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.padding(top = 12.dp),
                    ) { Text("Save") }
                }
            }
        }
        item {
            ExpressiveTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth().heightIn(min = 400.dp),
            )
        }
    }
}
