package eu.kanade.tachiyomi.ui.updates

import eu.kanade.tachiyomi.data.download.model.Download
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tachiyomi.domain.merge.model.ContentType
import tachiyomi.domain.updates.model.UpdatesWithRelations

class UpdatesSelectionHelperTest {

    private fun item(chapterId: Long, contentType: ContentType, selected: Boolean = false): UpdatesItem {
        val relation = UpdatesWithRelations(
            mangaId = chapterId * 10,
            mangaTitle = "Work $chapterId",
            chapterId = chapterId,
            chapterName = "Ch $chapterId",
            scanlator = null,
            chapterUrl = "/ch-$chapterId",
            read = false,
            bookmark = false,
            lastPageRead = 0L,
            sourceId = 1L,
            dateFetch = 1000L,
            coverData = tachiyomi.domain.manga.model.MangaCover(
                mangaId = chapterId * 10,
                sourceId = 1L,
                isMangaFavorite = true,
                url = null,
                lastModified = 0L,
            ),
        )
        return UpdatesItem(
            update = relation,
            downloadStateProvider = { Download.State.NOT_DOWNLOADED },
            downloadProgressProvider = { 0 },
            selected = selected,
            contentType = contentType,
        )
    }

    @Test
    fun `select all, invert, and long-press range stay scoped to visible anime filter`() {
        val items = listOf(
            item(1L, ContentType.ANIME),
            item(2L, ContentType.MANGA),
            item(3L, ContentType.NOVEL),
            item(4L, ContentType.ANIME),
        )
        val visibleAnime = listOf(1L, 4L)
        val selectedIds = mutableSetOf<Long>()
        val positions = arrayOf(-1, -1)

        val afterSelectAll = UpdatesSelectionHelper.toggleAllSelection(items, selectedIds, true, visibleAnime)
        assertEquals(listOf(1L, 4L), afterSelectAll.filter { it.selected }.map { it.update.chapterId })
        assertEquals(setOf(1L, 4L), selectedIds)

        val clearAll = UpdatesSelectionHelper.toggleAllSelection(afterSelectAll, selectedIds, false, null)
        val selectFirstAnime = UpdatesSelectionHelper.toggleSelection(
            items = clearAll,
            selectedChapterIds = selectedIds,
            selectedPositions = positions,
            targetChapterId = 1L,
            selected = true,
            fromLongPress = true,
            visibleChapterIds = visibleAnime,
        )
        val afterInvert = UpdatesSelectionHelper.invertSelection(selectFirstAnime, selectedIds, visibleAnime)
        assertEquals(listOf(4L), afterInvert.filter { it.selected }.map { it.update.chapterId })
        assertEquals(setOf(4L), selectedIds)

        val cleared2 = UpdatesSelectionHelper.toggleAllSelection(afterInvert, selectedIds, false, null)
        val pos2 = arrayOf(-1, -1)
        val startRange = UpdatesSelectionHelper.toggleSelection(
            items = cleared2,
            selectedChapterIds = selectedIds,
            selectedPositions = pos2,
            targetChapterId = 1L,
            selected = true,
            fromLongPress = true,
            visibleChapterIds = visibleAnime,
        )
        val endRange = UpdatesSelectionHelper.toggleSelection(
            items = startRange,
            selectedChapterIds = selectedIds,
            selectedPositions = pos2,
            targetChapterId = 4L,
            selected = true,
            fromLongPress = true,
            visibleChapterIds = visibleAnime,
        )
        assertEquals(listOf(1L, 4L), endRange.filter { it.selected }.map { it.update.chapterId })
    }

    @Test
    fun `collapsed group chapters outside visibleChapterIds are excluded and summarizeSelectionByMedia counts accurately`() {
        val items = listOf(
            item(1L, ContentType.ANIME),
            item(2L, ContentType.ANIME), // collapsed hidden
            item(3L, ContentType.MANGA),
            item(4L, ContentType.NOVEL),
        )
        val visible = listOf(1L, 3L, 4L)
        val selectedIds = mutableSetOf<Long>()

        val selected = UpdatesSelectionHelper.toggleAllSelection(items, selectedIds, true, visible)
            .filter { it.selected }
        assertEquals(listOf(1L, 3L, 4L), selected.map { it.update.chapterId })

        val counts = UpdatesSelectionHelper.summarizeSelectionByMedia(selected)
        assertEquals(MediaSelectionCounts(mangaCount = 1, animeCount = 1, novelCount = 1), counts)
    }
}
