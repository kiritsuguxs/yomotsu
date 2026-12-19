package eu.kanade.tachiyomi.ui.browse.source.globalsearch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.kanade.core.util.ifSourcesLoaded
import eu.kanade.presentation.util.Screen
import tachiyomi.presentation.core.screens.LoadingScreen

class GlobalAnimeSearchScreen(
    val searchQuery: String = "",
) : Screen() {

    @Composable
    override fun Content() {
        if (!ifSourcesLoaded()) {
            LoadingScreen()
            return
        }

        val viewModel = viewModel<GlobalAnimeSearchViewModel>(
            factory = GlobalAnimeSearchViewModel.Factory,
            extras = CreationExtras {
                set(GlobalAnimeSearchViewModel.INITIAL_QUERY_KEY, searchQuery)
            },
        )
        val state by viewModel.state.collectAsState()

        GlobalSearchContent(viewModel, state)
    }
}
