package eu.kanade.presentation.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun MediaFilterChips(
    selectedMedia: String,
    onSelectMedia: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    MediaTabRow(
        items = listOf(
            MediaTabItem("ALL", "Todos"),
            MediaTabItem("MANGA", stringResource(MR.strings.browse_media_manga), Icons.AutoMirrored.Outlined.MenuBook),
            MediaTabItem("ANIME", stringResource(MR.strings.browse_media_anime), Icons.Outlined.PlayCircleOutline),
            MediaTabItem("NOVEL", "Novels", Icons.Outlined.AutoStories),
        ),
        selectedKey = selectedMedia,
        onSelect = onSelectMedia,
        modifier = modifier,
    )
}
