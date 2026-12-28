package eu.kanade.presentation.manga.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.extension.novel.download.NovelDownloadManager
import eu.kanade.tachiyomi.ui.download.NovelDownloadQueueScreen
import eu.kanade.tachiyomi.ui.manga.ChapterList
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.i18n.stringResource as mokoStringResource

@Composable
internal fun NovelQueueDialog(
    chapters: List<ChapterList.Item>,
    onRetry: (List<ChapterList.Item>) -> Unit,
    onDismiss: () -> Unit,
    mangaId: Long? = chapters.firstOrNull()?.chapter?.mangaId,
) {
    val navigator = LocalNavigator.current
    val manager = NovelDownloadManager
    val failures by manager.failedDownloads.collectAsState()
    val warnings by manager.chapterWarnings.collectAsState()
    val active by manager.downloadingChapters.collectAsState()
    val pending by manager.pendingDownloads.collectAsState()
    val pausedAll by manager.downloadsPaused.collectAsState()
    val pausedMangaIds by manager.pausedMangaIds.collectAsState()
    val isWorkPaused = mangaId != null && mangaId in pausedMangaIds
    val failed = remember(chapters, failures) { chapters.filter { it.chapter.id in failures } }
    val saved = remember(chapters, warnings, failures) {
        chapters.filter { it.chapter.id in warnings && it.chapter.id !in failures }
    }
    val running = remember(chapters, active, pending) {
        chapters.count { it.chapter.id in active || it.chapter.id in pending }
    }
    val useGlass = tachiyomi.presentation.core.components.material.LocalGlassMode.current !=
        tachiyomi.presentation.core.components.material.GlassMode.OFF
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (useGlass) {
            androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
        } else {
            androidx.compose.material3.AlertDialogDefaults.containerColor
        },
        title = { Text(stringResource(R.string.novel_dl_queue)) },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    val label = when {
                        pausedAll -> stringResource(R.string.novel_dl_paused)
                        isWorkPaused -> mokoStringResource(ATMR.strings.novel_dl_work_paused)
                        running == 0 && failed.isEmpty() && saved.isEmpty() -> stringResource(R.string.novel_dl_empty)
                        else -> stringResource(R.string.novel_dl_running, running)
                    }
                    Text(label)
                }
                if (mangaId != null) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                onClick = { manager.setMangaPaused(mangaId, !isWorkPaused) },
                            ) {
                                Text(
                                    mokoStringResource(
                                        if (isWorkPaused) ATMR.strings.novel_dl_resume_work else ATMR.strings.novel_dl_pause_work,
                                    ),
                                )
                            }
                            TextButton(
                                onClick = { manager.setPaused(!pausedAll) },
                            ) {
                                Text(
                                    mokoStringResource(
                                        if (pausedAll) ATMR.strings.novel_dl_resume_all else ATMR.strings.novel_dl_pause_all,
                                    ),
                                )
                            }
                        }
                    }
                }
                if (failed.isNotEmpty()) {
                    item {
                        QueueHeading(stringResource(R.string.novel_dl_failures, failed.size))
                        if (!pausedAll && !isWorkPaused) {
                            TextButton(onClick = {
                                manager.retryFailedChapters(failed.map { it.chapter.id })
                                onDismiss()
                            }) { Text(stringResource(R.string.novel_dl_retry, failed.size)) }
                        }
                    }
                    items(failed) { QueueEntry(it.chapter.name, failures[it.chapter.id].orEmpty(), true) }
                }
                if (saved.isNotEmpty()) {
                    item { QueueHeading(stringResource(R.string.novel_dl_warnings, saved.size)) }
                    items(saved) { QueueEntry(it.chapter.name, warnings[it.chapter.id].orEmpty(), false) }
                }
            }
        },
        confirmButton = {
            if (navigator != null) {
                TextButton(
                    onClick = {
                        onDismiss()
                        navigator.push(NovelDownloadQueueScreen)
                    },
                ) {
                    Text(mokoStringResource(ATMR.strings.novel_dl_queue_open))
                }
            } else {
                TextButton(onClick = { manager.setPaused(!pausedAll) }) {
                    Text(
                        mokoStringResource(
                            if (pausedAll) ATMR.strings.novel_dl_resume_all else ATMR.strings.novel_dl_pause_all,
                        ),
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.novel_dl_close)) }
        },
    )
}

@Composable
private fun QueueHeading(title: String) {
    Text(title, modifier = Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
}

@Composable
private fun QueueEntry(title: String, reason: String, failed: Boolean) {
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = reason,
            style = MaterialTheme.typography.bodySmall,
            color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
