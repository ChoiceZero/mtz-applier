package dev.mtzapplier.ui.editor

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mtzapplier.ui.ExpressiveTextField
import dev.mtzapplier.editor.EditorViewModel
import dev.mtzapplier.editor.Images
import dev.mtzapplier.editor.Maml
import dev.mtzapplier.editor.ThemePart
import dev.mtzapplier.editor.ThemeProject
import dev.mtzapplier.ui.LocalNavBarSpace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The editor's view model, for every editor screen. */
val LocalEditor = staticCompositionLocalOf<EditorViewModel> { error("no editor") }

/** System pickers for files, several files, folders and save locations. */
class Pickers(
    val open: (Array<String>, (Uri) -> Unit) -> Unit,
    val openMany: (Array<String>, (List<Uri>) -> Unit) -> Unit,
    val folder: ((Uri) -> Unit) -> Unit,
    val create: (String, (Uri) -> Unit) -> Unit,
)

val LocalPickers = staticCompositionLocalOf<Pickers> { error("no pickers") }

private class PickerCallbacks {
    var one: ((Uri) -> Unit)? = null
    var many: ((List<Uri>) -> Unit)? = null
    var tree: ((Uri) -> Unit)? = null
    var save: ((Uri) -> Unit)? = null
}

@Composable
fun rememberPickers(): Pickers {
    val cb = remember { PickerCallbacks() }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { cb.one?.invoke(it) } }
    val many = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) cb.many?.invoke(uris) }
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let { cb.tree?.invoke(it) } }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> uri?.let { cb.save?.invoke(it) } }
    return remember(one, many, tree, save) {
        Pickers(
            open = { mimes, f -> cb.one = f; one.launch(mimes) },
            openMany = { mimes, f -> cb.many = f; many.launch(mimes) },
            folder = { f -> cb.tree = f; tree.launch(null) },
            create = { name, f -> cb.save = f; save.launch(name) },
        )
    }
}

val IMAGE_TYPES = arrayOf("image/*")
val AUDIO_TYPES = arrayOf("audio/*", "application/ogg")
val ANY_TYPES = arrayOf("*/*")

/** Reads [block] from the open theme off the main thread, again after every change. */
@Composable
fun <T> rememberRead(vararg keys: Any?, block: (ThemeProject) -> T): State<T?> {
    val vm = LocalEditor.current
    val revision by vm.revision.collectAsStateWithLifecycle()
    return produceState<T?>(null, revision, *keys) { value = vm.read(block) }
}

/** Decodes a picture file off the main thread; [key] forces a reload when the file changes. */
@Composable
fun rememberBitmap(file: File?, maxSide: Int = 512, key: Any? = null): State<Bitmap?> =
    produceState<Bitmap?>(null, file?.path, key, file?.lastModified()) {
        value = withContext(Dispatchers.IO) { file?.let { Images.decode(it, maxSide) } }
    }

/** An editor screen: a collapsing title, back, undo and redo, and a list of content. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditorScreen(
    title: String,
    subtitle: String? = null,
    showHistory: Boolean = true,
    onBack: (() -> Unit)? = LocalEditor.current.let { vm -> { vm.back() } },
    actions: @Composable RowScope.() -> Unit = {},
    floating: @Composable () -> Unit = {},
    /** The part of the theme this screen changes; adds an action to take it from another theme. */
    part: ThemePart? = null,
    content: LazyListScope.() -> Unit,
) {
    val vm = LocalEditor.current
    var taking by remember { mutableStateOf(false) }
    val revision by vm.revision.collectAsStateWithLifecycle()
    val history by produceState(null as Pair<String?, String?>?, revision) {
        value = vm.read { it.undoLabel to it.redoLabel }
    }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(title, maxLines = 1) },
                subtitle = subtitle?.let { { Text(it, maxLines = 1) } },
                navigationIcon = {
                    if (onBack != null) {
                        IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    if (showHistory) {
                        IconButton(onClick = vm::undo, enabled = history?.first != null, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                        }
                        IconButton(onClick = vm::redo, enabled = history?.second != null, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                        }
                    }
                    if (part != null) {
                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                            tooltip = { PlainTooltip { Text("Use from another theme") } },
                            state = rememberTooltipState(),
                        ) {
                            IconButton(onClick = { taking = true }, shapes = IconButtonDefaults.shapes()) {
                                Icon(Icons.AutoMirrored.Rounded.CallMerge, contentDescription = "Use from another theme")
                            }
                        }
                    }
                    actions()
                },
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = floating,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + LocalNavBarSpace.current + 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
    if (taking && part != null) TakePartSheet(part) { taking = false }
}

/** A titled group of segmented rows, the way Settings lists them. */
@Composable
fun Group(title: String?, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 6.dp),
            )
        }
        if (note != null) {
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp, bottom = 6.dp))
        }
        content()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun editorRowColors() = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)

/** One row of a segmented group. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingRow(
    index: Int,
    count: Int,
    title: String,
    supporting: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = { Icon(Icons.Rounded.ChevronRight, contentDescription = null) },
    onClick: (() -> Unit)? = null,
) {
    val shapes = ListItemDefaults.segmentedShapes(index = index, count = count)
    val sup: (@Composable () -> Unit)? = supporting?.let { { Text(it) } }
    if (onClick != null) {
        ListItem(onClick = onClick, leadingContent = leading, supportingContent = sup, trailingContent = trailing, shapes = shapes, colors = editorRowColors()) { Text(title) }
    } else {
        ListItem(leadingContent = leading, supportingContent = sup, trailingContent = trailing, shapes = shapes, colors = editorRowColors()) { Text(title) }
    }
}

/** A rounded card on the container color. */
@Composable
fun EditorCard(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainer, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = color, shape = MaterialTheme.shapes.extraLarge, modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), content = content)
    }
}

