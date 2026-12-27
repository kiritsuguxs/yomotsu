package eu.kanade.tachiyomi.ui.history

import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.merge.model.ContentType

data class HistoryClearPlan(
    val mediaFilter: String,
    val matchingMangaIds: Set<Long>,
    val matchingCount: Int,
    val totalCount: Int,
)

/**
 * Computes exact deletion counts over unfiltered history entries using resolved live media types,
 * so clearing a filtered view never silently wipes unrelated media entries.
 */
internal fun buildHistoryClearPlan(
    entries: List<HistoryWithRelations>,
    mediaFilter: String,
    resolveType: (HistoryWithRelations) -> ContentType,
): HistoryClearPlan {
    val totalCount = entries.size
    if (mediaFilter == "ALL") {
        return HistoryClearPlan(
            mediaFilter = "ALL",
            matchingMangaIds = entries.mapTo(mutableSetOf()) { it.mangaId },
            matchingCount = totalCount,
            totalCount = totalCount,
        )
    }
    val matching = entries.filter { resolveType(it).name == mediaFilter }
    return HistoryClearPlan(
        mediaFilter = mediaFilter,
        matchingMangaIds = matching.mapTo(mutableSetOf()) { it.mangaId },
        matchingCount = matching.size,
        totalCount = totalCount,
    )
}
