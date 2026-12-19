package eu.kanade.tachiyomi.ui.browse.anime

import eu.kanade.domain.source.interactor.GetEnabledAnimeSources
import eu.kanade.domain.source.interactor.ToggleSource
import eu.kanade.domain.source.interactor.ToggleSourcePin
import eu.kanade.tachiyomi.ui.browse.source.SourceListViewModel
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class AnimeSourcesViewModel(
    getEnabledAnimeSources: GetEnabledAnimeSources = Injekt.get(),
    toggleSource: ToggleSource = Injekt.get(),
    toggleSourcePin: ToggleSourcePin = Injekt.get(),
) : SourceListViewModel(getEnabledAnimeSources::subscribe, toggleSource, toggleSourcePin)