@Composable
fun BitmapImage(bitmap: Bitmap?, modifier: Modifier, contentScale: ContentScale = ContentScale.Crop, placeholder: Color = MaterialTheme.colorScheme.surfaceContainerHighest) {
    if (bitmap != null) {
        Image(bitmap.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = contentScale)
    } else {
        Box(modifier.background(placeholder))
    }
}

/** A swatch of [argb] over a checkerboard, so transparency shows. */
@Composable
fun Swatch(argb: Int?, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(Color(0xFFDDDDDD), Color.White, Color(0xFFDDDDDD))))
            .background(if (argb != null) Color(argb) else Color.Transparent)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    ) {
        if (argb == null) Text("–", modifier = Modifier.align(Alignment.Center), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A light/dark switch for screens whose colors have dark mode versions. */
@Composable
fun DarkModeSwitch(dark: Boolean, onChange: (Boolean) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(selected = !dark, onClick = { onChange(false) }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("Light mode") }
        SegmentedButton(selected = dark, onClick = { onChange(true) }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("Dark mode") }
    }
}

private fun hsv(argb: Int): FloatArray = FloatArray(3).also { android.graphics.Color.colorToHSV(argb, it) }

/** Picks a color: hue, saturation, brightness and opacity sliders, a hex field and swatches. */
@Composable
fun ColorPickerDialog(
    title: String,
    initial: Int?,
    suggestions: List<Int> = emptyList(),
    onDismiss: () -> Unit,
    onClear: (() -> Unit)? = null,
    onPick: (Int) -> Unit,
) {
    val start = initial ?: 0xFF6750A4.toInt()
    val h0 = hsv(start)
    var hue by remember { mutableFloatStateOf(h0[0]) }
    var sat by remember { mutableFloatStateOf(h0[1]) }
    var value by remember { mutableFloatStateOf(h0[2]) }
    var alpha by remember { mutableFloatStateOf((start ushr 24) / 255f) }
    fun color() = android.graphics.Color.HSVToColor((alpha * 255).toInt(), floatArrayOf(hue, sat, value))
    var hex by remember { mutableStateOf(Maml.hex(start)) }
    fun set(c: Int) {
        val h = hsv(c); hue = h[0]; sat = h[1]; value = h[2]; alpha = (c ushr 24) / 255f; hex = Maml.hex(c)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(20.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFFDDDDDD), Color.White)))
                        .background(Color(color())),
                )
                LabeledSlider("Hue", hue, 0f..360f) { hue = it; hex = Maml.hex(color()) }
                LabeledSlider("Saturation", sat, 0f..1f) { sat = it; hex = Maml.hex(color()) }
                LabeledSlider("Brightness", value, 0f..1f) { value = it; hex = Maml.hex(color()) }
                LabeledSlider("Opacity", alpha, 0f..1f) { alpha = it; hex = Maml.hex(color()) }
                ExpressiveTextField(
                    value = hex,
                    onValueChange = { t -> hex = t; Maml.color(t)?.let { c -> val h = hsv(c); hue = h[0]; sat = h[1]; value = h[2]; alpha = (c ushr 24) / 255f } },
                    label = { Text("Hex (#AARRGGBB)") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.fillMaxWidth(),
                )
                val swatches = (suggestions + DEFAULT_SWATCHES).distinct().take(16)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    for (s in swatches) Swatch(s, Modifier.clickable { set(s) }, size = 32.dp)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPick(color()) }) { Text("Done") } },
        dismissButton = {
            Row {
                if (onClear != null) TextButton(onClick = onClear) { Text("Reset") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

private val DEFAULT_SWATCHES = listOf(
    0xFFFFFFFF, 0xFF000000, 0xFF1B1B1F, 0xFFF5F5F5, 0xFFE53935, 0xFFFB8C00, 0xFFFDD835, 0xFF43A047,
    0xFF00ACC1, 0xFF1E88E5, 0xFF5E35B1, 0xFFD81B60, 0x80000000, 0x80FFFFFF, 0x00000000,
).map { it.toInt() }

@Composable
fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, display: String? = null, onChange: (Float) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
            if (display != null) Text(display, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps)
    }
}

/** A text field that commits when the user is done, not on every key. */
@Composable
fun CommitTextField(
    label: String,
    value: String?,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    monospace: Boolean = false,
    onCommit: (String) -> Unit,
) {
    var text by remember(value) { mutableStateOf(value.orEmpty()) }
    var focused by remember { mutableStateOf(false) }
    ExpressiveTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text(label) },
        singleLine = singleLine,
        textStyle = if (monospace) MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyLarge,
        modifier = modifier.fillMaxWidth().onFocusChanged { state ->
            if (focused && !state.isFocused && text != value.orEmpty()) onCommit(text)
            focused = state.isFocused
        },
    )
}

/** A row of option chips. */
@Composable
fun <T> ChoiceRow(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (o in options) {
            androidx.compose.material3.FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) })
        }
    }
}

/** Shows [message] once, e.g. right after a screen opens. */
@Composable
fun SayOnce(message: String?) {
    val vm = LocalEditor.current
    LaunchedEffect(message) { message?.let { vm.message(it) } }
}

fun Color.argb() = toArgb()

@Composable
fun Gap(h: Dp) = Spacer(Modifier.height(h))
