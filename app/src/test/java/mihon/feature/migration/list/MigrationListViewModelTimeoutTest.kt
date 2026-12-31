package mihon.feature.migration.list

import eu.kanade.domain.source.service.SourcePreferences
import eu.kanade.tachiyomi.extension.novel.NovelExtensionManager
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.MangasPage
import eu.kanade.tachiyomi.source.model.SManga
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import mihon.domain.migration.usecases.MigrateMangaUseCase
import mihon.domain.source.interactor.UpdateMangaFromRemote
import mihon.domain.source.models.RemoteMangaUpdate
import mihon.feature.migration.list.models.MigratingManga.SearchResult
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.interactor.GetChaptersByMangaId
import tachiyomi.domain.manga.interactor.GetManga
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingletonFactory

class MigrationListViewModelTimeoutTest {

    private val current = Manga.create().copy(id = 1L, url = "/current", title = "Entry", source = 1L)
    private val found = Manga.create().copy(
        id = 2L,
        url = "/found",
        title = "Entry",
        source = 3L,
        thumbnailUrl = "https://example.com/cover.jpg",
    )

    private lateinit var preferences: SourcePreferences

    @BeforeEach
    fun before() {
        Dispatchers.setMain(Dispatchers.Default)
        preferences = mockk(relaxed = true) {
            every { migrationSources.get() } returns listOf(2L, 3L)
            every { enabledLanguages.get() } returns setOf("en")
            every { migrationHideUnmatched.get() } returns false
            every { migrationHideWithoutUpdates.get() } returns false
            every { migrationPrioritizeByChapters.get() } returns false
            every { migrationDeepSearchMode.get() } returns false
        }
        Injekt.addSingletonFactory { preferences }
    }

    @AfterEach
    fun after() {
        Dispatchers.resetMain()
    }

    private suspend fun timeOut(): Nothing = withTimeout(1) { awaitCancellation() }

    @Test
    fun `continues to next migration source when an extension search times out`(): Unit = runBlocking {
        val currentSource = mockk<CatalogueSource>(relaxed = true) {
            every { id } returns 1L
            every { name } returns "Origin"
            every { lang } returns "en"
        }
        val slowSource = mockk<CatalogueSource>(relaxed = true) {
            every { id } returns 2L
            every { name } returns "Slow"
            every { lang } returns "en"
            coEvery { getSearchManga(any(), any(), any()) } coAnswers { timeOut() }
        }
        val fastSource = mockk<CatalogueSource>(relaxed = true) {
            every { id } returns 3L
            every { name } returns "Fast"
            every { lang } returns "en"
            coEvery { getSearchManga(any(), any(), any()) } returns MangasPage(
                listOf(
                    SManga.create().apply {
                        url = "/found"
                        title = "Entry"
                    },
                ),
                false,
            )
        }
        val sourceManager = mockk<SourceManager> {
            every { get(2L) } returns slowSource
            every { get(3L) } returns fastSource
            every { getOrStub(1L) } returns currentSource
            every { getOrStub(3L) } returns fastSource
        }
        val novelExtensionManager = mockk<NovelExtensionManager> {
            every { installedExtensions } returns MutableStateFlow(emptyList())
        }
        val updateMangaFromRemote = mockk<UpdateMangaFromRemote> {
            coEvery { invoke(manga = found, fetchChapters = true) } returns
                Result.success(RemoteMangaUpdate(found, emptyList()))
        }
        val getManga = mockk<GetManga> {
            coEvery { await(current.id) } returns current
        }
        val mangaRepository = mockk<tachiyomi.domain.manga.repository.MangaRepository> {
            coEvery { insertNetworkManga(any()) } returns listOf(found)
        }
        val networkToLocalManga = NetworkToLocalManga(mangaRepository)
        val getChaptersByMangaId = mockk<GetChaptersByMangaId> {
            coEvery { await(any(), any()) } returns emptyList()
        }

        val viewModel = MigrationListViewModel(
            mangaIds = listOf(current.id),
            extraSearchQuery = null,
            preferences = preferences,
            sourceManager = sourceManager,
            getManga = getManga,
            networkToLocalManga = networkToLocalManga,
            getChaptersByMangaId = getChaptersByMangaId,
            migrateManga = mockk<MigrateMangaUseCase>(relaxed = true),
            updateMangaFromRemote = updateMangaFromRemote,
            novelExtensionManager = novelExtensionManager,
        )

        val item = viewModel.state.first { it.items.isNotEmpty() }.items.single()
        val result = withTimeoutOrNull(5_000) { item.searchResult.first { it != SearchResult.Searching } }
        item.migrationScope.cancel()

        val success = result.shouldBeInstanceOf<SearchResult.Success>()
        success.manga shouldBe found
    }
}
