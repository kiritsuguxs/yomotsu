package eu.kanade.tachiyomi.ui.browse.source.globalsearch

import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.model.SMangaUpdate
import io.kotest.matchers.ints.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.Preference
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class SearchPerformanceTest {

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `simultaneous completions are batched rather than updating state once per source`(): Unit = runBlocking {
        Dispatchers.setMain(Dispatchers.Default)

        val sources = (1L..20L).map { id ->
            FakeSource(
                id = id,
                name = "Source $id",
                lang = "en",
                onSearch = { _, _, _ ->
                    MangasPage(emptyList(), hasNextPage = false)
                },
            )
        }

        val viewModel = createViewModel(sources = sources, ioDispatcher = Dispatchers.Default)
        val distinctSnapshots = AtomicInteger(0)
        val collector = launch {
            viewModel.state.collect {
                if (it.items.isNotEmpty()) {
                    distinctSnapshots.incrementAndGet()
                }
            }
        }

        viewModel.updateSearchQuery("batched")
        viewModel.search()

        withTimeout(5_000L) {
            viewModel.state.first { it.total == 20 && it.progress == 20 }
        }
        collector.cancel()

        // 1 initial Loading emission + batched completion emissions should be far below 21 per-source updates
        distinctSnapshots.get() shouldBeLessThan 15
    }

    @Test
    fun `an Error thrown by one extension surfaces per source without crashing other sources`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        val broken = FakeSource(
            id = 1L,
            name = "Broken",
            lang = "en",
            onSearch = { _, _, _ -> throw NotImplementedError("broken ext") },
        )
        val healthy = FakeSource(
            id = 2L,
            name = "Healthy",
            lang = "en",
            onSearch = { _, _, _ ->
                MangasPage(
                    listOf(
                        SManga.create().apply {
                            url = "/ok"
                            title = "Healthy"
                        },
                    ),
                    hasNextPage = false,
                )
            },
        )

        val viewModel = createViewModel(sources = listOf(broken, healthy), ioDispatcher = dispatcher)
        viewModel.updateSearchQuery("test")
        viewModel.search()
        advanceUntilIdle()

        viewModel.state.value.items[broken].shouldBeInstanceOf<SearchItemResult.Error>()
        val healthyResult = viewModel.state.value.items[healthy].shouldBeInstanceOf<SearchItemResult.Success>()
        healthyResult.result.size shouldBe 1
    }

    private fun createViewModel(
        sources: List<Source>,
        ioDispatcher: kotlinx.coroutines.CoroutineDispatcher,
    ): SearchViewModel {
        val enabledLangsPref = mockPref(setOf("en"))
        val emptySetPref = mockPref(emptySet<String>())
        val filterStatePref = mockPref(false)

        val sourcePreferences = mockk<SourcePreferences> {
            every { enabledLanguages } returns enabledLangsPref
            every { disabledSources } returns emptySetPref
            every { pinnedSources } returns emptySetPref
            every { globalSearchFilterState } returns filterStatePref
        }
        val sourceManager = mockk<SourceManager> {
            every { getAll() } returns sources
        }
        val extensionManager = mockk<ExtensionManager> {
            every { installedExtensionsFlow } returns MutableStateFlow(emptyList())
        }
        val networkToLocalManga = mockk<NetworkToLocalManga>()
        coEvery {
            networkToLocalManga.invoke(any<List<Manga>>())
        } answers { firstArg<List<Manga>>() }
        val getManga = mockk<GetManga> {
            every { subscribe(any(), any()) } returns flowOf(null)
        }

        return object : SearchViewModel(
            initialState = State(),
            sourcePreferences = sourcePreferences,
            sourceManager = sourceManager,
            extensionManager = extensionManager,
            networkToLocalManga = networkToLocalManga,
            getManga = getManga,
            preferences = sourcePreferences,
            ioDispatcher = ioDispatcher,
        ) {}
    }

    private fun <T> mockPref(value: T): Preference<T> {
        return mockk {
            every { get() } returns value
            every { changes() } returns flowOf(value)
        }
    }

    private class FakeSource(
        override val id: Long,
        override val name: String,
        override val lang: String,
        private val onSearch: suspend (Int, String, FilterList) -> MangasPage,
    ) : Source {
        override val supportsLatest: Boolean = true
        override suspend fun getPopularManga(page: Int): MangasPage = MangasPage(emptyList(), false)
        override suspend fun getLatestUpdates(page: Int): MangasPage = MangasPage(emptyList(), false)
        override suspend fun getSearchManga(page: Int, query: String, filters: FilterList): MangasPage =
            onSearch(page, query, filters)
        override suspend fun getMangaUpdate(
            manga: SManga,
            chapters: List<SChapter>,
            fetchDetails: Boolean,
            fetchChapters: Boolean,
        ): SMangaUpdate = SMangaUpdate(manga, chapters)
        override suspend fun getPageList(chapter: SChapter): List<Page> = emptyList()
    }
}
