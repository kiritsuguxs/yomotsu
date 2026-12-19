package eu.kanade.tachiyomi.ui.browse.source

import androidx.lifecycle.viewModelScope
import eu.kanade.domain.source.interactor.ToggleSource
import eu.kanade.domain.source.interactor.ToggleSourcePin
import eu.kanade.presentation.browse.SourceUiModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import mihon.core.viewmodel.StateViewModel
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.source.model.Pin
import tachiyomi.domain.source.model.Source

abstract class SourceListViewModel(
    private val subscribe: () -> Flow<List<Source>>,
    private val sourceToggle: ToggleSource,
    private val pinToggle: ToggleSourcePin,
) : StateViewModel<SourcesViewModel.State>(SourcesViewModel.State()) {
    private var subscription: Job? = null

    init {
        reload()
    }

    fun reload() {
        subscription?.cancel()
        mutableState.update { it.copy(isLoading = it.items.isEmpty(), loadFailed = false) }
        subscription = viewModelScope.launch(Dispatchers.IO) {
            flow { emitAll(subscribe()) }
                .map(::groupSourceRows)
                .catch { error ->
                    logcat(LogPriority.ERROR, error)
                    mutableState.update { it.copy(isLoading = false, loadFailed = true) }
                }
                .collect { rows ->
                    mutableState.update { it.copy(isLoading = false, items = rows, loadFailed = false) }
                }
        }
    }

    fun toggleSource(source: Source) = sourceToggle.await(source)

    fun togglePin(source: Source) = pinToggle.await(source)

    fun showSourceDialog(source: Source) {
        mutableState.update { it.copy(dialog = SourcesViewModel.Dialog(source)) }
    }

    fun closeDialog() {
        mutableState.update { it.copy(dialog = null) }
    }
}

internal fun groupSourceRows(sources: List<Source>): List<SourceUiModel> {
    val groups = sources.groupBy {
        when {
            it.isUsedLast -> SourcesViewModel.LAST_USED_KEY
            Pin.Actual in it.pin -> SourcesViewModel.PINNED_KEY
            else -> it.lang
        }
    }
    val order = compareBy<String> {
        when (it) {
            SourcesViewModel.LAST_USED_KEY -> 0
            SourcesViewModel.PINNED_KEY -> 1
            "" -> 3
            else -> 2
        }
    }.thenBy { it }
    return buildList(sources.size + groups.size) {
        for (key in groups.keys.sortedWith(order)) {
            add(SourceUiModel.Header(key))
            for (source in groups.getValue(key)) add(SourceUiModel.Item(source))
        }
    }
}
