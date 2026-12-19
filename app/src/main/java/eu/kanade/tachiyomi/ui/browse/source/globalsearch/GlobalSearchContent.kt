package eu.kanade.tachiyomi.ui.browse.source.globalsearch

import androidx.compose.runtime.Composable
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.browse.GlobalSearchScreen
import eu.kanade.tachiyomi.ui.browse.source.browse.BrowseSourceScreen
import eu.kanade.tachiyomi.ui.manga.MangaScreen

@Composable
internal fun GlobalSearchContent(viewModel: SearchViewModel, state: SearchViewModel.State) {
    val navigator = LocalNavigator.currentOrThrow
    GlobalSearchScreen(
        state = state,
        navigateUp = navigator::pop,
        onChangeSearchQuery = viewModel::updateSearchQuery,
        onSearch = { viewModel.search() },
        getManga = { viewModel.getManga(it) },
        onChangeSearchFilter = viewModel::setSourceFilter,
        onToggleResults = viewModel::toggleFilterResults,
        onClickSource = {
            navigator.push(BrowseSourceScreen(it.id, state.searchQuery))
        },
        onClickItem = { navigator.push(MangaScreen(it.id, true)) },
        onLongClickItem = { navigator.push(MangaScreen(it.id, true)) },
        onRetrySource = viewModel::retrySource,
    )
}
