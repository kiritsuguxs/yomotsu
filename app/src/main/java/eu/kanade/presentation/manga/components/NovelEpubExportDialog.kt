package eu.kanade.presentation.manga.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.tachiyomi.extension.novel.epub.NovelEpubExportOptions
import eu.kanade.tachiyomi.extension.novel.epub.NovelEpubExporter
import eu.kanade.tachiyomi.extension.novel.epub.NovelEpubReadiness
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.i18n.MR
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun NovelEpubExportDialog(
    manga: Manga,
    chapters: List<Chapter>,
    initialPreferTranslated: Boolean,
    fallbackChaptersContent: Map<Long, String> = emptyMap(),
    onDismiss: () -> Unit,
    onConfirm: (NovelEpubExportOptions) -> Unit,
) {
    var preferTranslated by remember { mutableStateOf(initialPreferTranslated) }
    var readiness by remember { mutableStateOf<NovelEpubReadiness?>(null) }

    LaunchedEffect(manga.id, chapters.size, preferTranslated, fallbackChaptersContent.size) {
        readiness = NovelEpubExporter.inspectReadiness(
            manga = manga,
            chapters = chapters,
            preferTranslated = preferTranslated,
            fallbackChaptersContent = fallbackChaptersContent,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(ATMR.strings.novel_epub_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val options = listOf(
                    false to stringResource(ATMR.strings.novel_epub_mode_original),
                    true to stringResource(ATMR.strings.novel_epub_mode_translated),
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    options.forEachIndexed { index, (translated, label) ->
                        SegmentedButton(
                            selected = preferTranslated == translated,
                            onClick = { preferTranslated = translated },
                            shape = SegmentedButtonDefaults.itemShape(index, options.size),
                        ) {
                            Text(label, maxLines = 1)
                        }
                    }
                }
                val info = readiness
                if (info != null) {
                    Text(
                        text = stringResource(
                            ATMR.strings.novel_epub_readiness_summary,
                            info.readyChapters,
                            info.totalChapters,
                            info.languageTag,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (info.missingChapters > 0) {
                        Text(
                            text = stringResource(
                                ATMR.strings.novel_epub_missing_warning,
                                info.missingChapters,
                                info.missingSampleNames.joinToString(),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    if (info.staleCacheOnlyCount > 0) {
                        Text(
                            text = stringResource(
                                ATMR.strings.novel_epub_stale_cache_note,
                                info.staleCacheOnlyCount,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            val info = readiness
            val canExport = info != null && info.readyChapters > 0
            val buttonLabel = when {
                info == null -> stringResource(ATMR.strings.novel_epub_export_action, 0)
                info.missingChapters > 0 -> stringResource(ATMR.strings.novel_epub_export_partial_confirm, info.readyChapters)
                else -> stringResource(ATMR.strings.novel_epub_export_action, info.readyChapters)
            }
            TextButton(
                enabled = canExport,
                onClick = {
                    onConfirm(
                        NovelEpubExportOptions(
                            preferTranslated = preferTranslated,
                            allowPartialExport = true,
                        ),
                    )
                },
            ) {
                Text(buttonLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(MR.strings.action_cancel))
            }
        },
    )
}
