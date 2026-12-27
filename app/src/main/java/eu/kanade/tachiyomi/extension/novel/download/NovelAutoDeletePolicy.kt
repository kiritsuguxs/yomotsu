package eu.kanade.tachiyomi.extension.novel.download

import tachiyomi.domain.chapter.model.Chapter
import tachiyomi.domain.manga.model.Manga
import tachiyomi.source.local.LocalNovelSource

/**
 * Selects the single app-downloaded novel chapter eligible for automatic cleanup after reading.
 * LocalNovelSource originals, bookmarked chapters, unread chapters, and excluded categories are
 * always protected.
 */
object NovelAutoDeletePolicy {

    suspend fun selectAutoDeletableChapter(
        removeAfterReadSlots: Int,
        finishedChapterId: Long,
        allChapters: List<Chapter>,
        mangaById: Map<Long, Manga>,
        defaultManga: Manga?,
        removeBookmarkedChapters: Boolean,
        excludedCategoryIds: Set<Long>,
        mangaCategoryIds: suspend (Long) -> List<Long>,
        isDownloaded: (mangaId: Long, chapterId: Long) -> Boolean,
        finishedChapter: Chapter? = null,
    ): Pair<Manga, Chapter>? {
        if (removeAfterReadSlots < 0) return null

        val finishedIdx = allChapters.indexOfFirst { it.id == finishedChapterId }
        val candidate = when {
            removeAfterReadSlots == 0 -> {
                if (finishedIdx != -1) {
                    allChapters[finishedIdx]
                } else {
                    finishedChapter?.takeIf { it.id == finishedChapterId }
                }
            }
            else -> {
                if (finishedIdx == -1) return null
                val targetIdx = finishedIdx - removeAfterReadSlots
                allChapters.getOrNull(targetIdx)
            }
        } ?: return null

        if (removeAfterReadSlots > 0 && !candidate.read) return null

        val targetManga = mangaById[candidate.mangaId] ?: defaultManga ?: return null
        if (targetManga.source == LocalNovelSource.ID) return null
        if (candidate.bookmark && !removeBookmarkedChapters) return null

        val categories = mangaCategoryIds(targetManga.id).ifEmpty { listOf(0L) }
        if (categories.any { it in excludedCategoryIds }) return null

        if (!isDownloaded(candidate.mangaId, candidate.id)) return null

        return targetManga to candidate
    }
}
