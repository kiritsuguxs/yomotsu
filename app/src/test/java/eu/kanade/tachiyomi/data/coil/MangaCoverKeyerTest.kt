package eu.kanade.tachiyomi.data.coil

import android.content.Context
import coil3.request.Options
import eu.kanade.tachiyomi.data.cache.CoverCache
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.domain.manga.model.Manga
import tachiyomi.domain.manga.model.MangaCover
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingletonFactory
import java.io.File

class MangaCoverKeyerTest {

    @TempDir
    lateinit var tempDir: File

    private val context = mockk<Context>(relaxed = true)
    private val options = Options(context)
    private lateinit var coverCache: CoverCache

    @BeforeEach
    fun setUp() {
        val missingFile = File(tempDir, "missing-custom-cover")
        coverCache = mockk {
            every { getCustomCoverFile(any()) } returns missingFile
        }
        Injekt.addSingletonFactory { coverCache }
    }

    @Test
    fun `entries without cover urls produce distinct cache keys`() {
        val keyer = MangaKeyer()
        val first = Manga.create().copy(id = 10L, thumbnailUrl = null, coverLastModified = 0L)
        val second = Manga.create().copy(id = 11L, thumbnailUrl = "", coverLastModified = 0L)

        val firstKey = keyer.key(first, options)
        val secondKey = keyer.key(second, options)

        firstKey shouldBe "cover-none;10;0"
        secondKey shouldBe "cover-none;11;0"
        firstKey shouldNotBe secondKey
    }

    @Test
    fun `manga cover items without url produce unique keys per mangaId`() {
        val keyer = MangaCoverKeyer(coverCache)

        val firstKey = keyer.key(
            MangaCover(mangaId = 1L, sourceId = 1L, isMangaFavorite = false, url = null, lastModified = 0L),
            options,
        )
        val secondKey = keyer.key(
            MangaCover(mangaId = 2L, sourceId = 1L, isMangaFavorite = false, url = "", lastModified = 0L),
            options,
        )

        firstKey shouldBe "cover-none;1;0"
        secondKey shouldBe "cover-none;2;0"
        firstKey shouldNotBe secondKey
    }
}
