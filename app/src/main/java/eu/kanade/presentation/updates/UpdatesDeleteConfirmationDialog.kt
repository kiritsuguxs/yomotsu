package eu.kanade.presentation.updates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun UpdatesDeleteConfirmationDialog(
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
    isAnime: Boolean = false,
    mangaCount: Int = 0,
    animeCount: Int = 0,
    novelCount: Int = 0,
) {
    val hasBreakdown = (mangaCount + animeCount + novelCount) > 0
    AlertDialog(
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = stringResource(if (isAnime) AYMR.strings.confirm_delete_episodes else MR.strings.confirm_delete_chapters))
                if (hasBreakdown) {
                    val parts = buildList {
                        if (mangaCount > 0) add(stringResource(ATMR.strings.updates_media_count_manga, mangaCount))
                        if (animeCount > 0) add(stringResource(ATMR.strings.updates_media_count_anime, animeCount))
                        if (novelCount > 0) add(stringResource(ATMR.strings.updates_media_count_novel, novelCount))
                    }
                    Text(
                        text = "${stringResource(ATMR.strings.updates_delete_media_breakdown_header)} ${parts.joinToString(" · ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(onClick = {
                onConfirm()
                onDismissRequest()
            }) {
                Text(text = stringResource(MR.strings.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
    )
}
