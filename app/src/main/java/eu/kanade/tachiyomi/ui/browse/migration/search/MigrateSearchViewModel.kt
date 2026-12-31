package eu.kanade.tachiyomi.ui.browse.migration.search

import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchItemResult
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.SearchViewModel
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class MigrateSearchViewModel(
    val mangaId: Long,
    getManga: GetManga = Injekt.get(),
    private val sourceManager: SourceManager = Injekt.get(),
    private val sourcePreferences: SourcePreferences = Injekt.get(),
    private val novelExtensionManager: eu.kanade.tachiyomi.extension.novel.NovelExtensionManager = Injekt.get(),
) : SearchViewModel() {

    companion object {
        val MANGA_ID_KEY = CreationExtras.Key<Long>()

        val Factory = viewModelFactory {
            initializer {
                MigrateSearchViewModel(
                    mangaId = get(MANGA_ID_KEY)!!,
                )
            }
        }
    }

    private val migrationSources by lazy { sourcePreferences.migrationSources.get() }

    // Each source's place in the migration list, found once instead of with indexOf() on every comparison
    private val migrationSourceOrder by lazy {
        buildMap<Long, Int> { migrationSources.forEachIndexed { index, id -> getOrPut(id) { index } } }
    }

    override val sortComparator = { map: Map<Source, SearchItemResult> ->
        compareBy<Source>(
            { (map[it] as? SearchItemResult.Success)?.isEmpty ?: true },
            { migrationSourceOrder[it.id] ?: -1 },
        )
    }

    init {
        viewModelScope.launch {
            val manga = getManga.await(mangaId)!!
            mutableState.update {
                it.copy(
                    from = manga,
                    searchQuery = manga.title,
                )
            }
            search()
        }
    }

    override fun getEnabledSources(): List<Source> {
        val sources = migrationSources.mapNotNull { sourceId ->
            sourceManager.get(sourceId)
                ?: novelExtensionManager.installedExtensions.value
                    .flatMap { it.sources }
                    .firstOrNull { it.id == sourceId }
        }
        if (sources.isNotEmpty()) return sources

        val manga = state.value.from
        val isNovel = manga?.let { m ->
            val s = sourceManager.getOrStub(m.source)
            s is eu.kanade.tachiyomi.source.INovelSource ||
                s is eu.kanade.tachiyomi.novelsource.NovelSource ||
                novelExtensionManager.installedExtensions.value.any { ext -> ext.sources.any { it.id == m.source } }
        } ?: false
        if (isNovel) {
            return novelExtensionManager.installedExtensions.value.flatMap { it.sources }
        }
        return emptyList()
    }
}
