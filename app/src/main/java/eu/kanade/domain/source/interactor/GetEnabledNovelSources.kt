package eu.kanade.domain.source.interactor

import eu.kanade.domain.source.service.SourcePreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import tachiyomi.domain.source.model.Source
import tachiyomi.domain.source.repository.SourceRepository
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class GetEnabledNovelSources(
    private val repository: SourceRepository = Injekt.get(),
    private val preferences: SourcePreferences = Injekt.get(),
) {

    fun subscribe(): Flow<List<Source>> {
        return combine(
            preferences.pinnedSources.changes(),
            preferences.disabledSources.changes(),
            preferences.lastUsedSource.changes(),
            repository.getSources(),
        ) { pinnedSourceIds, disabledSources, lastUsedSource, sources ->
            SourceMedia.NOVEL.visibleSources(sources, pinnedSourceIds, disabledSources, lastUsedSource)
        }.distinctUntilChanged()
    }
}
