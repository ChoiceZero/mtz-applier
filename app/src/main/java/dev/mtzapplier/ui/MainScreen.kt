package dev.mtzapplier.ui

import android.content.Intent
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.semantics.Role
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    model: MainViewModel,
    onApply: (ApplyMethod) -> Unit,
    onKeeper: (Boolean) -> Unit,
    onOpenIntent: (Intent) -> Unit,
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
        topBar = { TopAppBar(title = { Text("MTZ Applier") }, scrollBehavior = scroll) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { ThemesCard(themes) { onOpenIntent(ThemesApp.detailsIntent()) } }
            item {
                val loaded = theme
                if (loaded == null) {
                    EmptyCard(busy, pick)
                } else {
                    ThemeCard(loaded, busy, onApply = onApply, onPick = pick)
                }
            }
            item {
                KeepCard(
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
private fun Card(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.surfaceContainerHigh, content: @Composable () -> Unit) {
    Surface(
        color = color,
        shape = RoundedCornerShape(28.dp),
        modifier = modifier.fillMaxWidth(),
    ) { content() }
}

@Composable
private fun EmptyCard(busy: Boolean, onPick: () -> Unit) {
    Card {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                Icons.Rounded.Palette,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(18.dp),
            )
            Text("No theme yet", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 16.dp))
            Text(
                "Choose a .mtz file, or open one with MTZ Applier from your file manager.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            Button(onClick = onPick, enabled = !busy, modifier = Modifier.padding(top = 20.dp)) {
                Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Choose a theme")
            }
        }
    }
}

@Composable
private fun ThemeCard(theme: LoadedTheme, busy: Boolean, onApply: (ApplyMethod) -> Unit, onPick: () -> Unit) {
    val context = LocalContext.current
    val info = theme.info
    Card {
        Column(Modifier.padding(24.dp)) {
            Text(
                info.title ?: theme.file.nameWithoutExtension,
                style = MaterialTheme.typography.headlineSmall,
            )
            val by = listOfNotNull(info.designer ?: info.author, info.version?.let { "v$it" }).joinToString(" · ")
            if (by.isNotEmpty()) {
                Text(by, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                theme.file.name + " · " + Formatter.formatShortFileSize(context, theme.file.length()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (info.parts.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 14.dp),
                ) {
                    for (part in info.parts) {
                        Text(
                            MtzFile.partLabel(part),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.secondaryContainer)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
            theme.sentAt?.let {
                Text(
                    "Last sent to Themes " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            Spacer(Modifier.height(20.dp))
            Button(onClick = { onApply(ApplyMethod.Apply) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text(if (theme.sentAt == null) "Apply" else "Apply again")
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onApply(ApplyMethod.Legacy) }, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Text("Try the other way")
                }
                OutlinedButton(onClick = onPick, enabled = !busy, modifier = Modifier.weight(1f)) {
                    Text("Choose another")
                }
            }
        }
    }
}

/**
 * Warns when the Themes app is missing or has closed its entry point. Store updates of Themes
 * tend to close it, and uninstalling those updates usually opens it again.
 */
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
                FilledTonalButton(onClick = onAppInfo, modifier = Modifier.padding(top = 12.dp)) {
                    Text("Open Themes app info")
                }
            }
        }
    }
}

@Composable
private fun KeepCard(
    keeperOn: Boolean,
    lastBlocked: Long?,
    batteryOk: Boolean,
    onKeeper: (Boolean) -> Unit,
    onBattery: () -> Unit,
    onAutostart: () -> Unit,
) {
    Card {
        Column(Modifier.padding(vertical = 8.dp)) {
            val body = when {
                !keeperOn -> "HyperOS treats themes applied this way as trials and switches back to " +
                    "the default after a while. Turn this on to stop that."
                lastBlocked != null -> "On, with a notification while it runs. It last stopped a " +
                    "switch back at " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                    .format(Date(lastBlocked)) + "."
                else -> "On, with a notification while it runs. Your theme stays until you turn this off."
            }
            ListItem(
                headlineContent = { Text("Keep theme") },
                supportingContent = { Text(body) },
                trailingContent = { Switch(checked = keeperOn, onCheckedChange = null) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .toggleable(value = keeperOn, role = Role.Switch, onValueChange = onKeeper),
            )
            HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            Text(
                "So HyperOS doesn't stop it",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
            )
            if (batteryOk) {
                SetupRow(Icons.Rounded.CheckCircle, "No battery restrictions", "Battery optimization is off for MTZ Applier.")
            } else {
                SetupRow(
                    Icons.Rounded.BatteryFull,
                    "Battery",
                    "Battery optimization may stop Keep theme. Allow MTZ Applier to run in the background.",
                    action = "Allow",
                    onAction = onBattery,
                )
            }
            SetupRow(
                Icons.Rounded.PlayCircle,
                "Autostart",
                "Lets Keep theme start again after a reboot. Find MTZ Applier in the list and turn it on.",
                action = "Open",
                onAction = onAutostart,
            )
        }
    }
}

@Composable
private fun SetupRow(icon: ImageVector, title: String, body: String, action: String? = null, onAction: (() -> Unit)? = null) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        headlineContent = { Text(title) },
        supportingContent = { Text(body) },
        trailingContent = if (action != null) {
            { TextButton(onClick = { onAction?.invoke() }) { Text(action) } }
        } else {
            null
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}
