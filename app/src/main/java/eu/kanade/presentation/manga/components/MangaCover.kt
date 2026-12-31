package eu.kanade.presentation.manga.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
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
        val clickModifier = if (onClick != null || onLongClick != null) {
            Modifier.combinedClickable(
                role = Role.Button,
                onClick = { onClick?.invoke() },
                onLongClick = onLongClick,
            )
        } else {
            Modifier
        }

        if (this == Panorama) {
            val borderColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
            Box(
                modifier = modifier
                    .aspectRatio(ratio)
                    .clip(shape)
                    .border(0.75.dp, borderColor, shape)
                    .background(CoverPlaceholderColor)
                    .then(if (loading) skeleton() else Modifier)
                    .then(clickModifier),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = data,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(22.dp) else Modifier)
                        .alpha(if (Build.VERSION.SDK_INT >= 31) 0.55f else 0.35f),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.16f),
                                    Color.Black.copy(alpha = 0.34f),
                                ),
                            ),
                        ),
                )
                AsyncImage(
                    model = data,
                    placeholder = ColorPainter(Color.Transparent),
                    error = rememberResourceBitmapPainter(id = R.drawable.cover_error),
                    contentDescription = contentDescription,
                    onSuccess = { loading = false },
                    onError = { loading = false },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 4.dp),
                )
            }
            return
        }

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
                .then(clickModifier),
            contentScale = ContentScale.Crop,
        )
    }
}

private val CoverPlaceholderColor = Color(0x1F888888)

@Composable
private fun skeleton(): Modifier {
    val tint = MaterialTheme.colorScheme.onSurface
    return Modifier.drawWithContent {
        drawContent()
        drawRect(tint, alpha = 0.08f)
    }
}
