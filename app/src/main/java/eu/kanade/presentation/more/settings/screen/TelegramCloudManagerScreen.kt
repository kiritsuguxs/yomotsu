package eu.kanade.presentation.more.settings.screen

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import tachiyomi.presentation.core.components.material.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import eu.kanade.tachiyomi.data.telegram.TelegramCloudDestination
import eu.kanade.tachiyomi.data.telegram.TelegramWorkDestination
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.components.AppBarTitle
import eu.kanade.presentation.components.SearchToolbar
import eu.kanade.presentation.util.Screen
import eu.kanade.tachiyomi.data.telegram.CloudManga
import eu.kanade.tachiyomi.data.telegram.LocalScanSeries
import eu.kanade.tachiyomi.data.telegram.TelegramCloudManager
import androidx.compose.ui.platform.LocalContext
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class TelegramCloudManagerScreen(
    private val initialTopicTargetWork: Pair<Long, String>? = null,
) : Screen() {

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val cloudManager = remember { Injekt.get<TelegramCloudManager>() }
        val telegramPrefs = remember { Injekt.get<tachiyomi.domain.telegram.TelegramPreferences>() }
        val networkHelper = remember { Injekt.get<eu.kanade.tachiyomi.network.NetworkHelper>() }
        val scope = rememberCoroutineScope()
        val snackbarHostState = remember { SnackbarHostState() }

        var mangas by remember { mutableStateOf(cloudManager.getCloudIndex()) }
        var searchQuery by remember { mutableStateOf<String?>(null) }
        var isSyncing by remember { mutableStateOf(false) }
        val expandedMap = remember { mutableStateMapOf<String, Boolean>() }
        var mangaToDelete by remember { mutableStateOf<CloudManga?>(null) }
        var topicTargetWork by remember { mutableStateOf(initialTopicTargetWork) }
        var workDestinationsVersion by remember { mutableStateOf(0) }
        val localQueue by cloudManager.localUploadQueue.collectAsState()
        val isLocalQueueRunning by cloudManager.isLocalQueueRunning.collectAsState()
        var showLocalPicker by remember { mutableStateOf(false) }
        var localScanLoading by remember { mutableStateOf(false) }
        var localSeries by remember { mutableStateOf<List<LocalScanSeries>>(emptyList()) }

        val filteredMangas = remember(mangas, searchQuery) {
            val query = searchQuery?.trim()
            if (query.isNullOrEmpty()) {
                mangas
            } else {
                mangas.filter { it.title.contains(query, ignoreCase = true) }
            }
        }
        LaunchedEffect(Unit) {
            cloudManager.initializeTdlib()
            mangas = cloudManager.getCloudIndex()
        }

        val openLocalPicker = {
            showLocalPicker = true
            localScanLoading = true
            scope.launch {
                try {
                    localSeries = cloudManager.scanLocalSourceSeries()
                } finally {
                    localScanLoading = false
                }
            }
        }

        Scaffold(
            glassHeader = true,
            topBar = {
                SearchToolbar(
                    titleContent = { AppBarTitle(stringResource(MR.strings.telegram_cloud_toolbar_title)) },
                    searchQuery = searchQuery,
                    onChangeSearchQuery = { searchQuery = it },
                    placeholderText = stringResource(MR.strings.telegram_cloud_search_hint),
                    navigateUp = { navigator.pop() },
                    actions = {
                        IconButton(
                            onClick = {
                                openLocalPicker()
                            },
                        ) {
                            Icon(Icons.Outlined.CloudUpload, contentDescription = stringResource(MR.strings.telegram_cloud_send_from_local))
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    isSyncing = true
                                    try {
                                        mangas = cloudManager.syncFromTelegram()
                                    } catch (_: Exception) {
                                    } finally {
                                        isSyncing = false
                                    }
                                }
                            },
                            enabled = !isSyncing
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Outlined.CloudSync, contentDescription = stringResource(MR.strings.telegram_cloud_sync_action))
                            }
                        }
                    }
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                if (localQueue.isNotEmpty()) {
                    val pendingOrActive = localQueue.count {
                        it.status == "PENDING" || it.status == "PACKAGING" || it.status == "UPLOADING" || it.status == "VERIFYING"
                    }
                    val completedCount = localQueue.count { it.status == "COMPLETED" }
                    val failedCount = localQueue.count { it.status == "FAILED" || it.status == "CANCELLED" }
                    val totalActiveOrDone = localQueue.count { it.status != "SKIPPED_DUPLICATE" }.coerceAtLeast(1)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    MR.strings.telegram_cloud_queue_summary,
                                    completedCount,
                                    totalActiveOrDone,
                                    pendingOrActive,
                                    failedCount,
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            val activeItem = localQueue.firstOrNull {
                                it.status == "PACKAGING" || it.status == "UPLOADING" || it.status == "VERIFYING"
                            }
                            if (activeItem != null) {
                                Text(
                                    text = "${activeItem.mangaTitle} — ${activeItem.chapterName} (${activeItem.status})",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isLocalQueueRunning || pendingOrActive > 0) {
                                LinearProgressIndicator(
                                    progress = { (completedCount.toFloat() / totalActiveOrDone.toFloat()).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (pendingOrActive > 0 || isLocalQueueRunning) {
                                    TextButton(onClick = { cloudManager.cancelLocalUploadQueue() }) {
                                        Text(stringResource(MR.strings.action_cancel))
                                    }
                                }
                                if (failedCount > 0) {
                                    TextButton(onClick = { cloudManager.retryFailedLocalUploads() }) {
                                        Text(stringResource(MR.strings.action_retry))
                                    }
                                }
                                if (!isLocalQueueRunning && pendingOrActive == 0) {
                                    TextButton(onClick = { cloudManager.clearCompletedLocalQueue() }) {
                                        Text(stringResource(MR.strings.telegram_cloud_queue_clear))
                                    }
                                }
                            }
                        }
                    }
                }
                if (mangas.isEmpty() && !isSyncing) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CloudUpload,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(MR.strings.telegram_cloud_empty_local),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(MR.strings.telegram_cloud_empty_local_description),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                        Button(
                            onClick = { openLocalPicker() }
                        ) {
                            Icon(Icons.Outlined.CloudUpload, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(MR.strings.telegram_cloud_send_from_local))
                        }
                    }
                } else if (filteredMangas.isEmpty() && !searchQuery.isNullOrBlank()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                            modifier = Modifier.size(64.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(MR.strings.no_results_found),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(MR.strings.telegram_cloud_no_results_for, searchQuery?.trim() ?: ""),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(filteredMangas, key = { index, manga -> "${index}_${manga.title}" }) { _, manga ->
                            val isExpanded = expandedMap[manga.title] == true

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.MenuBook,
                                            contentDescription = null,
                                            modifier = Modifier.size(32.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            val workDest = remember(manga.title, workDestinationsVersion) {
                                                TelegramCloudDestination.findWorkDestination(telegramPrefs, mangaTitle = manga.title)
                                            }
                                            Text(
                                                text = manga.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = stringResource(MR.strings.telegram_cloud_chapters_count, manga.chapters.size),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            val destSummary = when {
                                                workDest?.topicId != null -> stringResource(
                                                    tachiyomi.i18n.at.ATMR.strings.telegram_topic_number,
                                                    workDest.topicId,
                                                ) + (workDest.topicTitle?.let { " ($it)" } ?: "")
                                                workDest?.chatId?.isNotBlank() == true -> stringResource(
                                                    tachiyomi.i18n.at.ATMR.strings.telegram_chat_label,
                                                    workDest.chatId,
                                                )
                                                else -> stringResource(
                                                    tachiyomi.i18n.at.ATMR.strings.telegram_default_global_destination,
                                                )
                                            }
                                            Text(
                                                text = destSummary,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (workDest != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        IconButton(
                                            onClick = { topicTargetWork = 0L to manga.title },
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Forum,
                                                contentDescription = "Definir chat/tópico desta obra",
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                        IconButton(
                                            onClick = { mangaToDelete = manga },
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Delete,
                                                contentDescription = stringResource(MR.strings.telegram_cloud_delete_manga),
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        }
                                        IconButton(onClick = { expandedMap[manga.title] = !isExpanded }) {
                                            Icon(
                                                imageVector = if (isExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                                contentDescription = null
                                            )
                                        }
                                    }

                                    if (isExpanded) {
                                        Spacer(modifier = Modifier.height(12.dp))
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            manga.chapters.forEach { chapter ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 4.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = chapter.name,
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        IconButton(
                                                            onClick = {
                                                                scope.launch {
                                                                    snackbarHostState.showSnackbar(context.stringResource(MR.strings.telegram_cloud_deleting_chapter, chapter.name))
                                                                    cloudManager.deleteChapter(manga.title, chapter, isNovel = manga.isNovel)
                                                                    mangas = cloudManager.getCloudIndex()
                                                                    snackbarHostState.showSnackbar(context.stringResource(MR.strings.telegram_cloud_chapter_deleted, chapter.name))
                                                                }
                                                            },
                                                            modifier = Modifier.size(32.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Outlined.Delete,
                                                                contentDescription = stringResource(MR.strings.telegram_cloud_delete_chapter),
                                                                modifier = Modifier.size(18.dp),
                                                                tint = MaterialTheme.colorScheme.error
                                                            )
                                                        }
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (mangaToDelete != null) {
            val target = mangaToDelete!!
            AlertDialog(
                onDismissRequest = { mangaToDelete = null },
                title = { Text(stringResource(MR.strings.telegram_cloud_delete_manga_dialog_title)) },
                text = { Text(stringResource(MR.strings.telegram_cloud_delete_manga_dialog_text, target.title, target.chapters.size)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val title = target.title
                            mangaToDelete = null
                            scope.launch {
                                snackbarHostState.showSnackbar(context.stringResource(MR.strings.telegram_cloud_deleting_manga, title))
                                val ok = cloudManager.deleteManga(title, isNovel = target.isNovel)
                                mangas = cloudManager.getCloudIndex()
                                if (ok) {
                                    snackbarHostState.showSnackbar(context.stringResource(MR.strings.telegram_cloud_manga_deleted, title))
                                }
                            }
                        }
                    ) {
                        Text(stringResource(MR.strings.action_delete), color = MaterialTheme.colorScheme.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { mangaToDelete = null }) {
                        Text(stringResource(MR.strings.action_cancel))
                    }
                }
            )
        }

        if (showLocalPicker) {
            AlertDialog(
                onDismissRequest = { showLocalPicker = false },
                title = { Text(stringResource(MR.strings.telegram_cloud_send_from_local)) },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(MR.strings.telegram_cloud_local_safety_promise),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (localScanLoading) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(stringResource(MR.strings.telegram_cloud_scanning_local))
                            }
                        } else if (localSeries.isEmpty()) {
                            Text(
                                text = stringResource(MR.strings.telegram_cloud_local_empty),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.height(280.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(localSeries, key = { it.dirName }) { series ->
                                    val sizeMb = String.format(java.util.Locale.US, "%.1f MB", series.totalBytes / (1024.0 * 1024.0))
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                val seriesDest = remember(series.title, workDestinationsVersion) {
                                                    TelegramCloudDestination.findWorkDestination(telegramPrefs, mangaTitle = series.title)
                                                }
                                                Text(
                                                    text = series.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = "${series.chaptersCount} caps • $sizeMb" +
                                                        (if (series.duplicateCount > 0) " • " + stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_chapters_meta_cloud, series.duplicateCount) else "") +
                                                        (if (series.over20MbCount > 0) " • >20MB (${series.over20MbCount})" else "") +
                                                        (if (seriesDest?.topicId != null) " • " + stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_topic_number, seriesDest.topicId) else ""),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            IconButton(
                                                onClick = { topicTargetWork = 0L to series.title },
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Forum,
                                                    contentDescription = stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_set_topic_action),
                                                    tint = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    scope.launch {
                                                        val added = cloudManager.enqueueLocalScanSeries(series)
                                                        snackbarHostState.showSnackbar(
                                                            context.stringResource(MR.strings.telegram_cloud_send_queued_toast, added),
                                                        )
                                                    }
                                                },
                                            ) {
                                                Text(stringResource(MR.strings.telegram_cloud_send_action_short))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    if (!localScanLoading && localSeries.isNotEmpty()) {
                        Button(
                            onClick = {
                                showLocalPicker = false
                                scope.launch {
                                    var total = 0
                                    for (s in localSeries) {
                                        total += cloudManager.enqueueLocalScanSeries(s)
                                    }
                                    snackbarHostState.showSnackbar(
                                        context.stringResource(MR.strings.telegram_cloud_send_queued_toast, total),
                                    )
                                }
                            },
                        ) {
                            Text(stringResource(MR.strings.telegram_cloud_send_all_local))
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showLocalPicker = false }) {
                        Text(stringResource(MR.strings.action_close))
                    }
                },
            )
        }

        val targetWork = topicTargetWork
        if (targetWork != null) {
            val (targetMangaId, targetMangaTitle) = targetWork
            var targetSourceId by remember(targetWork) { mutableStateOf(0L) }
            LaunchedEffect(targetMangaId) {
                if (targetMangaId > 0L) {
                    targetSourceId = withContext(Dispatchers.IO) {
                        Injekt.get<tachiyomi.domain.manga.interactor.GetManga>().await(targetMangaId)?.source ?: 0L
                    }
                }
            }
            val existingDest = remember(targetMangaId, targetMangaTitle, targetSourceId, workDestinationsVersion) {
                TelegramCloudDestination.findWorkDestination(telegramPrefs, targetMangaId, targetMangaTitle, targetSourceId)
            }
            val conflictingDests = remember(targetMangaId, targetMangaTitle, workDestinationsVersion) {
                TelegramCloudDestination.findConflictingWorkDestinations(
                    preferences = telegramPrefs,
                    mangaTitle = targetMangaTitle,
                    excludeMangaId = targetMangaId,
                )
            }
            val knownTopics = remember(workDestinationsVersion) {
                TelegramCloudDestination.loadKnownTopics(telegramPrefs)
            }
            var chatInput by remember(targetWork) { mutableStateOf(existingDest?.chatId.orEmpty()) }
            var topicInput by remember(targetWork) {
                mutableStateOf(existingDest?.topicId?.toString().orEmpty())
            }
            var topicTitleInput by remember(targetWork) {
                mutableStateOf(existingDest?.topicTitle.orEmpty())
            }
            var topicError by remember(targetWork) { mutableStateOf<String?>(null) }
            var creatingTopic by remember(targetWork) { mutableStateOf(false) }

            AlertDialog(
                onDismissRequest = { if (!creatingTopic) topicTargetWork = null },
                title = { Text(stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_topic_dialog_title, targetMangaTitle)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_topics_help),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (conflictingDests.isNotEmpty()) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_topics_conflict_warning),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                conflictingDests.forEach { conflict ->
                                    val cChat = conflict.chatId.ifBlank { stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_global_label) }
                                    val cTopic = conflict.topicId?.let { "#$it" + (conflict.topicTitle?.let { t -> " ($t)" } ?: "") } ?: stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_no_topic)
                                    val cId = if (conflict.mangaId > 0L) stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_old_id_label, conflict.mangaId) else stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_legacy_title_rule)
                                    Text(
                                        text = "• $cId → Chat $cChat · $cTopic",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = chatInput,
                            onValueChange = { chatInput = it },
                            label = { Text(stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_chat_id_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = topicInput,
                            onValueChange = { raw ->
                                topicError = null
                                val parsed = TelegramCloudDestination.parseTopicInput(raw)
                                if (parsed != null && raw.contains("t.me/", ignoreCase = true)) {
                                    topicInput = parsed.topicId.toString()
                                    if (!parsed.chatIdHint.isNullOrBlank() && parsed.chatIdHint.startsWith("-100")) {
                                        chatInput = parsed.chatIdHint
                                    }
                                } else {
                                    topicInput = raw
                                }
                            },
                            label = { Text(stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_topic_id_or_link_label)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = topicTitleInput,
                            onValueChange = { topicTitleInput = it },
                            label = { Text(stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_topic_label_optional)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (knownTopics.isNotEmpty()) {
                            Text(
                                text = stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_recent_topics),
                                style = MaterialTheme.typography.labelMedium,
                            )
                            knownTopics.take(4).forEach { kt ->
                                TextButton(
                                    onClick = {
                                        chatInput = kt.chatId
                                        topicInput = kt.topicId.toString()
                                        topicTitleInput = kt.title
                                    },
                                ) {
                                    Text("#${kt.topicId} • ${kt.title} (${kt.chatId})")
                                }
                            }
                        }
                        if (telegramPrefs.botToken.get().isNotBlank() &&
                            (chatInput.trim().ifBlank { telegramPrefs.chatId.get().trim() }).toLongOrNull() != null
                        ) {
                            OutlinedButton(
                                enabled = !creatingTopic,
                                onClick = {
                                    creatingTopic = true
                                    topicError = null
                                    scope.launch {
                                        val effectiveChat = chatInput.trim().ifBlank { telegramPrefs.chatId.get().trim() }.toLong()
                                        val res = TelegramCloudDestination.createForumTopicViaBotApi(
                                            client = networkHelper.client,
                                            botToken = telegramPrefs.botToken.get(),
                                            chatId = effectiveChat,
                                            name = targetMangaTitle,
                                            preferences = telegramPrefs,
                                        )
                                        creatingTopic = false
                                        res.onSuccess { created ->
                                            chatInput = created.chatId
                                            topicInput = created.topicId.toString()
                                            topicTitleInput = created.title
                                            workDestinationsVersion++
                                        }.onFailure { err ->
                                            topicError = err.message
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (creatingTopic) stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_creating_topic) else stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_create_topic_via_bot, targetMangaTitle.take(24)))
                            }
                        }
                        if (!topicError.isNullOrBlank()) {
                            Text(
                                text = topicError!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        enabled = !creatingTopic,
                        onClick = {
                            val trimmedTopic = topicInput.trim()
                            val parsedTopic = if (trimmedTopic.isEmpty()) {
                                null
                            } else {
                                TelegramCloudDestination.parseTopicInput(trimmedTopic)?.topicId
                                    ?: run {
                                        topicError = context.getString(tachiyomi.i18n.at.ATMR.strings.telegram_invalid_topic_error.resourceId)
                                        return@Button
                                    }
                            }
                            TelegramCloudDestination.upsertWorkDestination(
                                telegramPrefs,
                                TelegramWorkDestination(
                                    mangaId = targetMangaId,
                                    sourceId = targetSourceId,
                                    mangaTitle = targetMangaTitle,
                                    chatId = chatInput.trim(),
                                    topicId = parsedTopic,
                                    topicTitle = topicTitleInput.trim().ifBlank { null },
                                ),
                            )
                            workDestinationsVersion++
                            topicTargetWork = null
                        },
                    ) {
                        Text(stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_save_destination))
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (existingDest != null) {
                            TextButton(
                                enabled = !creatingTopic,
                                onClick = {
                                    TelegramCloudDestination.clearWorkDestination(
                                        telegramPrefs,
                                        targetMangaId,
                                        targetMangaTitle,
                                    )
                                    workDestinationsVersion++
                                    topicTargetWork = null
                                },
                            ) {
                                Text(stringResource(tachiyomi.i18n.at.ATMR.strings.telegram_use_global))
                            }
                        }
                        TextButton(
                            enabled = !creatingTopic,
                            onClick = { topicTargetWork = null },
                        ) {
                            Text(stringResource(MR.strings.action_close))
                        }
                    }
                },
            )
        }
    }
}
