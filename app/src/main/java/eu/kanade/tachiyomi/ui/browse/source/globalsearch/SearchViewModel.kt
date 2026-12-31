package eu.kanade.tachiyomi.ui.browse.source.globalsearch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.produceState
import androidx.lifecycle.viewModelScope
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.source.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import logcat.LogPriority
import mihon.core.viewmodel.StateViewModel
import mihon.domain.manga.model.toDomainManga
import tachiyomi.core.common.preference.toggle
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration.Companion.milliseconds

abstract class SearchViewModel(
    initialState: State = State(),
    sourcePreferences: SourcePreferences = Injekt.get(),
    private val sourceManager: SourceManager = Injekt.get(),
    private val extensionManager: ExtensionManager = Injekt.get(),
    private val networkToLocalManga: NetworkToLocalManga = Injekt.get(),
    private val getManga: GetManga = Injekt.get(),
    private val preferences: SourcePreferences = Injekt.get(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : StateViewModel<SearchViewModel.State>(initialState) {

    private val searchGeneration = AtomicLong(0L)
    private var activeSearchSemaphore = Semaphore(MAX_CONCURRENT_SEARCHES)
    private var searchJob: Job? = null
    private val manualRetries = mutableMapOf<Long, Job>()

    protected val enabledLanguages = sourcePreferences.enabledLanguages.get()
    protected val disabledSources = sourcePreferences.disabledSources.get()
    protected val pinnedSources = sourcePreferences.pinnedSources.get()

    // Sort keys are built once per source: building them on every comparison of every sort pinned
    // the CPU when hundreds of sources returned results
    private val pinnedSourceIds = pinnedSources.mapNotNullTo(HashSet()) { it.toLongOrNull() }
    private val disabledSourceIds = disabledSources.mapNotNullTo(HashSet()) { it.toLongOrNull() }
    // Keyed by instance, not ID, so a source replaced by an extension update gets its new name
    private val sourceSortNames = ConcurrentHashMap<Source, String>()

    protected val Source.isPinned: Boolean
        get() = id in pinnedSourceIds

    private val Source.sortName: String
        get() = sourceSortNames.getOrPut(this) { "${name.lowercase()} ($lang)" }

    private var lastQuery: String? = null
    private var lastSourceFilter: SourceFilter? = null

    protected var extensionFilter: String? = null

    open val sortComparator = { map: Map<Source, SearchItemResult> ->
        compareBy<Source>(
            { (map[it] as? SearchItemResult.Success)?.isEmpty ?: true },
            { !it.isPinned },
            { it.sortName },
            { it.id },
        )
    }

    init {
        viewModelScope.launch {
            preferences.globalSearchFilterState.changes().collectLatest { state ->
                mutableState.update { it.copy(onlyShowHasResults = state) }
            }
        }
    }

    @Composable
    fun getManga(initialManga: Manga): androidx.compose.runtime.State<Manga> {
        return produceState(initialValue = initialManga, key1 = initialManga.source, key2 = initialManga.url) {
            value = initialManga
            getManga.subscribe(initialManga.url, initialManga.source)
                .filterNotNull()
                .collectLatest { manga ->
                    value = manga
                }
        }
    }

    open fun getEnabledSources(): List<Source> = orderedSources {
        it !is eu.kanade.tachiyomi.source.INovelSource &&
            it !is eu.kanade.tachiyomi.animesource.AnimeSource &&
            it.lang in enabledLanguages
    }

    protected fun orderedSources(
        pinnedOnly: Boolean = false,
        accepts: (Source) -> Boolean,
    ): List<Source> = sourceManager.getAll()
        .filter { source ->
            source.id !in disabledSourceIds && (!pinnedOnly || source.isPinned) && accepts(source)
        }
        .sortedWith(
            compareBy<Source>(
                { !it.isPinned },
                { it.sortName },
                { it.id },
            ),
        )

    private fun getSelectedSources(): List<Source> {
        val enabledSources = getEnabledSources()

        val filter = extensionFilter
        if (filter.isNullOrEmpty()) {
            return enabledSources
        }

        return extensionManager.installedExtensionsFlow.value
            .filter { it.pkgName == filter }
            .flatMap { it.sources }
            .filter { it in enabledSources }
    }

    fun updateSearchQuery(query: String?) {
        if (query.isNullOrBlank()) {
            searchGeneration.incrementAndGet()
            searchJob?.cancel()
            manualRetries.values.forEach { it.cancel() }
            manualRetries.clear()
            lastQuery = null
            mutableState.update { it.copy(searchQuery = query, items = emptyMap(), hasSearched = false) }
        } else {
            mutableState.update { it.copy(searchQuery = query) }
        }
    }

    fun setSourceFilter(filter: SourceFilter) {
        mutableState.update { it.copy(sourceFilter = filter) }
        search()
    }

    fun toggleFilterResults() {
        preferences.globalSearchFilterState.toggle()
    }

    fun search() {
        val query = state.value.searchQuery
        val sourceFilter = state.value.sourceFilter

        if (query.isNullOrBlank()) return

        val sameQuery = this.lastQuery == query
        if (sameQuery && this.lastSourceFilter == sourceFilter) {
            if (searchJob?.isActive == true) return

            val retryTargets = state.value.items
                .filter { (source, result) ->
                    result is SearchItemResult.Error ||
                        (result is SearchItemResult.Loading && manualRetries[source.id]?.isActive != true)
                }
                .keys
                .toList()
            if (retryTargets.isEmpty()) return

            val generation = searchGeneration.get()
            val semaphore = activeSearchSemaphore
            mutableState.update { current ->
                val updatedItems = current.items.mapValues { (source, result) ->
                    if (source in retryTargets) SearchItemResult.Loading else result
                }
                current.copy(items = updatedItems.toSortedMap(sortComparator(updatedItems)))
            }
            searchJob = launchSourceSearches(
                generation = generation,
                sources = retryTargets,
                query = query,
                semaphore = semaphore,
            )
            return
        }

        this.lastQuery = query
        this.lastSourceFilter = sourceFilter

        searchJob?.cancel()
        manualRetries.values.forEach { it.cancel() }
        manualRetries.clear()
        val generation = searchGeneration.incrementAndGet()
        val semaphore = Semaphore(MAX_CONCURRENT_SEARCHES)
        activeSearchSemaphore = semaphore

        val sources = getSelectedSources().distinctBy { it.id }
        val existingResults = state.value.items
        val initialItems = if (sameQuery) {
            sources.associateWith {
                (existingResults[it] as? SearchItemResult.Success) ?: SearchItemResult.Loading
            }
        } else {
            sources.associateWith { SearchItemResult.Loading }
        }
        updateItems(initialItems)

        val sourcesToSearch = initialItems
            .filterValues { it is SearchItemResult.Loading }
            .keys
            .toList()
        if (sourcesToSearch.isEmpty()) return

        searchJob = launchSourceSearches(
            generation = generation,
            sources = sourcesToSearch,
            query = query,
            semaphore = semaphore,
        )
    }

    fun retrySource(source: Source) {
        // A retry belongs to the submitted query, even while the user edits the search field.
        val query = lastQuery ?: return
        if (state.value.items[source] !is SearchItemResult.Error) return

        val generation = searchGeneration.get()
        val semaphore = activeSearchSemaphore
        updateItemIfCurrent(generation, source, SearchItemResult.Loading)

        manualRetries[source.id] = viewModelScope.launch(ioDispatcher) {
            executeSourceSearch(
                generation = generation,
                source = source,
                query = query,
                semaphore = semaphore,
            )
        }
    }

    private fun launchSourceSearches(
        generation: Long,
        sources: List<Source>,
        query: String,
        semaphore: Semaphore,
    ): Job {
        return viewModelScope.launch(ioDispatcher) {
            // Sources hand their results to a single collector, which adds them to the state in batches
            val results = Channel<Pair<Source, SearchItemResult>>(Channel.UNLIMITED)
            launch { collectResults(results, generation) }
            sources.map { source ->
                async {
                    executeSourceSearch(
                        generation = generation,
                        source = source,
                        query = query,
                        semaphore = semaphore,
                        results = results,
                    )
                }
            }.awaitAll()
            results.close()
        }
    }

    private suspend fun executeSourceSearch(
        generation: Long,
        source: Source,
        query: String,
        semaphore: Semaphore,
        results: SendChannel<Pair<Source, SearchItemResult>>? = null,
    ) {
        var attempt = 0
        while (true) {
            if (!currentCoroutineContext().isActive || searchGeneration.get() != generation) return

            val attemptStartMs = System.currentTimeMillis()
            var shouldRetry = false
            try {
                val titles = semaphore.withPermit {
                    if (!currentCoroutineContext().isActive || searchGeneration.get() != generation) return

                    val page = withTimeout(PER_SOURCE_TIMEOUT_MS) {
                        withContext(ioDispatcher) {
                            if (source is eu.kanade.tachiyomi.animesource.AnimeCatalogueSource) {
                                source.getSearchAnime(1, query, source.getFilterList())
                            } else {
                                source.getSearchManga(1, query, source.getFilterList())
                            }
                        }
                    }

                    val mapped = page.mangas
                        .map { it.toDomainManga(source.id) }
                        .distinctBy { it.url }

                    if (mapped.isEmpty()) {
                        emptyList()
                    } else {
                        networkToLocalManga(mapped)
                    }
                }

                if (currentCoroutineContext().isActive && searchGeneration.get() == generation) {
                    val result = SearchItemResult.Success(titles)
                    results?.send(source to result) ?: updateItemIfCurrent(generation, source, result)
                }
                return
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    if (currentCoroutineContext().isActive && searchGeneration.get() == generation) {
                        val result = SearchItemResult.Error(e)
                        results?.send(source to result) ?: updateItemIfCurrent(generation, source, result)
                    }
                    return
                }
                throw e
            } catch (e: Throwable) {
                if (!currentCoroutineContext().isActive || searchGeneration.get() != generation) return

                val elapsedMs = System.currentTimeMillis() - attemptStartMs
                val maxRetriesForError = if (elapsedMs < FAST_FAILURE_THRESHOLD_MS) {
                    MAX_FAST_TRANSIENT_RETRIES
                } else {
                    MAX_SLOW_TRANSIENT_RETRIES
                }
                if (attempt < maxRetriesForError && isTransientError(e)) {
                    shouldRetry = true
                } else {
                    // Unlike a failed request, an Error is a bug in the extension or a mismatch with the app.
                    if (e is Error) {
                        logcat(LogPriority.ERROR, e) {
                            "Search failed in ${source.name} (${source.lang}, ${source.id})"
                        }
                    }
                    val result = SearchItemResult.Error(e)
                    results?.send(source to result) ?: updateItemIfCurrent(generation, source, result)
                    return
                }
            }

            if (shouldRetry) {
                attempt++
                delay(BASE_RETRY_DELAY_MS * attempt)
            }
        }
    }

    private fun isTransientError(error: Throwable): Boolean {
        if (error is CancellationException) return false
        if (error is UnsupportedOperationException) return false
        var current: Throwable? = error
        while (current != null) {
            if (current is IOException) return true
            if (current is HttpException) {
                return current.code == 408 || current.code == 429 || current.code in 500..599
            }
            val msg = current.message
            if (msg != null && (
                    msg.contains("timed out", ignoreCase = true) ||
                        msg.contains("timeout", ignoreCase = true) ||
                        msg.contains("cloudflare", ignoreCase = true) ||
                        msg.contains("429", ignoreCase = true)
                    )
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun updateItems(items: Map<Source, SearchItemResult>) {
        mutableState.update {
            it.copy(
                hasSearched = true,
                items = items
                    .toSortedMap(sortComparator(items)),
            )
        }
    }

    /**
     * Adds each search result from [results] to the state until the channel is closed. Results that
     * arrive together are sorted into the list at once, and the list changes at most once per
     * [RESULTS_BATCH_INTERVAL]. [generation] is the search the results belong to.
     */
    private suspend fun collectResults(results: ReceiveChannel<Pair<Source, SearchItemResult>>, generation: Long) {
        for ((source, result) in results) {
            val batch = mutableMapOf(source to result)
            while (true) {
                batch += results.tryReceive().getOrNull() ?: break
            }
            putItemsIfCurrent(generation, batch)
            delay(RESULTS_BATCH_INTERVAL)
        }
    }

    private fun putItemsIfCurrent(generation: Long, results: Map<Source, SearchItemResult>) {
        mutableState.update { current ->
            if (searchGeneration.get() != generation) return@update current
            val updatedItems = current.items + results
            current.copy(
                items = updatedItems.toSortedMap(sortComparator(updatedItems)),
            )
        }
    }

    private fun updateItemIfCurrent(generation: Long, source: Source, result: SearchItemResult) {
        putItemsIfCurrent(generation, mapOf(source to result))
    }

    fun setMigrateDialog(currentId: Long, target: Manga) {
        viewModelScope.launchIO {
            val current = getManga.await(currentId) ?: return@launchIO
            mutableState.update { it.copy(dialog = Dialog.Migrate(target, current)) }
        }
    }

    fun clearDialog() {
        mutableState.update { it.copy(dialog = null) }
    }

    @Immutable
    data class State(
        val from: Manga? = null,
        val searchQuery: String? = null,
        val sourceFilter: SourceFilter = SourceFilter.PinnedOnly,
        val onlyShowHasResults: Boolean = false,
        val items: Map<Source, SearchItemResult> = mapOf(),
        val dialog: Dialog? = null,
        val hasSearched: Boolean = false,
    ) {
        val progress: Int = items.count { it.value !is SearchItemResult.Loading }
        val total: Int = items.size
        val filteredItems = items.filter { (_, result) -> result.isVisible(onlyShowHasResults) }
    }

    sealed interface Dialog {
        data class Migrate(val target: Manga, val current: Manga) : Dialog
    }

    companion object {
        private const val MAX_CONCURRENT_SEARCHES = 6
        private const val PER_SOURCE_TIMEOUT_MS = 135_000L
        private const val FAST_FAILURE_THRESHOLD_MS = 35_000L
        private const val MAX_FAST_TRANSIENT_RETRIES = 2
        private const val MAX_SLOW_TRANSIENT_RETRIES = 1
        private const val BASE_RETRY_DELAY_MS = 1_500L
        internal val RESULTS_BATCH_INTERVAL = 200.milliseconds
    }
}

enum class SourceFilter {
    All,
    PinnedOnly,
}

sealed interface SearchItemResult {
    data object Loading : SearchItemResult

    data class Error(
        val throwable: Throwable,
    ) : SearchItemResult

    data class Success(
        val result: List<Manga>,
    ) : SearchItemResult {
        val isEmpty: Boolean
            get() = result.isEmpty()
    }

    fun isVisible(onlyShowHasResults: Boolean): Boolean {
        if (!onlyShowHasResults) return true
        return when (this) {
            SearchItemResult.Loading -> true
            is SearchItemResult.Error -> true
            is SearchItemResult.Success -> !isEmpty
        }
    }
}
