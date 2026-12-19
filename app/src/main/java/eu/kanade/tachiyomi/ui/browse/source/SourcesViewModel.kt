package eu.kanade.tachiyomi.ui.browse.source

import androidx.compose.runtime.Immutable
import eu.kanade.domain.source.interactor.GetEnabledSources
import eu.kanade.domain.source.interactor.ToggleSource
import eu.kanade.domain.source.interactor.ToggleSourcePin
import eu.kanade.presentation.browse.SourceUiModel
import tachiyomi.domain.source.model.Source
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class SourcesViewModel(
    getEnabledSources: GetEnabledSources = Injekt.get(),
    toggleSource: ToggleSource = Injekt.get(),
    toggleSourcePin: ToggleSourcePin = Injekt.get(),
) : SourceListViewModel(getEnabledSources::subscribe, toggleSource, toggleSourcePin) {

    data class Dialog(val source: Source)

    @Immutable
    data class State(
        val dialog: Dialog? = null,
        val isLoading: Boolean = true,
        val loadFailed: Boolean = false,
        val items: List<SourceUiModel> = listOf(),
    ) {
        val isEmpty = items.isEmpty()
    }

    companion object {
        const val PINNED_KEY = "pinned"
        const val LAST_USED_KEY = "last_used"
    }
}
