package eu.kanade.tachiyomi.extension.novel.download

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.LocalNovelSource

class NovelAutoDeletePolicyTest {

    private fun manga(id: Long, source: Long) = Manga.create().copy(
        id = id,
        source = source,
        title = "Novel $id",
        url = "/novel-$id",
    )

    private fun chapter(
        id: Long,
        mangaId: Long,
        url: String = "/ch-$id",
        read: Boolean = false,
        bookmark: Boolean = false,
        order: Long = id,
    ) = Chapter.create().copy(
        id = id,
        mangaId = mangaId,
        name = "Ch $id",
        url = url,
        read = read,
        bookmark = bookmark,
        sourceOrder = order,
    )

    @Test
    fun `never auto-deletes LocalNovelSource originals for TXT, HTML, or EPUB`() = runBlocking {
        val localManga = manga(1L, LocalNovelSource.ID)
        val chapters = listOf(
            chapter(10L, 1L, url = "novel/ch1.txt", read = true, order = 0),
            chapter(11L, 1L, url = "novel/ch2.html", read = true, order = 1),
            chapter(12L, 1L, url = "novel/book.epub#epub-chapter-0", read = true, order = 2),
        )

        for (slots in listOf(0, 1)) {
            for (ch in chapters) {
                val result = NovelAutoDeletePolicy.selectAutoDeletableChapter(
                    removeAfterReadSlots = slots,
                    finishedChapterId = ch.id,
                    allChapters = chapters,
                    mangaById = mapOf(1L to localManga),
                    defaultManga = localManga,
                    removeBookmarkedChapters = true,
                    excludedCategoryIds = emptySet(),
                    mangaCategoryIds = { emptyList() },
                    isDownloaded = { _, _ -> true },
                    finishedChapter = ch,
                )
                assertNull(result, "Expected LocalNovelSource chapter ${ch.url} to be protected with slots=$slots")
            }
        }
    }

    @Test
    fun `returns downloaded remote chapter when eligible`() = runBlocking {
        val remoteManga = manga(2L, 999L)
        val ch = chapter(20L, 2L, read = true)

        val result = NovelAutoDeletePolicy.selectAutoDeletableChapter(
            removeAfterReadSlots = 0,
            finishedChapterId = ch.id,
            allChapters = listOf(ch),
            mangaById = mapOf(2L to remoteManga),
            defaultManga = remoteManga,
            removeBookmarkedChapters = false,
            excludedCategoryIds = emptySet(),
            mangaCategoryIds = { listOf(5L) },
            isDownloaded = { _, _ -> true },
            finishedChapter = ch,
        )

        assertNotNull(result)
        assertEquals(2L, result?.first?.id)
        assertEquals(20L, result?.second?.id)
    }

    @Test
    fun `skips bookmarked chapters unless removeBookmarkedChapters is enabled`() = runBlocking {
        val remoteManga = manga(2L, 999L)
        val ch = chapter(20L, 2L, read = true, bookmark = true)

        val skipped = NovelAutoDeletePolicy.selectAutoDeletableChapter(
            removeAfterReadSlots = 0,
            finishedChapterId = ch.id,
            allChapters = listOf(ch),
            mangaById = mapOf(2L to remoteManga),
            defaultManga = remoteManga,
            removeBookmarkedChapters = false,
            excludedCategoryIds = emptySet(),
            mangaCategoryIds = { emptyList() },
            isDownloaded = { _, _ -> true },
            finishedChapter = ch,
        )
        val allowed = NovelAutoDeletePolicy.selectAutoDeletableChapter(
            removeAfterReadSlots = 0,
            finishedChapterId = ch.id,
            allChapters = listOf(ch),
            mangaById = mapOf(2L to remoteManga),
            defaultManga = remoteManga,
            removeBookmarkedChapters = true,
            excludedCategoryIds = emptySet(),
            mangaCategoryIds = { emptyList() },
            isDownloaded = { _, _ -> true },
            finishedChapter = ch,
        )

        assertNull(skipped)
        assertEquals(20L, allowed?.second?.id)
    }

    @Test
    fun `skips unread prior chapter when removeAfterReadSlots is positive`() = runBlocking {
        val remoteManga = manga(2L, 999L)
        val ch1 = chapter(20L, 2L, read = false, order = 0)
        val ch2 = chapter(21L, 2L, read = true, order = 1)

        val result = NovelAutoDeletePolicy.selectAutoDeletableChapter(
            removeAfterReadSlots = 1,
            finishedChapterId = ch2.id,
            allChapters = listOf(ch1, ch2),
            mangaById = mapOf(2L to remoteManga),
            defaultManga = remoteManga,
            removeBookmarkedChapters = true,
            excludedCategoryIds = emptySet(),
            mangaCategoryIds = { emptyList() },
            isDownloaded = { _, _ -> true },
            finishedChapter = ch2,
        )

        assertNull(result)
    }

    @Test
    fun `skips excluded categories including default category 0`() = runBlocking {
        val remoteManga = manga(2L, 999L)
        val ch = chapter(20L, 2L, read = true)

        val defaultExcluded = NovelAutoDeletePolicy.selectAutoDeletableChapter(
            removeAfterReadSlots = 0,
            finishedChapterId = ch.id,
            allChapters = listOf(ch),
            mangaById = mapOf(2L to remoteManga),
            defaultManga = remoteManga,
            removeBookmarkedChapters = true,
            excludedCategoryIds = setOf(0L),
            mangaCategoryIds = { emptyList() },
            isDownloaded = { _, _ -> true },
            finishedChapter = ch,
        )
        val explicitExcluded = NovelAutoDeletePolicy.selectAutoDeletableChapter(
            removeAfterReadSlots = 0,
            finishedChapterId = ch.id,
            allChapters = listOf(ch),
            mangaById = mapOf(2L to remoteManga),
            defaultManga = remoteManga,
            removeBookmarkedChapters = true,
            excludedCategoryIds = setOf(7L),
            mangaCategoryIds = { listOf(3L, 7L) },
            isDownloaded = { _, _ -> true },
            finishedChapter = ch,
        )

        assertNull(defaultExcluded)
        assertNull(explicitExcluded)
    }

    @Test
    fun `skips chapter that is not downloaded`() = runBlocking {
        val remoteManga = manga(2L, 999L)
        val ch = chapter(20L, 2L, read = true)

        val result = NovelAutoDeletePolicy.selectAutoDeletableChapter(
            removeAfterReadSlots = 0,
            finishedChapterId = ch.id,
            allChapters = listOf(ch),
            mangaById = mapOf(2L to remoteManga),
            defaultManga = remoteManga,
            removeBookmarkedChapters = true,
            excludedCategoryIds = emptySet(),
            mangaCategoryIds = { emptyList() },
            isDownloaded = { _, _ -> false },
            finishedChapter = ch,
        )

        assertNull(result)
    }
}
