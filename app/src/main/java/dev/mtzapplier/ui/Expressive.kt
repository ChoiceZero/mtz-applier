package dev.mtzapplier.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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

/**
 * A filled text field in the expressive style: a soft rounded container with no underline. With
 * focus it springs into rounder corners, takes a wash of the primary color and outlines itself
 * (in the error color when [isError]); a single-line field also offers to clear itself. A press
 * squeezes the corners in, the leading icon pops, the label turns bold, and an error shakes it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    isError: Boolean = false,
    singleLine: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    shape: CornerBasedShape = MaterialTheme.shapes.large,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val density = LocalDensity.current
    val size = remember { mutableStateOf(Size.Zero) }
    // The corners squeeze in under a finger and round out with focus, on the expressive spring.
    val rest = with(density) { shape.topStart.toPx(size.value, density).toDp() }
    val corner by animateDpAsState(
        when {
            pressed -> (rest - 8.dp).coerceAtLeast(4.dp)
            focused -> rest + 8.dp
            else -> rest
        },
        motion.fastSpatialSpec(),
        label = "corner",
    )
    val iconScale by animateFloatAsState(if (focused) 1.15f else 1f, motion.fastSpatialSpec(), label = "icon")
    // A field that turns invalid gives a short, bouncy shake.
    val shake = remember { Animatable(0f) }
    val error by rememberUpdatedState(isError)
    LaunchedEffect(Unit) {
        // drop(1): a field that opens already invalid stays still.
        snapshotFlow { error }.drop(1).filter { it }.collect {
            shake.snapTo(with(density) { 12.dp.toPx() })
            shake.animateTo(0f, spring(dampingRatio = 0.2f, stiffness = 1500f))
        }
    }
    val stroke by animateDpAsState(if (focused || isError) 2.dp else 0.dp, motion.fastSpatialSpec(), label = "stroke")
    val outline by animateColorAsState(if (isError) scheme.error else scheme.primary, motion.fastEffectsSpec(), label = "outline")
    val container by animateColorAsState(
        when {
            isError -> lerp(scheme.surfaceContainerHighest, scheme.errorContainer, 0.5f)
            focused -> lerp(scheme.surfaceContainerHighest, scheme.primaryContainer, 0.45f)
            else -> scheme.surfaceContainerHighest
        },
        motion.defaultEffectsSpec(),
        label = "container",
    )
    val animated = RoundedCornerShape(corner)
    val clear: (@Composable () -> Unit)? = trailingIcon ?: if (singleLine) {
        {
            AnimatedVisibility(
                visible = focused && value.isNotEmpty(),
                enter = scaleIn(motion.fastSpatialSpec()) + fadeIn(motion.fastEffectsSpec()),
                exit = scaleOut(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
            ) {
                IconButton(onClick = { onValueChange("") }, shapes = IconButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear")
                }
            }
        }
    } else {
        null
    }
    // The supporting text sits below the outline, not inside it.
    val fieldModifier = if (supportingText == null) modifier else Modifier.fillMaxWidth()
    val field = @Composable {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = fieldModifier
            .onSizeChanged { size.value = Size(it.width.toFloat(), it.height.toFloat()) }
            .graphicsLayer { translationX = shake.value }
            .then(if (stroke > 0.dp) Modifier.border(stroke, outline, animated) else Modifier),
        label = label?.let {
            {
                val style = LocalTextStyle.current
                CompositionLocalProvider(LocalTextStyle provides style.copy(fontWeight = if (focused) FontWeight.SemiBold else style.fontWeight)) { it() }
            }
        },
        placeholder = placeholder,
        leadingIcon = leadingIcon?.let { { Box(Modifier.graphicsLayer { scaleX = iconScale; scaleY = iconScale }) { it() } } },
        trailingIcon = clear,
        isError = isError,
        singleLine = singleLine,
        textStyle = textStyle,
        keyboardOptions = keyboardOptions,
        shape = animated,
        interactionSource = interaction,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = container,
            unfocusedContainerColor = container,
            disabledContainerColor = scheme.surfaceContainerHighest.copy(alpha = 0.38f),
            errorContainerColor = container,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            errorIndicatorColor = Color.Transparent,
            focusedLeadingIconColor = scheme.primary,
            focusedTrailingIconColor = scheme.primary,
        ),
    )
    }
    if (supportingText == null) {
        field()
    } else {
        Column(modifier) {
            field()
            val color by animateColorAsState(
                when {
                    isError -> scheme.error
                    focused -> scheme.primary
                    else -> scheme.onSurfaceVariant
                },
                motion.fastEffectsSpec(),
                label = "supporting",
            )
            CompositionLocalProvider(LocalContentColor provides color, LocalTextStyle provides MaterialTheme.typography.bodySmall) {
                Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp)) { supportingText() }
            }
        }
    }
}
