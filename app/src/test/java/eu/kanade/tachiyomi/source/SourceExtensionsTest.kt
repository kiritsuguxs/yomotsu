package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.novelsource.online.NovelHttpSource
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.online.HttpSource
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test

class SourceExtensionsTest {

    @Test
    fun `getFilterListOrEmpty returns empty filters when extension throws Error`() {
        val source = mockk<Source> {
            every { id } returns 1L
            every { name } returns "Broken"
            every { lang } returns "en"
            every { getFilterList() } throws NotImplementedError("missing")
        }

        source.getFilterListOrEmpty() shouldBe FilterList()
    }

    @Test
    fun `getAnimeFilterListOrEmpty returns empty filters when anime extension throws Error`() {
        val source = mockk<AnimeCatalogueSource> {
            every { id } returns 2L
            every { name } returns "BrokenAnime"
            every { lang } returns "en"
            every { getFilterList() } throws NoSuchMethodError("changed")
        }

        source.getAnimeFilterListOrEmpty().isEmpty() shouldBe true
    }

    @Test
    fun `baseUrlOrNull and getHomeUrlOrNull catch Error and return null`() {
        val httpSource = mockk<HttpSource> {
            every { id } returns 3L
            every { name } returns "BrokenHttp"
            every { lang } returns "en"
            every { baseUrl } throws IllegalStateException("no url")
            every { getHomeUrl() } throws LinkageError("missing")
        }
        val animeHttpSource = mockk<AnimeHttpSource> {
            every { id } returns 4L
            every { name } returns "BrokenAnimeHttp"
            every { lang } returns "en"
            every { baseUrl } throws NotImplementedError("no url")
        }
        val novelHttpSource = mockk<NovelHttpSource> {
            every { id } returns 5L
            every { name } returns "BrokenNovelHttp"
            every { lang } returns "en"
            every { baseUrl } throws NotImplementedError("no url")
        }

        httpSource.baseUrlOrNull() shouldBe null
        httpSource.getHomeUrlOrNull() shouldBe null
        animeHttpSource.baseUrlOrNull() shouldBe null
        novelHttpSource.baseUrlOrNull() shouldBe null
    }
}
