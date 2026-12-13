package dev.mtzapplier.ui.editor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.mtzapplier.editor.Catalog
import dev.mtzapplier.editor.ThemePart

/**
 * Picks the theme to take [part] from: a `.mtz` file or another theme in the library. What it
 * takes replaces this theme's [part], as one step that can be undone.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TakePartSheet(part: ThemePart, onDismiss: () -> Unit) {
    val vm = LocalEditor.current
    val pickers = LocalPickers.current
    val projects by vm.projects.collectAsStateWithLifecycle()
    val current by vm.project.collectAsStateWithLifecycle()
    val others = projects.filter { it.id != current?.id }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Use ${part.label} from another theme",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
            Text(
                "It replaces this theme's ${part.label.removePrefix("the ")}. You can undo it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
            val h = ButtonDefaults.MediumContainerHeight
            Button(
                onClick = {
                    pickers.open(ANY_TYPES) { uri -> vm.take(part, uri) }
                    onDismiss()
                },
                shapes = ButtonDefaults.shapes(),
                contentPadding = ButtonDefaults.contentPaddingFor(h),
                modifier = Modifier.fillMaxWidth().heightIn(h).padding(top = 4.dp),
            ) {
                Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(ButtonDefaults.iconSizeFor(h)))
                Spacer(Modifier.size(ButtonDefaults.IconSpacing))
                Text("Choose a .mtz file", style = ButtonDefaults.textStyleFor(h))
            }
            Group("Or a theme in your library") {
                if (others.isEmpty()) {
                    Text("No other themes yet.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 8.dp))
                }
                others.forEachIndexed { i, p ->
                    SettingRow(
                        i, others.size, p.title,
                        p.parts.joinToString(" · ") { Catalog.componentLabel(it) }.ifEmpty { null },
                        leading = { Icon(Icons.Rounded.Palette, contentDescription = null) },
                        onClick = { vm.take(part, p.id); onDismiss() },
                    )
                }
            }
        }
    }
}
