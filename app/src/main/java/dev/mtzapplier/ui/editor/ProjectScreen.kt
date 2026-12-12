package dev.mtzapplier.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.DataObject
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.automirrored.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.automirrored.rounded.Rule
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.automirrored.rounded.ViewQuilt
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mtzapplier.MtzFile
import dev.mtzapplier.editor.Catalog
import dev.mtzapplier.editor.EditorRoute
import dev.mtzapplier.editor.Previews
import dev.mtzapplier.editor.ThemeDescription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class PreviewKind(val label: String) { Home("Home"), Lock("Lock screen"), Icons("Icons") }

/** One theme: live previews, before and after, save/share/apply, and every editor. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ProjectScreen() {
    val vm = LocalEditor.current
    val pickers = LocalPickers.current
    val context = LocalContext.current.applicationContext
    val project by vm.project.collectAsStateWithLifecycle()
    val revision by vm.revision.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val p = project ?: return
    val info by rememberRead { ThemeDescription.parse(it.readText(ThemeDescription.FILE)) to it.parts() }
    var kind by rememberSaveable { mutableStateOf(PreviewKind.Home) }
    var compare by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }

    val after by produceState<Bitmap?>(null, revision, kind, p.id) {
        delay(150) // let quick runs of edits settle
        value = withContext(Dispatchers.IO) { render(context, vm, p, kind) }
    }
    val before by produceState<Bitmap?>(null, compare, kind, p.id) {
        value = if (!compare) null else withContext(Dispatchers.IO) { vm.library.original(p)?.let { render(context, vm, it, kind) } }
    }

    val title = info?.first?.get("title") ?: p.title
    EditorScreen(
        title = title,
        subtitle = listOfNotNull(info?.first?.get("designer"), info?.first?.get("version")?.let { "v$it" }).joinToString(" · ").ifEmpty { null },
        actions = {
            IconButton(onClick = { vm.navigate(EditorRoute.Checker) }) { Icon(Icons.AutoMirrored.Rounded.Rule, contentDescription = "Check theme") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, contentDescription = "More") }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Make preview images") }, onClick = { menu = false; vm.navigate(EditorRoute.Previews) })
                    DropdownMenuItem(text = { Text("Combine with another theme") }, onClick = { menu = false; vm.navigate(EditorRoute.Combine) })
                    DropdownMenuItem(text = { Text("Convert for another system") }, onClick = { menu = false; vm.navigate(EditorRoute.Convert) })
                    DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menu = false; vm.duplicate(p.id) })
                }
            }
        },
    ) {
        item {
            EditorCard {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    for (k in PreviewKind.entries) FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(k.label) })
                    FilterChip(
                        selected = compare,
                        onClick = { compare = !compare },
                        label = { Text("Before / after") },
                        leadingIcon = { Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                }
                Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) {
                    BeforeAfter(before = if (compare) before else null, after = after, modifier = Modifier.width(220.dp).aspectRatio(9f / 20f))
                    if (after == null) LoadingIndicator()
                }
                if (compare) {
                    Text(
                        if (before == null) "No original to compare with." else "Drag to compare the original (left) with your edits (right).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally),
                    )
                }
                val h = ButtonDefaults.MediumContainerHeight
                Button(
                    onClick = vm::applyNow,
                    enabled = busy == null,
                    shapes = ButtonDefaults.shapes(),
                    contentPadding = ButtonDefaults.contentPaddingFor(h),
                    modifier = Modifier.padding(top = 16.dp).fillMaxWidth().heightIn(h),
                ) {
                    if (busy != null) LoadingIndicator(Modifier.size(28.dp), color = MaterialTheme.colorScheme.onPrimary)
                    else {
                        Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(h)))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Apply to this phone", style = ButtonDefaults.textStyleFor(h))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                    FilledTonalButton(
                        onClick = { pickers.create(MtzFile.safeFileName(title)) { vm.exportTo(it) } },
                        enabled = busy == null,
                        shapes = ButtonShapes(ButtonGroupDefaults.connectedLeadingButtonShape, ButtonGroupDefaults.connectedLeadingButtonPressShape),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Save .mtz")
                    }
                    FilledTonalButton(
                        onClick = { vm.share() },
                        enabled = busy == null,
                        shapes = ButtonShapes(ButtonGroupDefaults.connectedTrailingButtonShape, ButtonGroupDefaults.connectedTrailingButtonPressShape),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                        Text("Share")
                    }
                }
            }
        }
        val parts = info?.second.orEmpty()
        fun has(vararg names: String) = names.any { n -> parts.any { it == n || it.startsWith(n) } }
        item {
            Hub(
                "Look",
                listOf(
                    HubItem(Icons.Rounded.Info, "Details", "Title, designer, version, system, translations") { vm.navigate(EditorRoute.Details) },
                    HubItem(Icons.Rounded.Wallpaper, "Wallpapers", "Home and lock screen", has("wallpaper")) { vm.navigate(EditorRoute.Section("wallpaper")) },
                    HubItem(Icons.Rounded.Lock, "Lock screen", "Clock, date, depth layer, dark mode", has("lockscreen")) { vm.navigate(EditorRoute.LockScreen) },
                    HubItem(Icons.Rounded.Nightlight, "Always-on display", "Clock and picture on black", has("com.miui.aod")) { vm.navigate(EditorRoute.Aod) },
                    HubItem(Icons.Rounded.Apps, "Icons", "Icon packs, pictures, masks, effects, Monet, dynamic", has("icons")) { vm.navigate(EditorRoute.Icons) },
                    HubItem(Icons.AutoMirrored.Rounded.ViewQuilt, "Launcher", "Labels, folders, drawer, recents", has(Catalog.HOME)) { vm.navigate(EditorRoute.Section("launcher")) },
                    HubItem(Icons.Rounded.Widgets, "Clock widgets", "2×4 and 2×2 home screen clocks", has("clock_")) { vm.navigate(EditorRoute.ClockWidget) },
                    HubItem(Icons.Rounded.Tune, "Status bar & panels", "Shade, Control Center, volume, navigation bar", has(Catalog.SYSTEMUI)) { vm.navigate(EditorRoute.Section("statusbar")) },
                    HubItem(Icons.Rounded.ColorLens, "Colors", "Theme palette, system colors, from the wallpaper", has(Catalog.MIUI)) { vm.navigate(EditorRoute.Colors) },
                    HubItem(Icons.Rounded.AutoAwesome, "Presets", "One-tap looks, and your own") { vm.navigate(EditorRoute.Presets) },
                    HubItem(Icons.Rounded.Fingerprint, "Fingerprint", "Icon and unlock animation") { vm.navigate(EditorRoute.Section("fingerprint")) },
                    HubItem(Icons.Rounded.FontDownload, "Fonts", "System font, weights, font-only themes", has("fonts")) { vm.navigate(EditorRoute.Fonts) },
                    HubItem(Icons.Rounded.MusicNote, "Sounds & boot", "Ringtones, system sounds, boot animation", has("ringtones", "audio", "boots")) { vm.navigate(EditorRoute.Section("sounds")) },
                    HubItem(Icons.Rounded.PhotoLibrary, "Other screens", "Contacts, dialer, Messaging, calls, power menu, apps") { vm.navigate(EditorRoute.Section("apps")) },
                    HubItem(Icons.Rounded.VisibilityOff, "Hide system UI", "Remove status bar icons and elements") { vm.navigate(EditorRoute.Section("hide")) },
                ),
            )
        }
        item {
            Hub(
                "Advanced",
                listOf(
                    HubItem(Icons.Rounded.Folder, "Theme files", "Browse, add, replace and delete any file") { vm.navigate(EditorRoute.Files("")) },
                    HubItem(Icons.Rounded.DataObject, "Theme keys", "Every value in every theme_values.xml") { vm.navigate(EditorRoute.Keys) },
                    HubItem(Icons.AutoMirrored.Rounded.LibraryBooks, "Resource catalogue", "The names themes can change, by app") { vm.navigate(EditorRoute.Catalogue) },
                    HubItem(Icons.Rounded.Code, "MAML code", "Lock screen code with a live preview") { vm.navigate(EditorRoute.MamlFile(dev.mtzapplier.editor.LockscreenSpec.MANIFEST)) },
                    HubItem(Icons.Rounded.Image, "Nine-patch & XML", "Open a .9.png or .xml from Theme files") { vm.navigate(EditorRoute.Files("")) },
                ),
            )
        }
        item {
            Hub(
                "Tools",
                listOf(
                    HubItem(Icons.AutoMirrored.Rounded.Rule, "Theme checker", "Test against the theme rules before export") { vm.navigate(EditorRoute.Checker) },
                    HubItem(Icons.Rounded.PhotoLibrary, "Preview images", "Make the store previews from your edits") { vm.navigate(EditorRoute.Previews) },
                    HubItem(Icons.AutoMirrored.Rounded.CallMerge, "Combine themes", "Take parts from another theme") { vm.navigate(EditorRoute.Combine) },
                    HubItem(Icons.Rounded.AccessTime, "Convert", "For another MIUI or HyperOS version") { vm.navigate(EditorRoute.Convert) },
                ),
            )
        }
    }
}

private fun render(context: android.content.Context, vm: dev.mtzapplier.editor.EditorViewModel, p: dev.mtzapplier.editor.ThemeProject, kind: PreviewKind): Bitmap {
    val apps = kotlinx.coroutines.runBlocking { vm.apps() }
    return when (kind) {
        PreviewKind.Home -> Previews.home(context, p, apps, 540, 1200)
        PreviewKind.Lock -> Previews.lock(p, 540, 1200)
        PreviewKind.Icons -> Previews.icons(context, p, apps, 540, 1200)
    }
}

/** Two pictures with a draggable divider: [before] on the left, [after] on the right. */
@Composable
fun BeforeAfter(before: Bitmap?, after: Bitmap?, modifier: Modifier) {
    var split by remember { mutableFloatStateOf(0.5f) }
    BoxWithConstraints(modifier.clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        val w = constraints.maxWidth.toFloat()
        val fullWidth = maxWidth
        BitmapImage(after, Modifier.fillMaxSize(), ContentScale.Crop)
        if (before != null) {
            Box(
                Modifier.fillMaxHeight().width(fullWidth * split).clip(RoundedCornerShape(0.dp)),
            ) {
                BitmapImage(before, Modifier.width(fullWidth).fillMaxHeight(), ContentScale.Crop)
            }
            Box(
                Modifier
                    .offset { IntOffset((w * split).roundToInt() - 2, 0) }
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(Color.White),
            )
            Box(
                Modifier
                    .offset { IntOffset((w * split).roundToInt() - 20.dp.roundToPx(), 0) }
                    .align(Alignment.CenterStart)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.SwapHoriz, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp)) }
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectHorizontalDragGestures { change, drag ->
                        change.consume()
                        split = (split + drag / w).coerceIn(0f, 1f)
                    }
                },
            )
        }
    }
}

data class HubItem(val icon: ImageVector, val title: String, val subtitle: String, val active: Boolean = false, val onClick: () -> Unit)

@Composable
fun Hub(title: String, items: List<HubItem>) {
    Group(title) {
        items.forEachIndexed { i, item ->
            SettingRow(
                i, items.size, item.title, item.subtitle,
                leading = {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape)
                            .background(if (item.active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(item.icon, contentDescription = null, tint = if (item.active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                    }
                },
                onClick = item.onClick,
            )
        }
    }
}
