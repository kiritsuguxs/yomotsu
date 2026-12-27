package eu.kanade.presentation.history.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import eu.kanade.presentation.theme.TachiyomiPreviewTheme
import tachiyomi.i18n.MR
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.components.LabeledCheckbox
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun HistoryDeleteDialog(
    onDismissRequest: () -> Unit,
    onDelete: (Boolean) -> Unit,
) {
    var removeEverything by remember { mutableStateOf(false) }

    AlertDialog(
        title = {
            Text(text = stringResource(MR.strings.action_remove))
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                Text(text = stringResource(MR.strings.dialog_with_checkbox_remove_description))

                LabeledCheckbox(
                    label = stringResource(MR.strings.dialog_with_checkbox_reset),
                    checked = removeEverything,
                    onCheckedChange = { removeEverything = it },
                )
            }
        },
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(onClick = {
                onDelete(removeEverything)
                onDismissRequest()
            }) {
                Text(text = stringResource(MR.strings.action_remove))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
    )
}

@Composable
fun HistoryDeleteAllDialog(
    onDismissRequest: () -> Unit,
    onDelete: () -> Unit,
    mediaFilter: String = "ALL",
    matchingCount: Int = 0,
    totalCount: Int = 0,
    onDeleteFiltered: (() -> Unit)? = null,
) {
    val isFiltered = mediaFilter != "ALL" && onDeleteFiltered != null
    val mediaLabel = when (mediaFilter) {
        "ANIME" -> stringResource(ATMR.strings.history_media_anime)
        "NOVEL" -> stringResource(ATMR.strings.history_media_novel)
        "MANGA" -> stringResource(ATMR.strings.history_media_manga)
        else -> mediaFilter
    }
    AlertDialog(
        title = {
            Text(text = stringResource(MR.strings.action_remove_everything))
        },
        text = {
            if (isFiltered) {
                Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                    Text(
                        text = stringResource(
                            ATMR.strings.history_clear_filtered_confirmation,
                            mediaLabel,
                        ),
                    )
                    TextButton(
                        onClick = {
                            onDelete()
                            onDismissRequest()
                        },
                    ) {
                        Text(
                            text = stringResource(ATMR.strings.history_clear_all_global, totalCount),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            } else {
                Text(text = stringResource(MR.strings.clear_history_confirmation))
            }
        },
        onDismissRequest = onDismissRequest,
        confirmButton = {
            if (isFiltered) {
                TextButton(
                    enabled = matchingCount > 0,
                    onClick = {
                        onDeleteFiltered?.invoke()
                        onDismissRequest()
                    },
                ) {
                    Text(text = stringResource(ATMR.strings.history_clear_only_media, matchingCount))
                }
            } else {
                TextButton(onClick = {
                    onDelete()
                    onDismissRequest()
                }) {
                    Text(text = stringResource(MR.strings.action_ok))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
    )
}

@PreviewLightDark
@Composable
private fun HistoryDeleteDialogPreview() {
    TachiyomiPreviewTheme {
        HistoryDeleteDialog(
            onDismissRequest = {},
            onDelete = {},
        )
    }
}
