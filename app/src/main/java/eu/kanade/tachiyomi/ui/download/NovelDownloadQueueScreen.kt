package eu.kanade.tachiyomi.ui.download

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.extension.novel.download.NovelDownloadManager
import eu.kanade.tachiyomi.extension.novel.download.NovelQueueFailure
import eu.kanade.tachiyomi.extension.novel.download.NovelQueuePendingItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.domain.chapter.interactor.GetChapter
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

private data class NovelQueueGroupUi(
    val mangaId: Long,
    val title: String,
    val pending: List<NovelQueuePendingItem>,
    val failures: List<NovelQueueFailure>,
    val isWorkPaused: Boolean,
)

object NovelDownloadQueueScreen : Screen() {
    @Suppress("unused")
    private fun readResolve(): Any = NovelDownloadQueueScreen

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val snapshot by NovelDownloadManager.queueSnapshot.collectAsState()
        val downloadingIds by NovelDownloadManager.downloadingChapters.collectAsState()
        val getManga = remember { Injekt.get<GetManga>() }
        val getChapter = remember { Injekt.get<GetChapter>() }

        var mangaTitles by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
        var chapterNames by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }

        val mangaIds = remember(snapshot) {
            buildSet {
                snapshot.pending.forEach { add(it.mangaId) }
                snapshot.failures.forEach { add(it.mangaId) }
            }
        }
        val chapterIds = remember(snapshot) {
            buildSet {
                snapshot.pending.forEach { add(it.chapterId) }
                snapshot.failures.forEach { add(it.chapterId) }
            }
        }

        LaunchedEffect(mangaIds, chapterIds) {
            val loadedTitles = withContext(Dispatchers.IO) {
                mangaIds.mapNotNull { id ->
                    getManga.await(id)?.title?.let { id to it }
                }.toMap()
            }
            val loadedChapters = withContext(Dispatchers.IO) {
                chapterIds.mapNotNull { id ->
                    getChapter.await(id)?.name?.let { id to it }
                }.toMap()
            }
            mangaTitles = loadedTitles
            chapterNames = loadedChapters
        }

        val groups = remember(snapshot, mangaTitles) {
            val pendingByManga = snapshot.pending.groupBy { it.mangaId }
            val failuresByManga = snapshot.failures.groupBy { it.mangaId }
            val allMangaIds = (pendingByManga.keys + failuresByManga.keys).sorted()
            allMangaIds.map { mangaId ->
                NovelQueueGroupUi(
                    mangaId = mangaId,
                    title = mangaTitles[mangaId] ?: "",
                    pending = pendingByManga[mangaId].orEmpty(),
                    failures = failuresByManga[mangaId].orEmpty(),
                    isWorkPaused = mangaId in snapshot.pausedMangaIds,
                )
            }
        }

        Scaffold(
            glassHeader = true,
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(ATMR.strings.novel_dl_queue_title),
                    navigateUp = navigator::pop,
                    scrollBehavior = scrollBehavior,
                    actions = {
                        val pauseActionTitle = stringResource(
                            if (snapshot.pausedAll) ATMR.strings.novel_dl_resume_all else ATMR.strings.novel_dl_pause_all,
                        )
                        val actions = buildList {
                            if (snapshot.failures.isNotEmpty()) {
                                add(
                                    AppBar.Action(
                                        title = stringResource(
                                            ATMR.strings.novel_dl_retry_all_failed,
                                            snapshot.failures.size,
                                        ),
                                        icon = Icons.Outlined.Refresh,
                                        onClick = {
                                            NovelDownloadManager.retryFailedChapters(
                                                snapshot.failures.map { it.chapterId },
                                            )
                                        },
                                    ),
                                )
                            }
                            add(
                                AppBar.Action(
                                    title = pauseActionTitle,
                                    icon = if (snapshot.pausedAll) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                                    onClick = { NovelDownloadManager.setPaused(!snapshot.pausedAll) },
                                ),
                            )
                        }
                        AppBarActions(actions)
                    },
                )
            },
        ) { contentPadding ->
            if (groups.isEmpty()) {
                EmptyScreen(
                    message = stringResource(ATMR.strings.novel_dl_empty_global),
                    modifier = Modifier.padding(contentPadding),
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = contentPadding.calculateTopPadding() + 12.dp,
                        bottom = contentPadding.calculateBottomPadding() + 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (snapshot.pausedAll) {
                        item(key = "global_paused_banner") {
                            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(ATMR.strings.novel_dl_all_paused),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    TextButton(onClick = { NovelDownloadManager.setPaused(false) }) {
                                        Text(stringResource(ATMR.strings.novel_dl_resume_all))
                                    }
                                }
                            }
                        }
                    }

                    items(groups, key = { it.mangaId }) { group ->
                        NovelQueueGroupCard(
                            group = group,
                            downloadingIds = downloadingIds,
                            chapterNames = chapterNames,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NovelQueueGroupCard(
    group: NovelQueueGroupUi,
    downloadingIds: Set<Long>,
    chapterNames: Map<Long, String>,
) {
    val displayTitle = group.title.ifBlank {
        stringResource(ATMR.strings.novel_dl_unknown_work, group.mangaId)
    }
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = stringResource(
                            ATMR.strings.novel_dl_queue_summary,
                            group.pending.size,
                            group.failures.size,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (group.isWorkPaused) {
                        Text(
                            text = stringResource(ATMR.strings.novel_dl_work_paused),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { NovelDownloadManager.setMangaPaused(group.mangaId, !group.isWorkPaused) },
                    ) {
                        Icon(
                            imageVector = if (group.isWorkPaused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                            contentDescription = stringResource(
                                if (group.isWorkPaused) ATMR.strings.novel_dl_resume_work else ATMR.strings.novel_dl_pause_work,
                            ),
                        )
                    }
                    IconButton(
                        onClick = { NovelDownloadManager.cancelMangaDownloads(group.mangaId) },
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(ATMR.strings.novel_dl_cancel_work),
                        )
                    }
                }
            }

            if (group.failures.isNotEmpty()) {
                HorizontalDivider()
                TextButton(
                    onClick = {
                        NovelDownloadManager.retryFailedChapters(group.failures.map { it.chapterId })
                    },
                ) {
                    Text(stringResource(ATMR.strings.novel_dl_retry_all_failed, group.failures.size))
                }
                group.failures.forEach { failure ->
                    val stepLabel = when (failure.failedStep) {
                        "restore" -> stringResource(ATMR.strings.novel_dl_step_restore)
                        "translation" -> stringResource(ATMR.strings.novel_dl_step_translation)
                        "mirror" -> stringResource(ATMR.strings.novel_dl_step_mirror)
                        else -> stringResource(ATMR.strings.novel_dl_step_download)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = chapterNames[failure.chapterId] ?: "#${failure.chapterId}",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "$stepLabel: ${failure.reason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Row {
                            IconButton(
                                onClick = {
                                    NovelDownloadManager.retryFailedChapters(listOf(failure.chapterId))
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = stringResource(ATMR.strings.novel_dl_retry_all_failed, 1),
                                )
                            }
                            IconButton(
                                onClick = { NovelDownloadManager.clearFailed(failure.chapterId) },
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(ATMR.strings.novel_dl_clear_failed),
                                )
                            }
                        }
                    }
                }
            }

            if (group.pending.isNotEmpty()) {
                HorizontalDivider()
                group.pending.forEach { pending ->
                    val active = pending.chapterId in downloadingIds
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = chapterNames[pending.chapterId] ?: "#${pending.chapterId}",
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(
                                    if (active) ATMR.strings.novel_dl_downloading_status else ATMR.strings.novel_dl_pending_status,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = { NovelDownloadManager.cancelDownload(pending.chapterId) },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(ATMR.strings.novel_dl_cancel_work),
                            )
                        }
                    }
                }
            }
        }
    }
}
