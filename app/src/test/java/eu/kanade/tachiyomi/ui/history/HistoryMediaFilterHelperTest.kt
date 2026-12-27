package eu.kanade.tachiyomi.ui.history

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tachiyomi.domain.history.model.HistoryWithRelations
import tachiyomi.domain.manga.model.MangaCover
import tachiyomi.domain.merge.model.ContentType
import java.util.Date

class HistoryMediaFilterHelperTest {

    private fun entry(
        id: Long,
        mangaId: Long,
        sourceId: Long,
    ): HistoryWithRelations = HistoryWithRelations(
        id = id,
        chapterId = id * 10,
        mangaId = mangaId,
        title = "Title $mangaId",
        chapterNumber = 1.0,
        readAt = Date(1_000L + id),
        readDuration = 100L,
        coverData = MangaCover(
            mangaId = mangaId,
            sourceId = sourceId,
            isMangaFavorite = false,
            url = null,
            lastModified = 0L,
        ),
    )

    @Test
    fun `buildHistoryClearPlan counts matching media over unfiltered entries`() {
        val entries = listOf(
            entry(id = 1, mangaId = 10, sourceId = 1),
            entry(id = 2, mangaId = 10, sourceId = 1),
            entry(id = 3, mangaId = 20, sourceId = 2),
            entry(id = 4, mangaId = 30, sourceId = 3),
        )
        val typeMap = mapOf(
            1L to ContentType.MANGA,
            2L to ContentType.ANIME,
            3L to ContentType.NOVEL,
        )

        val animePlan = buildHistoryClearPlan(entries, "ANIME") { typeMap.getValue(it.coverData.sourceId) }
        assertEquals("ANIME", animePlan.mediaFilter)
        assertEquals(setOf(20L), animePlan.matchingMangaIds)
        assertEquals(1, animePlan.matchingCount)
        assertEquals(4, animePlan.totalCount)

        val novelPlan = buildHistoryClearPlan(entries, "NOVEL") { typeMap.getValue(it.coverData.sourceId) }
        assertEquals(setOf(30L), novelPlan.matchingMangaIds)
        assertEquals(1, novelPlan.matchingCount)
        assertEquals(4, novelPlan.totalCount)

        val mangaPlan = buildHistoryClearPlan(entries, "MANGA") { typeMap.getValue(it.coverData.sourceId) }
        assertEquals(setOf(10L), mangaPlan.matchingMangaIds)
        assertEquals(2, mangaPlan.matchingCount)
        assertEquals(4, mangaPlan.totalCount)

        val allPlan = buildHistoryClearPlan(entries, "ALL") { typeMap.getValue(it.coverData.sourceId) }
        assertEquals(setOf(10L, 20L, 30L), allPlan.matchingMangaIds)
        assertEquals(4, allPlan.matchingCount)
        assertEquals(4, allPlan.totalCount)
    }

    @Test
    fun `buildHistoryClearPlan returns zero matching count when filter has no entries`() {
        val entries = listOf(entry(id = 1, mangaId = 10, sourceId = 1))
        val plan = buildHistoryClearPlan(entries, "NOVEL") { ContentType.MANGA }
        assertEquals(emptySet<Long>(), plan.matchingMangaIds)
        assertEquals(0, plan.matchingCount)
        assertEquals(1, plan.totalCount)
    }
}
