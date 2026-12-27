package eu.kanade.presentation.updates

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.FlipToBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.util.fastAll
import androidx.compose.ui.util.fastAny
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.components.AppBarActions
import eu.kanade.presentation.manga.components.ChapterDownloadAction
import eu.kanade.presentation.manga.components.MangaBottomActionMenu
import eu.kanade.tachiyomi.data.download.model.Download
import eu.kanade.tachiyomi.ui.updates.UpdatesItem
import eu.kanade.tachiyomi.ui.updates.UpdatesViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import tachiyomi.i18n.MR
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.components.FastScrollLazyColumn
import tachiyomi.presentation.core.components.material.PullRefresh
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.screens.EmptyScreen
import tachiyomi.presentation.core.screens.LoadingScreen
import tachiyomi.presentation.core.util.plus
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.saveable.rememberSaveable
import eu.kanade.core.util.insertSeparators
import eu.kanade.presentation.components.MediaFilterChips
import eu.kanade.tachiyomi.util.lang.toLocalDate
import eu.kanade.domain.ui.UiPreferences
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import tachiyomi.presentation.core.theme.active
import kotlin.time.Duration.Companion.seconds

@Composable
fun UpdateScreen(
    state: UpdatesViewModel.State,
    snackbarHostState: SnackbarHostState,
    lastUpdated: Long,
    onClickCover: (UpdatesItem) -> Unit,
    onSelectAll: (Boolean, List<Long>?) -> Unit,
    onInvertSelection: (List<Long>?) -> Unit,
    onCalendarClicked: () -> Unit,
    onUpdateLibrary: (String) -> Boolean,
    onDownloadChapter: (List<UpdatesItem>, ChapterDownloadAction) -> Unit,
    onMultiBookmarkClicked: (List<UpdatesItem>, bookmark: Boolean) -> Unit,
    onMultiMarkAsReadClicked: (List<UpdatesItem>, read: Boolean) -> Unit,
    onMultiDeleteClicked: (List<UpdatesItem>) -> Unit,
    onUpdateSelected: (UpdatesItem, Boolean, Boolean, List<Long>?) -> Unit,
    onRetainVisibleSelection: (Set<Long>) -> Unit = {},
    onOpenChapter: (UpdatesItem) -> Unit,
    onFilterClicked: () -> Unit,
    hasActiveFilters: Boolean,
    isMediaFilterVisible: Boolean,
    onMediaFilterVisibilityChange: (Boolean) -> Unit,
) {
    BackHandler(enabled = state.selectionMode) {
        onSelectAll(false, null)
    }

    var selectedMediaFilter by rememberSaveable { mutableStateOf("ALL") }
    val uiPreferences = remember { Injekt.get<UiPreferences>() }
    val groupUpdatesByTitle by uiPreferences.groupUpdatesByTitle.collectAsState()
    var expandedMangaIds by rememberSaveable { mutableStateOf(setOf<Long>()) }

    val nestedScrollConnection = remember(onMediaFilterVisibilityChange) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                when {
                    available.y < -6f -> onMediaFilterVisibilityChange(false)
                    available.y > 6f -> onMediaFilterVisibilityChange(true)
                }
                return Offset.Zero
            }
        }
    }

    val mediaFilteredItems = remember(state.items, selectedMediaFilter) {
        if (selectedMediaFilter == "ALL") {
            state.items
        } else {
            state.items.filter { item ->
                item.contentType.name == selectedMediaFilter
            }
        }
    }

    val filteredUiModels = remember(mediaFilteredItems, groupUpdatesByTitle, expandedMangaIds) {
        val filtered = mediaFilteredItems

        if (!groupUpdatesByTitle) {
            filtered
                .map { UpdatesUiModel.Item(it) }
                .insertSeparators { before, after ->
                    val beforeDate = before?.item?.update?.dateFetch?.toLocalDate()
                    val afterDate = after?.item?.update?.dateFetch?.toLocalDate()
                    when {
                        beforeDate != afterDate && afterDate != null -> UpdatesUiModel.Header(afterDate)
                        else -> null
                    }
                }
        } else {
            val result = mutableListOf<UpdatesUiModel>()
            val itemsByDate = filtered.groupBy { it.update.dateFetch.toLocalDate() }
            for ((date, dateItems) in itemsByDate) {
                result.add(UpdatesUiModel.Header(date))
                val itemsByManga = dateItems.groupBy { it.update.mangaId }
                for ((mangaId, mangaItems) in itemsByManga) {
                    val first = mangaItems.first()
                    val extraCount = mangaItems.size - 1
                    val isExpanded = expandedMangaIds.contains(mangaId)

                    result.add(
                        UpdatesUiModel.Item(
                            item = first,
                            isLeader = extraCount > 0,
                            extraCount = extraCount,
                            isExpanded = isExpanded,
                        ),
                    )

                    if (extraCount > 0 && isExpanded) {
                        for (subsequent in mangaItems.drop(1)) {
                            result.add(
                                UpdatesUiModel.Item(
                                    item = subsequent,
                                    isLeader = false,
                                    extraCount = 0,
                                    isExpanded = true,
                                ),
                            )
                        }
                    }
                }
            }
            result
        }
    }

    val visibleDisplayedChapterIds = remember(filteredUiModels) {
        filteredUiModels.filterIsInstance<UpdatesUiModel.Item>().map { it.item.update.chapterId }
    }
    val visibleDisplayedChapterIdSet = remember(visibleDisplayedChapterIds) {
        visibleDisplayedChapterIds.toSet()
    }
    val collapsedHiddenCount = (mediaFilteredItems.size - visibleDisplayedChapterIds.size).coerceAtLeast(0)

    LaunchedEffect(selectedMediaFilter) {
        if (state.selectionMode) {
            onSelectAll(false, null)
        }
    }

    LaunchedEffect(visibleDisplayedChapterIdSet, state.selectionMode) {
        if (state.selectionMode) {
            onRetainVisibleSelection(visibleDisplayedChapterIdSet)
        }
    }

    Scaffold(
        glassHeader = true,
        modifier = Modifier.nestedScroll(nestedScrollConnection),
        topBar = { scrollBehavior ->
            UpdatesAppBar(
                onCalendarClicked = { onCalendarClicked() },
                onUpdateLibrary = { onUpdateLibrary(selectedMediaFilter) },
                onFilterClicked = { onFilterClicked() },
                hasFilters = hasActiveFilters,
                selectedMediaFilter = selectedMediaFilter,
                onSelectMediaFilter = { selectedMediaFilter = it },
                isMediaFilterVisible = isMediaFilterVisible,
                actionModeCounter = state.selected.size,
                collapsedHiddenCount = collapsedHiddenCount.takeIf { groupUpdatesByTitle } ?: 0,
                onSelectAll = { onSelectAll(true, visibleDisplayedChapterIds) },
                onInvertSelection = { onInvertSelection(visibleDisplayedChapterIds) },
                onCancelActionMode = { onSelectAll(false, null) },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            UpdatesBottomBar(
                selected = state.selected,
                onDownloadChapter = onDownloadChapter,
                onMultiBookmarkClicked = onMultiBookmarkClicked,
                onMultiMarkAsReadClicked = onMultiMarkAsReadClicked,
                onMultiDeleteClicked = onMultiDeleteClicked,
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { contentPadding ->
        when {
            state.isLoading -> LoadingScreen(Modifier.padding(contentPadding))
            state.items.isEmpty() -> EmptyScreen(
                stringRes = MR.strings.information_no_recent,
                modifier = Modifier.padding(contentPadding),
            )
            filteredUiModels.isEmpty() -> EmptyScreen(
                stringRes = MR.strings.no_results_found,
                modifier = Modifier.padding(contentPadding),
            )
            else -> {
                val scope = rememberCoroutineScope()
                var isRefreshing by remember { mutableStateOf(false) }

                PullRefresh(
                    refreshing = isRefreshing,
                    onRefresh = {
                        val started = onUpdateLibrary(selectedMediaFilter)
                        if (!started) return@PullRefresh
                        scope.launch {
                            // Fake refresh status but hide it after a second as it's a long running task
                            isRefreshing = true
                            delay(1.seconds)
                            isRefreshing = false
                        }
                    },
                    enabled = !state.selectionMode,
                    indicatorPadding = contentPadding,
                ) {
                    FastScrollLazyColumn(
                        contentPadding = contentPadding + PaddingValues(bottom = 84.dp),
                    ) {
                        updatesLastUpdatedItem(lastUpdated)

                        updatesUiItems(
                            uiModels = filteredUiModels,
                            selectionMode = state.selectionMode,
                            onUpdateSelected = { item, selected, fromLongPress ->
                                onUpdateSelected(item, selected, fromLongPress, visibleDisplayedChapterIds)
                            },
                            onClickCover = onClickCover,
                            onClickUpdate = onOpenChapter,
                            onDownloadChapter = onDownloadChapter,
                            onToggleExpand = { id ->
                                expandedMangaIds = if (expandedMangaIds.contains(id)) {
                                    expandedMangaIds - id
                                } else {
                                    expandedMangaIds + id
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdatesAppBar(
    onCalendarClicked: () -> Unit,
    onUpdateLibrary: () -> Unit,
    onFilterClicked: () -> Unit,
    hasFilters: Boolean,
    selectedMediaFilter: String,
    onSelectMediaFilter: (String) -> Unit,
    isMediaFilterVisible: Boolean,
    // For action mode
    actionModeCounter: Int,
    collapsedHiddenCount: Int,
    onSelectAll: () -> Unit,
    onInvertSelection: () -> Unit,
    onCancelActionMode: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.background(
                if (tachiyomi.presentation.core.components.material.LocalGlassHeader.current) {
                    androidx.compose.ui.graphics.Color.Transparent
                } else MaterialTheme.colorScheme.surface,
            )) {
        AppBar(
            compactHeader = !isMediaFilterVisible,
            title = stringResource(MR.strings.label_recent_updates),
            actions = {
                AppBarActions(
                    listOf(
                        AppBar.Action(
                            title = stringResource(MR.strings.action_filter),
                            icon = Icons.Outlined.FilterList,
                            iconTint = if (hasFilters) MaterialTheme.colorScheme.active else LocalContentColor.current,
                            onClick = onFilterClicked,
                        ),
                        AppBar.Action(
                            title = stringResource(MR.strings.action_view_upcoming),
                            icon = Icons.Outlined.CalendarMonth,
                            onClick = onCalendarClicked,
                        ),
                        AppBar.Action(
                            title = stringResource(MR.strings.action_update_library),
                            icon = Icons.Outlined.Refresh,
                            onClick = onUpdateLibrary,
                        ),
                    ),
                )
            },
            actionModeCounter = actionModeCounter,
            onCancelActionMode = onCancelActionMode,
            actionModeActions = {
                AppBarActions(
                    listOf(
                        AppBar.Action(
                            title = stringResource(MR.strings.action_select_all),
                            icon = Icons.Outlined.SelectAll,
                            onClick = onSelectAll,
                        ),
                        AppBar.Action(
                            title = stringResource(MR.strings.action_select_inverse),
                            icon = Icons.Outlined.FlipToBack,
                            onClick = onInvertSelection,
                        ),
                    ),
                )
            },
            scrollBehavior = scrollBehavior,
        )
        AnimatedVisibility(
            visible = actionModeCounter > 0 && collapsedHiddenCount > 0,
            enter = expandVertically(animationSpec = tween(200)) + fadeIn(animationSpec = tween(150)),
            exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(150)),
        ) {
            Text(
                text = stringResource(ATMR.strings.updates_collapsed_groups_selection_note, collapsedHiddenCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        AnimatedVisibility(
            visible = actionModeCounter == 0 && isMediaFilterVisible,
            enter = expandVertically(animationSpec = tween(200)) + fadeIn(animationSpec = tween(150)),
            exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(150)),
        ) {
            MediaFilterChips(selectedMedia = selectedMediaFilter, onSelectMedia = onSelectMediaFilter)
        }
    }
}

@Composable
private fun UpdatesBottomBar(
    selected: List<UpdatesItem>,
    onDownloadChapter: (List<UpdatesItem>, ChapterDownloadAction) -> Unit,
    onMultiBookmarkClicked: (List<UpdatesItem>, bookmark: Boolean) -> Unit,
    onMultiMarkAsReadClicked: (List<UpdatesItem>, read: Boolean) -> Unit,
    onMultiDeleteClicked: (List<UpdatesItem>) -> Unit,
) {
    MangaBottomActionMenu(
        visible = selected.isNotEmpty(),
        modifier = Modifier.fillMaxWidth(),
        onBookmarkClicked = {
            onMultiBookmarkClicked.invoke(selected, true)
        }.takeIf { selected.fastAny { !it.update.bookmark } },
        onRemoveBookmarkClicked = {
            onMultiBookmarkClicked.invoke(selected, false)
        }.takeIf { selected.fastAll { it.update.bookmark } },
        onMarkAsReadClicked = {
            onMultiMarkAsReadClicked(selected, true)
        }.takeIf { selected.fastAny { !it.update.read } },
        onMarkAsUnreadClicked = {
            onMultiMarkAsReadClicked(selected, false)
        }.takeIf { selected.fastAny { it.update.read || it.update.lastPageRead > 0L } },
        onDownloadClicked = {
            onDownloadChapter(selected, ChapterDownloadAction.START)
        }.takeIf {
            selected.fastAny { it.downloadStateProvider() != Download.State.DOWNLOADED }
        },
        onDeleteClicked = {
            onMultiDeleteClicked(selected)
        }.takeIf { selected.fastAny { it.downloadStateProvider() == Download.State.DOWNLOADED } },
    )
}

sealed interface UpdatesUiModel {
    data class Header(val date: LocalDate) : UpdatesUiModel
    data class Item(
        val item: UpdatesItem,
        val isLeader: Boolean = false,
        val extraCount: Int = 0,
        val isExpanded: Boolean = true,
    ) : UpdatesUiModel
}
