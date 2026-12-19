package eu.kanade.tachiyomi.ui.browse.source

import androidx.compose.runtime.Immutable
import androidx.lifecycle.viewModelScope
import eu.kanade.domain.source.interactor.GetLanguagesWithSources
import eu.kanade.domain.source.interactor.SourceMedia
import eu.kanade.domain.source.interactor.ToggleLanguage
import eu.kanade.domain.source.interactor.ToggleSource
import eu.kanade.domain.source.service.SourcePreferences
import java.util.SortedMap
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mihon.core.viewmodel.StateViewModel
import tachiyomi.domain.source.model.Source
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class SourcesFilterViewModel(
    private val preferences: SourcePreferences = Injekt.get(),
    private val getLanguagesWithSources: GetLanguagesWithSources = Injekt.get(),
    private val toggleSource: ToggleSource = Injekt.get(),
    private val toggleLanguage: ToggleLanguage = Injekt.get(),
) : StateViewModel<SourcesFilterViewModel.State>(State.Loading) {

    init {
        viewModelScope.launch {
            combine(
                getLanguagesWithSources.subscribe(),
                preferences.enabledLanguages.changes(),
                preferences.disabledSources.changes(),
            ) { a, b, c -> Triple(a, b, c) }
                .catch { throwable ->
                    mutableState.update {
                        State.Error(
                            throwable = throwable,
                        )
                    }
                }
                .collectLatest { (languagesWithSources, enabledLanguages, disabledSources) ->
                    mutableState.update {
                        State.Success(
                            items = languagesWithSources,
                            enabledLanguages = enabledLanguages,
                            disabledSources = disabledSources,
                        )
                    }
                }
        }
    }

    fun toggleSource(source: Source) {
        toggleSource.await(source)
    }

    fun toggleGroup(state: State.Success, language: String) {
        val ids = state.items[language].orEmpty().map { it.id }
        if (ids.isNotEmpty()) toggleSource.await(ids, enable = language !in state.enabledLanguages)
    }

    fun toggleLanguage(language: String) {
        toggleLanguage.await(language)
    }

    sealed interface State {

        @Immutable
        data object Loading : State

        @Immutable
        data class Error(
            val throwable: Throwable,
        ) : State

        @Immutable
        data class Success(
            val items: SortedMap<String, List<Source>>,
            val enabledLanguages: Set<String>,
            val disabledSources: Set<String>,
            val media: SourceMedia = SourceMedia.MANGA,
        ) : State {

            fun forMedia(media: SourceMedia): Success {
                val groups = java.util.TreeMap<String, List<Source>>(items.comparator())
                for ((language, sources) in items) {
                    val matching = sources.filter(media::matches).distinctBy { it.id }
                    if (matching.isNotEmpty()) groups[language] = matching
                }
                // Anime and novel tabs use per-source visibility, independently of manga language preferences.
                val enabled = if (media == SourceMedia.MANGA) enabledLanguages else groups.filterValues { sources ->
                    sources.any { it.id.toString() !in disabledSources }
                }.keys
                return copy(items = groups, enabledLanguages = enabled, media = media)
            }

            val isEmpty: Boolean
                get() = items.isEmpty()
        }
    }
}
