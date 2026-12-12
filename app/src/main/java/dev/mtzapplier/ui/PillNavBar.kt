package dev.mtzapplier.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A tab of the pill navigation bar. */
data class NavTab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector = icon)

/** How much room screens leave at the bottom for the floating navigation bar. */
val LocalNavBarSpace = compositionLocalOf { 0.dp }

/** The height the floating navigation bar takes, with its margin. */
val NavBarSpace: Dp = 104.dp

/**
 * Material 3 Expressive navigation: a floating, pill-shaped toolbar whose selected tab grows
 * into a labelled pill (the buttons morph shape as they're pressed and selected).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PillNavBar(tabs: List<NavTab>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier,
        shape = CircleShape,
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors(
            toolbarContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
        contentPadding = FloatingToolbarDefaults.ContentPadding,
    ) {
        tabs.forEachIndexed { i, tab ->
            val checked = i == selected
            ToggleButton(
                checked = checked,
                onCheckedChange = { onSelect(i) },
                // A pill at rest and when selected; it squeezes into a rounded square while pressed.
                shapes = ToggleButtonShapes(CircleShape, RoundedCornerShape(12.dp), CircleShape),
                colors = ToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = MaterialTheme.colorScheme.primary,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier.padding(horizontal = 2.dp).semantics {
                    role = Role.Tab
                    this.selected = checked
                },
            ) {
                Icon(if (checked) tab.selectedIcon else tab.icon, contentDescription = if (checked) null else tab.label, modifier = Modifier.size(24.dp))
                AnimatedVisibility(
                    visible = checked,
                    enter = expandHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeIn(),
                    exit = shrinkHorizontally(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.size(8.dp))
                        Text(tab.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
            }
        }
    }
}
