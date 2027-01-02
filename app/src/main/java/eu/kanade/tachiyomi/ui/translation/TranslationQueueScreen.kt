package eu.kanade.tachiyomi.ui.translation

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
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.data.telegram.TelegramCloudManager
import eu.kanade.tachiyomi.util.system.toast
import eu.kanade.translation.PersistedTranslationJob
import eu.kanade.translation.PersistedTranslationState
import eu.kanade.translation.TranslationManager
import eu.kanade.translation.model.Translation
import eu.kanade.translation.model.TranslationStage
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.text.DateFormat
import java.util.Date

private data class MergedTranslationQueueItem(
    val chapterId: Long,
    val mangaId: Long,
    val mangaTitle: String,
    val chapterName: String,
    val state: PersistedTranslationState,
    val completedPages: Int,
    val totalPages: Int,
    val progressPercent: Int?,
    val resumeAtMs: Long?,
    val errorMessage: String?,
    val cbzExported: Boolean,
    val cbzExportFailed: Boolean,
    val cbzExportError: String?,
    val telegramUploaded: Boolean,
    val hasLiveEntry: Boolean,
    val updatedAtMs: Long,
)

object TranslationQueueScreen : Screen() {
    @Suppress("unused")
    private fun readResolve(): Any = TranslationQueueScreen

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val translationManager = remember { Injekt.get<TranslationManager>() }
        val telegramCloudManager = remember { Injekt.get<TelegramCloudManager>() }

        val liveQueue by translationManager.queueState.collectAsState()
        val persistedJobs by translationManager.persistedQueueFlow.collectAsState()
        val telegramHistory by telegramCloudManager.transferHistory.collectAsState()
        val statusTick by remember(translationManager) {
            translationManager.statusFlow().map { System.nanoTime() }
        }.collectAsState(initial = 0L)
        var actionTick by remember { mutableIntStateOf(0) }
        var exportingCbzIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

        val uploadedKeys = remember(telegramHistory) {
            telegramHistory
                .filter {
                    it.status.equals("COMPLETED", ignoreCase = true) ||
                        it.status.equals("VERIFIED", ignoreCase = true) ||
                        it.status.contains("enviado", ignoreCase = true) ||
                        it.status.contains("sent", ignoreCase = true) ||
                        it.status.equals("OK", ignoreCase = true)
                }
                .mapTo(mutableSetOf()) { "${it.title.trim().lowercase()}|${it.chapterName.trim().lowercase()}" }
        }

        val items = remember(liveQueue, persistedJobs, uploadedKeys, statusTick, actionTick) {
            mergeTranslationQueue(
                liveQueue = liveQueue,
                persistedJobs = persistedJobs,
                uploadedKeys = uploadedKeys,
            )
        }

        val hasFinished = remember(items) {
            items.any {
                it.state in setOf(
                    PersistedTranslationState.COMPLETED,
                    PersistedTranslationState.FAILED,
                    PersistedTranslationState.CANCELLED,
                )
            }
        }

