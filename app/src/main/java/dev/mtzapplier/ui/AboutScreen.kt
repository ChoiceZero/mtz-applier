package dev.mtzapplier.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.mtzapplier.R

/** Where the app lives online, for the About screen's links. */
object Links {
    const val DEVELOPER = "ChoiceZero"
    const val DEVELOPER_URL = "https://github.com/ChoiceZero"
    const val REPO_URL = "https://github.com/ChoiceZero/mtz-applier"
    const val ISSUES_URL = "$REPO_URL/issues"
    const val APACHE_URL = "https://www.apache.org/licenses/LICENSE-2.0"
}

/** The libraries and assets the app ships, and their licenses. */
private val notices = listOf(
    "Jetpack Compose and AndroidX" to "Apache License 2.0",
    "Kotlin standard library and coroutines" to "Apache License 2.0",
    "Material Symbols (app icon) and Material Icons" to "Apache License 2.0",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AboutScreen(onBack: () -> Unit, onOpenIntent: (Intent) -> Unit) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()
    }
    val open = { url: String -> onOpenIntent(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    var showLicenses by rememberSaveable { mutableStateOf(false) }

    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text("About") },
                navigationIcon = {
                    IconButton(onClick = onBack, shapes = IconButtonDefaults.shapes()) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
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
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
        ) {
            item {
                Column(Modifier.fillMaxWidth().padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ShapedBadge(MaterialShapes.Cookie12Sided, colorResource(R.color.ic_launcher_background), 128.dp) {
                        // The launcher icon's foreground is drawn on a 108dp canvas with the glyph in its middle.
                        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = "MTZ Applier logo", modifier = Modifier.size(150.dp))
                    }
                    Text("MTZ Applier", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 16.dp))
                    if (version != null) {
                        Text("Version $version", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        "Applies HyperOS and MIUI themes through the Themes app. Free and open source, with no ads.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 8.dp, start = 16.dp, end = 16.dp),
                    )
                }
            }
            item { Group("Developer") { SegmentedRow(0, 1, Icons.Rounded.Person, Links.DEVELOPER, "github.com/ChoiceZero") { open(Links.DEVELOPER_URL) } } }
            item {
                Group("Project") {
                    SegmentedRow(0, 2, Icons.Rounded.Code, "Source code", "github.com/ChoiceZero/mtz-applier") { open(Links.REPO_URL) }
                    SegmentedRow(1, 2, Icons.Rounded.Star, "Star it on GitHub", "The easiest way to support the app") { open(Links.REPO_URL) }
                }
            }
            item {
                Group("Support") {
                    SegmentedRow(0, 1, Icons.Rounded.BugReport, "Report a problem or ask for help", "Opens the issue tracker") { open(Links.ISSUES_URL) }
                }
            }
            item {
                Group("Legal") {
                    SegmentedRow(0, 3, Icons.Rounded.Lock, "Privacy", "MTZ Applier has no internet access and collects no data. Themes stay on your phone.")
                    SegmentedRow(1, 3, Icons.Rounded.Description, "Open-source licenses") { showLicenses = true }
                    SegmentedRow(
                        2, 3, Icons.Rounded.Gavel, "Not affiliated with Xiaomi",
                        "HyperOS and MIUI are trademarks of Xiaomi. MTZ Tester is a separate app by its own developer.",
                    )
                }
            }
        }
    }

    if (showLicenses) {
        AlertDialog(
            onDismissRequest = { showLicenses = false },
            title = { Text("Open-source licenses") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for ((name, license) in notices) {
                        Column {
                            Text(name, style = MaterialTheme.typography.titleSmall)
                            Text(license, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLicenses = false }) { Text("Close") } },
            dismissButton = { TextButton(onClick = { open(Links.APACHE_URL) }) { Text("Read the license") } },
        )
    }
}

/** A titled group of segmented list items. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp, bottom = 6.dp),
        )
        content()
    }
}
