package dev.mtzapplier.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.graphics.shapes.RoundedPolygon

/** Content centered in one of Material's expressive shapes (cookie, sunny, clover…). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ShapedBadge(
    shape: RoundedPolygon,
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier
            .size(size)
            .clip(shape.toShape())
            .background(color),
        contentAlignment = Alignment.Center,
    ) { content() }
}