        Scaffold(
            glassHeader = true,
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(ATMR.strings.translation_queue_title),
                    navigateUp = navigator::pop,
                    scrollBehavior = scrollBehavior,
                    actions = {
                        val actions = buildList {
                            if (liveQueue.isNotEmpty()) {
                                val paused = remember(liveQueue, statusTick, actionTick) {
                                    translationManager.isPaused || !translationManager.isRunning
                                }
                                add(
                                    AppBar.Action(
                                        title = stringResource(
                                            if (paused) ATMR.strings.translation_queue_start_all else ATMR.strings.translation_queue_pause_all,
                                        ),
                                        icon = if (paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                                        onClick = {
                                            if (paused) translationManager.startTranslation() else translationManager.pauseTranslation()
                                            actionTick++
                                        },
                                    ),
                                )
                            }
                            if (hasFinished) {
                                add(
                                    AppBar.Action(
                                        title = stringResource(ATMR.strings.translation_queue_clear_finished),
                                        icon = Icons.Outlined.DeleteSweep,
                                        onClick = {
                                            translationManager.clearFinishedPersistedJobs()
                                            actionTick++
                                        },
                                    ),
                                )
                            }
                        }
                        AppBarActions(actions)
                    },
                )
            },
        ) { contentPadding ->
            if (items.isEmpty()) {
                EmptyScreen(
                    message = stringResource(ATMR.strings.translation_queue_empty),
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
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    item(key = "queue_summary_hint") {
                        val active = items.count { it.state != PersistedTranslationState.COMPLETED && it.state != PersistedTranslationState.FAILED && it.state != PersistedTranslationState.CANCELLED }
                        val done = items.count { it.state == PersistedTranslationState.COMPLETED }
                        val failed = items.count { it.state == PersistedTranslationState.FAILED || it.cbzExportFailed }
                        Text(
                            text = stringResource(ATMR.strings.translation_queue_summary_extended, active, done, failed),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                    }
                    items(items, key = { it.chapterId }) { item ->
                        TranslationQueueItemCard(
                            item = item,
                            exportingCbz = item.chapterId in exportingCbzIds,
                            onResumeOrRetry = {
                                if (item.hasLiveEntry && item.state != PersistedTranslationState.FAILED) {
                                    translationManager.resumeQueuedChapter(item.chapterId)
                                } else {
                                    translationManager.retryPersistedChapter(item.chapterId)
                                }
                            },
                            onRetryCbz = {
                                exportingCbzIds = exportingCbzIds + item.chapterId
                                scope.launch {
                                    val result = translationManager.retryCbzExport(item.chapterId)
                                    exportingCbzIds = exportingCbzIds - item.chapterId
                                    result.onSuccess {
                                        context.toast(ATMR.strings.translation_queue_cbz_retry_ok)
                                    }.onFailure { err ->
                                        context.toast(
                                            context.stringResource(
                                                ATMR.strings.translation_queue_cbz_retry_fail,
                                                err.message ?: err::class.simpleName.orEmpty(),
                                            ),
                                        )
                                    }
                                }
                            },
                            onCancel = { translationManager.cancelChapterById(item.chapterId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TranslationQueueItemCard(
    item: MergedTranslationQueueItem,
    exportingCbz: Boolean,
    onResumeOrRetry: () -> Unit,
    onRetryCbz: () -> Unit,
    onCancel: () -> Unit,
) {
    val stageText = when (item.state) {
        PersistedTranslationState.PENDING -> stringResource(ATMR.strings.translation_queue_stage_pending)
        PersistedTranslationState.EXTRACTING_OCR -> stringResource(ATMR.strings.translation_queue_stage_ocr)
        PersistedTranslationState.TRANSLATING -> stringResource(ATMR.strings.translation_queue_stage_translating)
        PersistedTranslationState.RENDERING -> stringResource(ATMR.strings.translation_queue_stage_rendering)
        PersistedTranslationState.FINALIZING -> stringResource(ATMR.strings.translation_queue_stage_finalizing)
        PersistedTranslationState.WAITING_NETWORK -> stringResource(ATMR.strings.translation_queue_stage_waiting_net)
        PersistedTranslationState.WAITING_TRANSLATOR -> stringResource(ATMR.strings.translation_queue_stage_waiting_translator)
        PersistedTranslationState.PAUSED -> stringResource(ATMR.strings.translation_queue_stage_paused)
        PersistedTranslationState.COMPLETED -> stringResource(ATMR.strings.translation_queue_stage_completed)
        PersistedTranslationState.FAILED -> stringResource(ATMR.strings.translation_queue_stage_failed)
        PersistedTranslationState.CANCELLED -> stringResource(ATMR.strings.translation_queue_stage_cancelled)
    }

    val isActive = item.state in setOf(
        PersistedTranslationState.EXTRACTING_OCR,
        PersistedTranslationState.TRANSLATING,
        PersistedTranslationState.RENDERING,
        PersistedTranslationState.FINALIZING,
    )
    val canResume = item.state in setOf(
        PersistedTranslationState.PAUSED,
        PersistedTranslationState.WAITING_NETWORK,
        PersistedTranslationState.WAITING_TRANSLATOR,
        PersistedTranslationState.PENDING,
    )
    val canRetry = item.state in setOf(
        PersistedTranslationState.FAILED,
        PersistedTranslationState.CANCELLED,
    )
    val canCancel = item.state !in setOf(
        PersistedTranslationState.COMPLETED,
        PersistedTranslationState.CANCELLED,
    )

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.mangaTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = item.chapterName,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canResume || canRetry) {
                        IconButton(onClick = onResumeOrRetry) {
                            Icon(
                                imageVector = if (canRetry) Icons.Outlined.Refresh else Icons.Outlined.PlayArrow,
                                contentDescription = stringResource(
                                    if (canRetry) ATMR.strings.translation_queue_action_retry else ATMR.strings.translation_queue_action_resume,
                                ),
                            )
                        }
                    }
                    if (canCancel) {
                        IconButton(onClick = onCancel) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(ATMR.strings.translation_queue_action_cancel),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stageText,
                    style = MaterialTheme.typography.labelMedium,
                    color = when (item.state) {
                        PersistedTranslationState.FAILED -> MaterialTheme.colorScheme.error
                        PersistedTranslationState.COMPLETED -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (item.totalPages > 0) {
                    Text(
                        text = stringResource(
                            ATMR.strings.translation_queue_pages_progress,
                            item.completedPages.coerceAtMost(item.totalPages),
                            item.totalPages,
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (isActive || (item.progressPercent != null && item.state != PersistedTranslationState.COMPLETED)) {
                val pct = item.progressPercent?.let { it / 100f }
                    ?: if (item.totalPages > 0) item.completedPages.toFloat() / item.totalPages.toFloat() else null
                if (pct != null) {
                    LinearProgressIndicator(
                        progress = { pct.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }

            val resumeAt = item.resumeAtMs
            if (resumeAt != null && resumeAt > System.currentTimeMillis()) {
                val formattedTime = remember(resumeAt) {
                    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(resumeAt))
                }
                Text(
                    text = stringResource(ATMR.strings.translation_queue_resume_at, formattedTime),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item.errorMessage?.takeIf { it.isNotBlank() }?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            if (item.cbzExported) {
                Text(
                    text = stringResource(ATMR.strings.translation_queue_cbz_exported),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            } else if (item.cbzExportFailed) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(
                            ATMR.strings.translation_queue_cbz_failed,
                            item.cbzExportError.orEmpty(),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        enabled = !exportingCbz,
                        onClick = onRetryCbz,
                    ) {
                        Text(stringResource(ATMR.strings.translation_queue_cbz_retry))
                    }
                }
            }

            if (item.telegramUploaded) {
                Text(
                    text = stringResource(ATMR.strings.translation_queue_telegram_sent),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
    }
}

private fun mergeTranslationQueue(
    liveQueue: List<Translation>,
    persistedJobs: List<PersistedTranslationJob>,
    uploadedKeys: Set<String>,
): List<MergedTranslationQueueItem> {
    val persistedById = persistedJobs.associateBy { it.chapterId }
    val merged = linkedMapOf<Long, MergedTranslationQueueItem>()

    liveQueue.forEach { live ->
        val p = persistedById[live.chapter.id]
        val state = when (live.progress.stage) {
            TranslationStage.QUEUED -> PersistedTranslationState.PENDING
            TranslationStage.RECOGNIZING_TEXT -> PersistedTranslationState.EXTRACTING_OCR
            TranslationStage.TRANSLATING -> PersistedTranslationState.TRANSLATING
            TranslationStage.APPLYING_TRANSLATION -> PersistedTranslationState.RENDERING
            TranslationStage.FINALIZING -> PersistedTranslationState.FINALIZING
            TranslationStage.WAITING_NETWORK -> PersistedTranslationState.WAITING_NETWORK
            TranslationStage.WAITING_TRANSLATOR -> PersistedTranslationState.WAITING_TRANSLATOR
            TranslationStage.PAUSED -> PersistedTranslationState.PAUSED
            TranslationStage.COMPLETED -> PersistedTranslationState.COMPLETED
            TranslationStage.FAILED -> PersistedTranslationState.FAILED
            TranslationStage.IDLE -> when (live.status) {
                Translation.State.TRANSLATING -> PersistedTranslationState.TRANSLATING
                Translation.State.TRANSLATED -> PersistedTranslationState.COMPLETED
                Translation.State.ERROR -> PersistedTranslationState.FAILED
                else -> p?.state ?: PersistedTranslationState.PENDING
            }
        }
        val key = "${live.manga.title.trim().lowercase()}|${live.chapter.name.trim().lowercase()}"
        merged[live.chapter.id] = MergedTranslationQueueItem(
            chapterId = live.chapter.id,
            mangaId = live.manga.id,
            mangaTitle = live.manga.title,
            chapterName = live.chapter.name,
            state = state,
            completedPages = live.progress.completedPages,
            totalPages = maxOf(live.progress.totalPages, p?.totalPages ?: 0),
            progressPercent = live.progress.progressPercent ?: p?.progressPercent,
            resumeAtMs = live.progress.resumeAtMs ?: p?.resumeAtMs,
            errorMessage = live.progress.detailMessage ?: p?.errorMessage,
            cbzExported = p?.cbzExported ?: false,
            cbzExportFailed = p?.cbzExportFailed ?: false,
            cbzExportError = p?.cbzExportError,
            telegramUploaded = (p?.telegramUploaded == true) || key in uploadedKeys,
            hasLiveEntry = true,
            updatedAtMs = p?.updatedAtMs ?: System.currentTimeMillis(),
        )
    }

    persistedJobs.forEach { p ->
        if (p.chapterId !in merged) {
            val completed = p.completedStagePages.takeIf { it > 0 } ?: p.completedPages.size
            val key = "${p.mangaTitle.trim().lowercase()}|${p.chapterName.trim().lowercase()}"
            merged[p.chapterId] = MergedTranslationQueueItem(
                chapterId = p.chapterId,
                mangaId = p.mangaId,
                mangaTitle = p.mangaTitle,
                chapterName = p.chapterName,
                state = p.state,
                completedPages = completed,
                totalPages = p.totalPages,
                progressPercent = p.progressPercent,
                resumeAtMs = p.resumeAtMs,
                errorMessage = p.errorMessage,
                cbzExported = p.cbzExported,
                cbzExportFailed = p.cbzExportFailed,
                cbzExportError = p.cbzExportError,
                telegramUploaded = p.telegramUploaded || key in uploadedKeys,
                hasLiveEntry = false,
                updatedAtMs = p.updatedAtMs,
            )
        }
    }

    return merged.values.sortedWith(
        compareBy<MergedTranslationQueueItem> { stateSortOrder(it.state) }
            .thenByDescending { it.cbzExportFailed }
            .thenByDescending { it.updatedAtMs },
    )
}

private fun stateSortOrder(state: PersistedTranslationState): Int = when (state) {
    PersistedTranslationState.EXTRACTING_OCR,
    PersistedTranslationState.TRANSLATING,
    PersistedTranslationState.RENDERING,
    PersistedTranslationState.FINALIZING,
    -> 0
    PersistedTranslationState.PENDING -> 1
    PersistedTranslationState.WAITING_NETWORK,
    PersistedTranslationState.WAITING_TRANSLATOR,
    -> 2
    PersistedTranslationState.PAUSED -> 3
    PersistedTranslationState.FAILED -> 4
    PersistedTranslationState.COMPLETED -> 5
    PersistedTranslationState.CANCELLED -> 6
}
