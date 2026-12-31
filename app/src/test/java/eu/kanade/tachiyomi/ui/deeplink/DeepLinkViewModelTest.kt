package eu.kanade.tachiyomi.ui.deeplink

import android.app.Application
import android.widget.Toast
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.ResolvableSource
import eu.kanade.tachiyomi.source.online.UriType
import eu.kanade.tachiyomi.util.system.toast
import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import mihon.domain.source.interactor.UpdateMangaFromRemote
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.interactor.GetChapterByUrlAndMangaId
import tachiyomi.domain.manga.interactor.NetworkToLocalManga
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.source.service.SourceManager
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class DeepLinkViewModelTest {

    @BeforeEach
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Default)
        mockkStatic("eu.kanade.tachiyomi.util.system.ToastExtensionsKt")
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic("eu.kanade.tachiyomi.util.system.ToastExtensionsKt")
        Dispatchers.resetMain()
    }

    @Test
    fun `An Error thrown while resolving a deep link falls back to NoResults`(): Unit = runBlocking {
        val source = mockk<ResolvableSource>(relaxed = true) {
            every { id } returns 1L
            every { getUriType(any()) } returns UriType.Manga
            coEvery { getManga(any()) } throws NotImplementedError("An operation is not implemented.")
        }
        val sourceManager = mockk<SourceManager> {
            every { getAll() } returns listOf(source)
        }
        val viewModel = DeepLinkViewModel(
            query = "https://example.org/manga/1",
            sourceManager = sourceManager,
            networkToLocalManga = mockk(relaxed = true),
            getChapterByUrlAndMangaId = mockk(relaxed = true),
            updateMangaFromRemote = mockk(relaxed = true),
            contextProvider = { mockk(relaxed = true) },
        )

        val state = withTimeout(5_000L) {
            viewModel.state.first { it !is DeepLinkViewModel.State.Loading }
        }
        state shouldBe DeepLinkViewModel.State.NoResults
    }

    @Test
    fun `A CancellationException thrown by the extension falls back to NoResults`(): Unit = runBlocking {
        val source = mockk<ResolvableSource>(relaxed = true) {
            every { id } returns 1L
            every { getUriType(any()) } returns UriType.Manga
            coEvery { getManga(any()) } throws CancellationException("extension timed out")
        }
        val sourceManager = mockk<SourceManager> {
            every { getAll() } returns listOf(source)
        }
        val viewModel = DeepLinkViewModel(
            query = "https://example.org/manga/1",
            sourceManager = sourceManager,
            networkToLocalManga = mockk(relaxed = true),
            getChapterByUrlAndMangaId = mockk(relaxed = true),
            updateMangaFromRemote = mockk(relaxed = true),
            contextProvider = { mockk(relaxed = true) },
        )

        val state = withTimeout(5_000L) {
            viewModel.state.first { it !is DeepLinkViewModel.State.Loading }
        }
        state shouldBe DeepLinkViewModel.State.NoResults
    }

    @Test
    fun `A chapter resolution failure opens the manga and shows an error toast`(): Unit = runBlocking {
        val app = mockk<Application>(relaxed = true)
        every { app.toast(any<String>(), any(), any()) } returns mockk<Toast>(relaxed = true)

        val resolvedManga = Manga.create().copy(id = 42L, source = 1L, url = "/manga/1", title = "Title")
        val sManga = SManga.create().apply {
            url = "/manga/1"
            title = "Title"
        }
        val sChapter = SChapter.create().apply {
            url = "/chapter/1"
            name = "Chapter 1"
        }
        val source = mockk<ResolvableSource>(relaxed = true) {
            every { id } returns 1L
            every { getUriType(any()) } returns UriType.Chapter
            coEvery { getManga(any()) } returns sManga
            coEvery { getChapter(any()) } returns sChapter
        }
        val sourceManager = mockk<SourceManager> {
            every { getAll() } returns listOf(source)
        }
        val networkToLocalManga = mockk<NetworkToLocalManga> {
            coEvery { this@mockk.invoke(any<Manga>()) } returns resolvedManga
        }
        val getChapterByUrlAndMangaId = mockk<GetChapterByUrlAndMangaId> {
            coEvery { await("/chapter/1", 42L) } returns null
        }
        val updateMangaFromRemote = mockk<UpdateMangaFromRemote> {
            coEvery {
                this@mockk.invoke(manga = resolvedManga, fetchDetails = false, fetchChapters = true, manualFetch = false, fetchWindow = any())
            } returns Result.failure(IOException("chapter fetch boom"))
        }

        val viewModel = DeepLinkViewModel(
            query = "https://example.org/chapter/1",
            sourceManager = sourceManager,
            networkToLocalManga = networkToLocalManga,
            getChapterByUrlAndMangaId = getChapterByUrlAndMangaId,
            updateMangaFromRemote = updateMangaFromRemote,
            contextProvider = { app },
        )

        val state = withTimeout(5_000L) {
            viewModel.state.first { it !is DeepLinkViewModel.State.Loading }
        }
        state shouldBe DeepLinkViewModel.State.Result(resolvedManga, chapterId = null)
        verify { app.toast("chapter fetch boom", any(), any()) }
    }
}
