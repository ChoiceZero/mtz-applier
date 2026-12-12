package dev.mtzapplier.ui

import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FormatPaint
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ButtonShapes
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mtzapplier.ApplyMethod
import dev.mtzapplier.KeepAlive
import dev.mtzapplier.LoadedTheme
import dev.mtzapplier.MainViewModel
import dev.mtzapplier.MtzFile
import dev.mtzapplier.ThemesApp
import dev.mtzapplier.ThemesState
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MainScreen(
    model: MainViewModel,
    onApply: (ApplyMethod) -> Unit,
    onKeeper: (Boolean) -> Unit,
    onOpenIntent: (Intent) -> Unit,
    onAbout: () -> Unit,
    onEdit: () -> Unit,
) {
    val context = LocalContext.current
    val theme by model.theme.collectAsStateWithLifecycle()
    val themes by model.themes.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val keeperOn by model.keeperRunning.collectAsStateWithLifecycle()
    val lastBlocked by model.keeperLastBlocked.collectAsStateWithLifecycle()
    val batteryOk by model.batteryOk.collectAsStateWithLifecycle()

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { model.messages.collect { snackbar.showSnackbar(it) } }

    // `.mtz` has no MIME type, so the picker shows every file; the app checks it's a theme.
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) model.open(uri)
    }
    val pick = { picker.launch(arrayOf("*/*")) }

    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("MTZ Applier") },
                subtitle = { Text("HyperOS & MIUI themes") },
                actions = {
                    IconButton(onClick = onAbout, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.Outlined.Info, contentDescription = "About")
                    }
                },
                scrollBehavior = scroll,
            )
        },
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = LocalNavBarSpace.current)) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + LocalNavBarSpace.current + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { ThemesCard(themes) { onOpenIntent(ThemesApp.detailsIntent()) } }
            item {
                // Animates only when a different theme (or none) shows, not when its details update.
                AnimatedContent(targetState = theme, contentKey = { it?.file?.path }, label = "theme") { loaded ->
                    if (loaded == null) {
                        EmptyCard(busy, pick)
                    } else {
                        ThemeCard(loaded, busy, onApply = onApply, onPick = pick, onEdit = onEdit)
                    }
                }
            }
            item {
                KeepSection(
                    keeperOn = keeperOn,
                    lastBlocked = lastBlocked,
                    batteryOk = batteryOk,
                    onKeeper = onKeeper,
                    onBattery = { onOpenIntent(KeepAlive.batteryIntent(context)) },
                    onAutostart = { onOpenIntent(KeepAlive.autostartIntent(context)) },
                )
            }
            item {
                Text(
                    "MTZ Applier copies the theme to Download/${ThemesApp.DOWNLOAD_FOLDER} and asks " +
                        "the HyperOS/MIUI Themes app to apply it, the way MTZ Tester does. Themes " +
                        "treats it as a trial; Keep theme stops the switch back when the trial ends.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun Card(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainer, content: @Composable () -> Unit) {
    Surface(color = color, shape = MaterialTheme.shapes.extraLarge, modifier = modifier.fillMaxWidth()) { content() }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EmptyCard(busy: Boolean, onPick: () -> Unit) {
    Card {
        Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ShapedBadge(MaterialShapes.Cookie9Sided, MaterialTheme.colorScheme.primaryContainer, 112.dp) {
                Icon(
                    Icons.Rounded.Palette,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(48.dp),
                )
            }
            Text("No theme yet", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 20.dp))
            Text(
                "Choose a .mtz file, or open one with MTZ Applier from your file manager.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
            val height = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = onPick,
                enabled = !busy,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.contentPaddingFor(height),
                modifier = Modifier.padding(top = 24.dp).heightIn(height),
            ) {
                Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(height)))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Choose a theme", style = ButtonDefaults.textStyleFor(height))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemeCard(theme: LoadedTheme, busy: Boolean, onApply: (ApplyMethod) -> Unit, onPick: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    val info = theme.info
    Card {
        Column(Modifier.padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShapedBadge(MaterialShapes.Sunny, MaterialTheme.colorScheme.tertiaryContainer, 64.dp) {
                    Icon(Icons.Rounded.FormatPaint, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                }
                Column(Modifier.padding(start = 16.dp)) {
                    Text(info.title ?: theme.file.nameWithoutExtension, style = MaterialTheme.typography.headlineSmall)
                    val by = listOfNotNull(info.designer ?: info.author, info.version?.let { "v$it" }).joinToString(" · ")
                    if (by.isNotEmpty()) {
                        Text(by, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text(
                theme.file.name + " · " + Formatter.formatShortFileSize(context, theme.file.length()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
            if (info.parts.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 12.dp),
                ) {
                    for (part in info.parts) {
                        Text(
                            MtzFile.partLabel(part),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            theme.sentAt?.let {
                Text(
                    "Last sent to Themes " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it)),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            val height = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = { onApply(ApplyMethod.Apply) },
                enabled = !busy,
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.contentPaddingFor(height),
                modifier = Modifier.padding(top = 20.dp).fillMaxWidth().heightIn(height),
            ) {
                if (busy) {
                    LoadingIndicator(Modifier.size(ButtonDefaults.iconSizeFor(height) + 8.dp), color = MaterialTheme.colorScheme.onPrimary)
                } else {
                    Text(if (theme.sentAt == null) "Apply" else "Apply again", style = ButtonDefaults.textStyleFor(height))
                }
            }
            // Two connected buttons: the outer corners stay round, the inner ones square off.
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                FilledTonalButton(
                    onClick = { onApply(ApplyMethod.Legacy) },
                    enabled = !busy,
                    shapes = ButtonShapes(ButtonGroupDefaults.connectedLeadingButtonShape, ButtonGroupDefaults.connectedLeadingButtonPressShape),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Other way")
                }
                FilledTonalButton(
                    onClick = onPick,
                    enabled = !busy,
                    shapes = ButtonShapes(ButtonGroupDefaults.connectedTrailingButtonShape, ButtonGroupDefaults.connectedTrailingButtonPressShape),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                    Text("Another")
                }
            }
            OutlinedButton(
                onClick = onEdit,
                enabled = !busy,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Edit in the theme editor")
            }
        }
    }
}

/**
 * Warns when the Themes app is missing or has closed its entry point. Store updates of Themes
 * tend to close it, and uninstalling those updates usually opens it again.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemesCard(themes: ThemesState, onAppInfo: () -> Unit) {
    val (title, body, updated) = when (themes) {
        ThemesState.Missing -> Triple(
            "No Themes app",
            "This phone has no HyperOS/MIUI Themes app, so themes can't be applied here.",
            false,
        )
        is ThemesState.Closed -> Triple(
            "Themes is blocking other apps",
            if (themes.updated) {
                "A Themes update closed the way in. On the Themes app page, tap ⋮, then Uninstall " +
                    "updates, and apply again."
            } else {
                "This version of Themes doesn't take themes from other apps."
            },
            themes.updated,
        )
        is ThemesState.Open -> if (themes.updated) {
            Triple(
                "Themes was updated",
                "Store updates of Themes can close the way in. If Themes stops opening your theme, " +
                    "uninstall its updates and apply again.",
                true,
            )
        } else {
            return
        }
    }
    val blocked = themes !is ThemesState.Open
    val container = if (blocked) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    val content = if (blocked) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
    Card(color = container) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Warning, contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, color = content, modifier = Modifier.padding(start = 10.dp))
            }
            Text(body, style = MaterialTheme.typography.bodyMedium, color = content, modifier = Modifier.padding(top = 6.dp))
            if (updated) {
                FilledTonalButton(onClick = onAppInfo, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(top = 12.dp)) {
                    Text("Open Themes app info")
                }
            }
        }
    }
}

/** Keep theme and the settings that keep HyperOS from stopping it, as one segmented list. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun KeepSection(
    keeperOn: Boolean,
    lastBlocked: Long?,
    batteryOk: Boolean,
    onKeeper: (Boolean) -> Unit,
    onBattery: () -> Unit,
    onAutostart: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        Text(
            "Keep your theme",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
        )
        val body = when {
            !keeperOn -> "HyperOS treats themes applied this way as trials and switches back to " +
                "the default after a while. Turn this on to stop that."
            lastBlocked != null -> "On, with a notification while it runs. It last stopped a " +
                "switch back at " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(Date(lastBlocked)) + "."
            else -> "On, with a notification while it runs. Your theme stays until you turn this off."
        }
        ListItem(
            checked = keeperOn,
            onCheckedChange = onKeeper,
            leadingContent = { Icon(Icons.Rounded.Shield, contentDescription = null) },
            supportingContent = { Text(body) },
            trailingContent = { Switch(checked = keeperOn, onCheckedChange = null) },
            shapes = ListItemDefaults.segmentedShapes(index = 0, count = 3),
            colors = segmentedColors(),
        ) { Text("Keep theme") }
        if (batteryOk) {
            SegmentedRow(1, 3, Icons.Rounded.CheckCircle, "No battery restrictions", "Battery optimization is off for MTZ Applier.")
        } else {
            SegmentedRow(
                1, 3, Icons.Rounded.BatteryFull, "Battery",
                "Battery optimization may stop Keep theme. Tap to let MTZ Applier run in the background.",
                onClick = onBattery,
            )
        }
        SegmentedRow(
            2, 3, Icons.Rounded.PlayCircle, "Autostart",
            "Lets Keep theme start again after a reboot. Tap, find MTZ Applier and turn it on.",
            onClick = onAutostart,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SegmentedRow(
    index: Int,
    count: Int,
    icon: ImageVector,
    title: String,
    body: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val shapes = ListItemDefaults.segmentedShapes(index = index, count = count)
    val leading: @Composable () -> Unit = { Icon(icon, contentDescription = null) }
    val supporting: (@Composable () -> Unit)? = body?.let { { Text(it) } }
    if (onClick != null) {
        ListItem(
            onClick = onClick,
            leadingContent = leading,
            supportingContent = supporting,
            shapes = shapes,
            colors = segmentedColors(),
        ) { Text(title) }
    } else {
        // Information only: not clickable, but not drawn as disabled either.
        ListItem(
            leadingContent = leading,
            supportingContent = supporting,
            shapes = shapes,
            colors = segmentedColors(),
        ) { Text(title) }
    }
}

/** Segmented rows sit on a container color, so the gaps between them show. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun segmentedColors() = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
