package eu.kanade.tachiyomi.ui.browse.source.globalsearch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.CreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.kanade.core.util.ifSourcesLoaded
import eu.kanade.presentation.util.Screen
import kotlinx.coroutines.delay
import tachiyomi.presentation.core.screens.LoadingScreen

class GlobalNovelSearchScreen(
    val searchQuery: String = "",
) : Screen() {

    @Composable
    override fun Content() {
        if (!ifSourcesLoaded()) {
            LoadingScreen()
            return
        }

        val viewModel = viewModel<GlobalNovelSearchViewModel>(
            factory = GlobalNovelSearchViewModel.Factory,
            extras = CreationExtras {
                set(GlobalNovelSearchViewModel.INITIAL_QUERY_KEY, searchQuery)
            },
        )
        val state by viewModel.state.collectAsState()

        LaunchedEffect(state.searchQuery) {
            if (state.searchQuery.isNullOrBlank()) return@LaunchedEffect
            delay(300L)
            viewModel.search()
        }

        GlobalSearchContent(viewModel, state)
    }
}
