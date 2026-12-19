package eu.kanade.tachiyomi.ui.browse.novel

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import eu.kanade.domain.source.interactor.SourceMedia
import eu.kanade.presentation.components.TabContent
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalNovelSearchScreen
import eu.kanade.tachiyomi.ui.browse.source.sourceListTab

@Composable
fun novelSourcesTab(query: String? = null): TabContent = sourceListTab(
    viewModel = viewModel<NovelSourcesViewModel>(),
    media = SourceMedia.NOVEL,
    query = query,
    globalSearch = { GlobalNovelSearchScreen() },
)
