package eu.kanade.presentation.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.LayoutDirection
import tachiyomi.presentation.core.components.material.LocalGlassHeader
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

internal data class MediaTabItem(
    val key: String,
    val label: String,
    val icon: ImageVector? = null,
)

@Composable
internal fun MediaTabRow(
    items: List<MediaTabItem>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val glass = LocalGlassHeader.current
    val selectedIndex = items.indexOfFirst { it.key == selectedKey }
    val position = animateFloatAsState(selectedIndex.coerceAtLeast(0).toFloat(), tween(220), label = "mediaTab")
    val surface = if (glass) {
        Modifier.background(
            Brush.horizontalGradient(
                listOf(colors.onSurface.copy(alpha = .08f), colors.onSurface.copy(alpha = .035f)),
            ),
        ).border(1.dp, colors.onSurface.copy(alpha = .10f), CircleShape)
    } else {
        Modifier.background(colors.surfaceContainer)
    }
    BoxWithConstraints(modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        // Keep labels readable in split screen and with a large system font.
        val cell = maxWidth / items.size
        val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
        val showIcons = cell.value >= (if (items.size == 3) 101f else 81f) * fontScale
        Row(
            modifier = Modifier.fillMaxWidth().clip(CircleShape).then(surface)
                .selectableGroup()
                .drawBehind {
                    if (selectedIndex < 0) return@drawBehind
                    val width = size.width / items.size
                    val index = if (layoutDirection == LayoutDirection.Rtl) items.lastIndex - position.value else position.value
                    val inset = 3.dp.toPx()
                    drawRoundRect(
                        color = colors.primaryContainer,
                        topLeft = Offset(index * width + inset, inset),
                        size = Size((width - 2 * inset).coerceAtLeast(0f), size.height - 2 * inset),
                        cornerRadius = CornerRadius(size.height / 2),
                    )
                },
        ) {
            items.forEach { item ->
                val selected = selectedKey == item.key
                val tint = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
                Row(
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape)
                        .selectable(selected = selected, onClick = { onSelect(item.key) }, role = Role.Tab)
                        .padding(horizontal = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showIcons && item.icon != null) {
                        Icon(item.icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = tint)
                    }
                    Text(
                        text = item.label,
                        color = tint,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun TopMediaSelector(
    selectedMedia: String,
    onSelectMedia: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    MediaTabRow(
        items = listOf(
            MediaTabItem("Manga", stringResource(MR.strings.browse_media_manga), Icons.AutoMirrored.Outlined.MenuBook),
            MediaTabItem("Anime", stringResource(MR.strings.browse_media_anime), Icons.Outlined.PlayCircleOutline),
            MediaTabItem("Novel", stringResource(MR.strings.browse_media_novel), Icons.Outlined.AutoStories),
        ),
        selectedKey = selectedMedia,
        onSelect = onSelectMedia,
        modifier = modifier,
    )
}

@Composable
internal fun SectionTab(
    title: String,
    count: Int?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tint = androidx.compose.animation.animateColorAsState(
        if (selected) colors.primaryContainer else colors.onSurface.copy(alpha = .045f),
        tween(180), label = "sectionPill",
    )
    androidx.compose.material3.Tab(
        selected = selected,
        onClick = onClick,
        selectedContentColor = colors.onPrimaryContainer,
        unselectedContentColor = colors.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp).clip(CircleShape).drawBehind {
            val inset = 6.dp.toPx()
            val height = (size.height - inset * 2).coerceAtLeast(0f)
            drawRoundRect(
                color = tint.value,
                topLeft = Offset(0f, inset),
                size = Size(size.width, height),
                cornerRadius = CornerRadius(height / 2),
            )
        },
        text = { tachiyomi.presentation.core.components.material.TabText(text = title, badgeCount = count) },
    )
}
