package eu.kanade.tachiyomi.ui.browse

import androidx.compose.animation.graphics.res.animatedVectorResource
import androidx.compose.animation.graphics.res.rememberAnimatedVectorPainter
import androidx.compose.animation.graphics.vector.AnimatedImageVector
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabOptions
import eu.kanade.presentation.components.TabbedScreen
import eu.kanade.presentation.components.TopMediaSelector
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.R
import eu.kanade.tachiyomi.ui.browse.anime.AnimeExtensionsViewModel
import eu.kanade.tachiyomi.ui.browse.anime.animeExtensionsTab
import eu.kanade.tachiyomi.ui.browse.anime.animeSourcesTab
import eu.kanade.tachiyomi.ui.browse.extension.ExtensionsViewModel
import eu.kanade.tachiyomi.ui.browse.extension.extensionsTab
import eu.kanade.tachiyomi.ui.browse.migration.sources.migrateSourceTab
import eu.kanade.tachiyomi.ui.browse.novel.NovelsViewModel
import eu.kanade.tachiyomi.ui.browse.novel.novelSourcesTab
import eu.kanade.tachiyomi.ui.browse.novel.novelsTab
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalAnimeSearchScreen
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalNovelSearchScreen
import eu.kanade.tachiyomi.ui.browse.source.globalsearch.GlobalSearchScreen
import eu.kanade.tachiyomi.ui.browse.source.sourcesTab
import eu.kanade.tachiyomi.ui.home.HomeScreen
import eu.kanade.tachiyomi.ui.main.MainActivity
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

data object BrowseTab : Tab {

    override val options: TabOptions
        @Composable
        get() {
            val isSelected = LocalTabNavigator.current.current.key == key
            val image = AnimatedImageVector.animatedVectorResource(R.drawable.anim_browse_enter)
            return TabOptions(
                index = 3u,
                title = stringResource(MR.strings.browse),
                icon = rememberAnimatedVectorPainter(image, isSelected),
            )
        }

    override suspend fun onReselect(navigator: Navigator) {
        val lastMedia = Injekt.get<eu.kanade.domain.ui.UiPreferences>().lastUsedBrowseMedia.get()
        when (lastMedia) {
            "Anime" -> navigator.push(GlobalAnimeSearchScreen())
            "Novel" -> navigator.push(GlobalNovelSearchScreen())
            else -> navigator.push(GlobalSearchScreen())
        }
    }

    private val switchToExtensionTabChannel = Channel<Unit>(1, BufferOverflow.DROP_OLDEST)

    fun showExtension() {
        switchToExtensionTabChannel.trySend(Unit)
    }

    @Composable
    override fun Content() {
        val uiPreferences = remember { Injekt.get<eu.kanade.domain.ui.UiPreferences>() }
        val selectedMedia by uiPreferences.lastUsedBrowseMedia.collectAsState()

        val context = LocalContext.current

        val activeSourcesTab = when (selectedMedia) {
            "Anime" -> animeSourcesTab()
            "Novel" -> novelSourcesTab()
            else -> sourcesTab()
        }
        val activeExtensionsTab: eu.kanade.presentation.components.TabContent
        val activeSearchQuery: String?
        val onSearchQueryChange: (String?) -> Unit

        when (selectedMedia) {
            "Anime" -> {
                val animeExtensionsViewModel = viewModel<AnimeExtensionsViewModel>()
                val animeExtensionsState by animeExtensionsViewModel.state.collectAsState()
                activeExtensionsTab = animeExtensionsTab(animeExtensionsViewModel)
                activeSearchQuery = animeExtensionsState.searchQuery
                onSearchQueryChange = animeExtensionsViewModel::search
            }
            "Novel" -> {
                val novelsViewModel = viewModel<NovelsViewModel>()
                val novelSearchQuery by novelsViewModel.searchQuery.collectAsState()
                activeExtensionsTab = novelsTab(novelsViewModel)
                activeSearchQuery = novelSearchQuery
                onSearchQueryChange = novelsViewModel::search
            }
            else -> {
                val extensionsViewModel = viewModel<ExtensionsViewModel>()
                val extensionsState by extensionsViewModel.state.collectAsState()
                activeExtensionsTab = extensionsTab(extensionsViewModel)
                activeSearchQuery = extensionsState.searchQuery
                onSearchQueryChange = extensionsViewModel::search
            }
        }

        val tabs = listOf(
            activeSourcesTab,
            activeExtensionsTab,
            migrateSourceTab(selectedMedia),
        )

        val state = rememberPagerState { tabs.size }

        val scope = rememberCoroutineScope()
        var isTopContentVisible by rememberSaveable { mutableStateOf(true) }

        LaunchedEffect(state.currentPage, selectedMedia) {
            isTopContentVisible = true
        }

        val nestedScrollConnection = remember {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    val delta = available.y
                    if (delta < -6f) {
                        isTopContentVisible = false
                    } else if (delta > 6f) {
                        isTopContentVisible = true
                    }
                    return Offset.Zero
                }
            }
        }

        LaunchedEffect(isTopContentVisible) {
            HomeScreen.showBottomNav(isTopContentVisible)
        }

        DisposableEffect(Unit) {
            onDispose {
                scope.launch {
                    HomeScreen.showBottomNav(true)
                }
            }
        }

        TabbedScreen(
            title = when (selectedMedia) {
                "Anime" -> stringResource(MR.strings.browse_media_anime)
                "Novel" -> stringResource(MR.strings.browse_media_novel)
                else -> stringResource(MR.strings.browse_media_manga)
            },
            tabs = tabs,
            state = state,
            searchQuery = if (state.currentPage == 1) activeSearchQuery else null,
            onChangeSearchQuery = { query ->
                if (state.currentPage == 1) {
                    onSearchQueryChange(query)
                }
            },
            topContent = {
                TopMediaSelector(
                    selectedMedia = selectedMedia,
                    onSelectMedia = { uiPreferences.lastUsedBrowseMedia.set(it) },
                )
            },
            nestedScrollConnection = nestedScrollConnection,
            isTopContentVisible = isTopContentVisible,
        )

        LaunchedEffect(Unit) {
            switchToExtensionTabChannel.receiveAsFlow()
                .collectLatest { state.scrollToPage(1) }
        }

        LaunchedEffect(Unit) {
            (context as? MainActivity)?.ready = true
        }
    }
}
