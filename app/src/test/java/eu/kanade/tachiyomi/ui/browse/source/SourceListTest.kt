package eu.kanade.tachiyomi.ui.browse.source

import eu.kanade.domain.source.interactor.SourceMedia
import eu.kanade.domain.source.interactor.visibleSources
import eu.kanade.presentation.browse.SourceUiModel
import eu.kanade.presentation.browse.filterSourceRows
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.source.model.Pin
import tachiyomi.domain.source.model.Source

class SourceListTest {
    private val manga = Source(1L, "pt", "Alpha", false, false)
    private val anime = manga.copy(id = 2L, isAnime = true)
    private val novel = manga.copy(id = 3L, isNovel = true)
    private val sources = listOf(manga, anime, novel, novel)

    @Test
    fun `media selection excludes hidden sources and duplicate ids`() {
        for ((media, expected) in listOf(SourceMedia.MANGA to manga, SourceMedia.ANIME to anime, SourceMedia.NOVEL to novel)) {
            assertEquals(listOf(expected), media.visibleSources(sources, emptySet(), emptySet(), -1L))
            assertTrue(media.visibleSources(sources, emptySet(), setOf(expected.id.toString()), -1L).isEmpty())
        }
    }

    @Test
    fun `recent item mirrors pin without creating another actual pin`() {
        val result = SourceMedia.MANGA.visibleSources(sources, setOf("1"), emptySet(), 1L)
        assertTrue(Pin.Actual in result.first().pin)
        assertTrue(Pin.Pinned in result.last().pin)
        assertFalse(Pin.Actual in result.last().pin)
        val recent = SourceMedia.MANGA.visibleSources(sources, emptySet(), emptySet(), 1L).last()
        assertFalse(Pin.Actual in recent.pin)
    }

    @Test
    fun `search keeps matching headers and removes the duplicated recent entry`() {
        val items = listOf(manga, manga.copy(id = 4L, lang = "en", name = "Beta"))
        val rows = groupSourceRows(SourceMedia.MANGA.visibleSources(items, setOf("1"), emptySet(), 1L))
        val headers = rows.filterIsInstance<SourceUiModel.Header>().map { it.language }
        assertEquals(listOf("last_used", "pinned", "en"), headers)
        val filtered = filterSourceRows(rows, "  PORTUGUÊS ") { if (it == "pt") "Português" else "Inglês" }
        assertEquals(2, filtered.size)
        assertEquals(SourceUiModel.Header("pinned"), filtered.first())
        assertEquals(2, filterSourceRows(rows, "beta") { it }.size)
        assertTrue(filterSourceRows(rows, "missing") { it }.isEmpty())
        assertEquals(rows, filterSourceRows(rows, "  ") { it })
    }

    @Test
    fun `hidden novels stay reachable independently of manga languages`() {
        val state = SourcesFilterViewModel.State.Success(
            items = sortedMapOf("pt" to sources),
            enabledLanguages = emptySet(),
            disabledSources = setOf("3"),
        )
        val novels = state.forMedia(SourceMedia.NOVEL)
        assertEquals(listOf(novel), novels.items["pt"])
        assertFalse("pt" in novels.enabledLanguages)
        assertTrue("pt" in state.forMedia(SourceMedia.ANIME).enabledLanguages)
        assertTrue(state.forMedia(SourceMedia.MANGA).enabledLanguages.isEmpty())
    }
}
