package eu.kanade.presentation.manga.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.animateFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.unit.dp
import tachiyomi.presentation.core.components.material.LocalFabBackdrop
import tachiyomi.presentation.core.components.material.LocalGlassEnabled

@Composable
internal fun Modifier.glassPress(source: MutableInteractionSource): Modifier {
    if (!LocalGlassEnabled.current) return this
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (pressed) .96f else 1f,
        tween(if (pressed) 90 else 160),
        label = "workActionPress",
    )
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

@Composable
internal fun WorkActionButton(
    label: String,
    onClick: () -> Unit,
    expanded: Boolean,
    visible: Boolean,
) {
    val visibility = Modifier.animateFloatingActionButton(visible = visible, alignment = Alignment.BottomEnd)
    val icon: @Composable () -> Unit = {
        Icon(Icons.Filled.PlayArrow, contentDescription = if (expanded) null else label)
    }
    if (!LocalGlassEnabled.current) {
        SmallExtendedFloatingActionButton(
            modifier = visibility,
            shape = CircleShape,
            text = { Text(label) },
            icon = icon,
            expanded = expanded,
            onClick = onClick,
        )
        return
    }

    val source = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    val layer = LocalFabBackdrop.current
    val offset = remember { mutableStateOf(Offset.Zero) }
    val tint = colors.primaryContainer.copy(alpha = if (layer == null) .97f else .86f)
    Box(
        visibility
            .onGloballyPositioned { offset.value = it.positionInParent() }
            .glassPress(source)
            .clip(CircleShape)
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(Color.White.copy(alpha = .46f), Color.Transparent, colors.primary.copy(alpha = .56f)),
                ),
                CircleShape,
            ),
    ) {
        // The body and the FAB are siblings in the scaffold, both positioned from its top left.
        if (layer != null) {
            Canvas(Modifier.matchParentSize().blur(13.dp)) {
                val at = offset.value
                translate(-at.x, -at.y) { drawLayer(layer) }
            }
        }
        Box(
            Modifier.matchParentSize()
                .background(tint)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = .16f), Color.Transparent, Color.Black.copy(alpha = .07f)),
                    ),
                ),
        )
        SmallExtendedFloatingActionButton(
            shape = CircleShape,
            text = { Text(label) },
            icon = icon,
            expanded = expanded,
            onClick = onClick,
            interactionSource = source,
            containerColor = Color.Transparent,
            contentColor = colors.onPrimaryContainer,
            elevation = FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp),
        )
    }
}
