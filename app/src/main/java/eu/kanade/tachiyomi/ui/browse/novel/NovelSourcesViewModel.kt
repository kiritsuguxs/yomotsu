package eu.kanade.tachiyomi.ui.browse.novel

import eu.kanade.domain.source.interactor.GetEnabledNovelSources
import eu.kanade.domain.source.interactor.ToggleSource
import eu.kanade.domain.source.interactor.ToggleSourcePin
import eu.kanade.tachiyomi.ui.browse.source.SourceListViewModel
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class NovelSourcesViewModel(
    getEnabledNovelSources: GetEnabledNovelSources = Injekt.get(),
    toggleSource: ToggleSource = Injekt.get(),
    toggleSourcePin: ToggleSourcePin = Injekt.get(),
) : SourceListViewModel(getEnabledNovelSources::subscribe, toggleSource, toggleSourcePin)
