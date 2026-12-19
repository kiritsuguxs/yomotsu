package eu.kanade.tachiyomi.ui.browse.anime

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.kanade.domain.source.interactor.SourceMedia
import eu.kanade.presentation.components.TabContent
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalAnimeSearchScreen
import eu.kanade.tachiyomi.ui.browse.source.sourceListTab

@Composable
fun animeSourcesTab(query: String? = null): TabContent = sourceListTab(
    viewModel = viewModel<AnimeSourcesViewModel>(),
    media = SourceMedia.ANIME,
    query = query,
    globalSearch = { GlobalAnimeSearchScreen() },
)
