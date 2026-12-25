package eu.kanade.presentation.manga.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import eu.kanade.presentation.util.rememberResourceBitmapPainter
import eu.kanade.tachiyomi.R

enum class MangaCover(val ratio: Float) {
    Square(1f / 1f),
    Book(2f / 3f),
    Panorama(16f / 9f),
    ;

    @Composable
    operator fun invoke(
        data: Any?,
        modifier: Modifier = Modifier,
        contentDescription: String = "",
        shape: Shape = RoundedCornerShape(12.dp),
        onClick: (() -> Unit)? = null,
        onLongClick: (() -> Unit)? = null,
    ) {
        var loading by remember(data) { mutableStateOf(true) }
        AsyncImage(
            model = data,
            placeholder = ColorPainter(CoverPlaceholderColor),
            error = rememberResourceBitmapPainter(id = R.drawable.cover_error),
            contentDescription = contentDescription,
            onSuccess = { loading = false },
            onError = { loading = false },
            modifier = modifier
                .aspectRatio(ratio)
                .clip(shape)
                .then(if (loading) skeleton() else Modifier)
                .then(
                    if (onClick != null || onLongClick != null) {
                        Modifier.combinedClickable(
                            role = Role.Button,
                            onClick = { onClick?.invoke() },
                            onLongClick = onLongClick,
                        )
                    } else {
                        Modifier
                    },
                ),
            // Preserve the full jacket in the legacy 16:9 frame, including both title bands.
            contentScale = if (this == Panorama) ContentScale.FillBounds else ContentScale.Crop,
        )
    }
}

private val CoverPlaceholderColor = Color(0x1F888888)

@Composable
private fun skeleton(): Modifier {
    val pulse = androidx.compose.animation.core.rememberInfiniteTransition(label = "coverLoading")
    val intensity = pulse.animateFloat(
        initialValue = .04f, targetValue = .13f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(740), androidx.compose.animation.core.RepeatMode.Reverse,
        ),
        label = "placeholder",
    )
    val tint = MaterialTheme.colorScheme.onSurface
    return Modifier.drawWithContent {
        drawContent()
        drawRect(tint, alpha = intensity.value)
    }
}
