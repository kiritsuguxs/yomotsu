package eu.kanade.tachiyomi.data.profile

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import tachiyomi.domain.merge.model.ContentType

class ProfileMetricsAndMilestonesTest {

    @Test
    fun `partitionDurations separates anime watch duration from manga and novel read duration`() {
        val durations = mapOf(
            1L to 180_000L, // manga
            2L to 300_000L, // anime
            3L to 120_000L, // novel
            4L to 60_000L, // unknown -> read
            5L to -10L, // invalid -> ignored
        )
        val types = mapOf(
            1L to ContentType.MANGA,
            2L to ContentType.ANIME,
            3L to ContentType.NOVEL,
        )
        val (readMs, watchMs) = ProfileXpCalculator.partitionDurations(durations, types)
        assertEquals(360_000L, readMs)
        assertEquals(300_000L, watchMs)
    }

    @Test
    fun `hasUnmeasuredWatchHistory flags episodes marked watched without duration`() {
        assertTrue(ProfileXpCalculator.hasUnmeasuredWatchHistory(watchedEpisodesCount = 5, watchDurationMs = 0L))
        assertFalse(ProfileXpCalculator.hasUnmeasuredWatchHistory(watchedEpisodesCount = 0, watchDurationMs = 0L))
        assertFalse(ProfileXpCalculator.hasUnmeasuredWatchHistory(watchedEpisodesCount = 5, watchDurationMs = 60_000L))
    }

    @Test
    fun `download milestones remain monotonic after deleting downloads and match XP summary`() {
        val milestones = ProfileXpCalculator.resolveDownloadMilestones(
            currentManga = 2,
            currentAnime = 1,
            currentNovel = 0,
            storedMaxManga = 10,
            storedMaxAnime = 4,
            storedMaxNovel = 5,
            awardedMangaCount = 8,
            awardedAnimeCount = 6,
            awardedNovelCount = 5,
        )
        assertEquals(10, milestones.maxMangaDownloads)
        assertEquals(6, milestones.maxAnimeDownloads)
        assertEquals(5, milestones.maxNovelDownloads)

        val summary = ProfileXpCalculator.calculateXpSummary(
            chaptersRead = 10,
            episodesWatched = 2,
            milestones = milestones,
        )
        val expectedXp =
            (10L * YomotsuLevelManager.XP_PER_CHAPTER_READ) +
                (15L * YomotsuLevelManager.XP_PER_CHAPTER_DOWNLOAD) +
                (2L * YomotsuLevelManager.XP_PER_EPISODE_WATCHED) +
                (6L * YomotsuLevelManager.XP_PER_EPISODE_DOWNLOAD)
        assertEquals(expectedXp, summary.totalXp)
        assertTrue(summary.progress in 0f..1f)
    }

    @Test
    fun `unlocked achievements stay unlocked even when current stats drop`() {
        val stats = AchievementStats(downloads = 0)
        val unlocked = ProfileXpCalculator.resolveUnlockedAchievementIds(
            stats = stats,
            persistedUnlocked = setOf("dl_1"),
            persistedNotified = setOf("dl_10"),
        )
        assertTrue("dl_1" in unlocked)
        assertTrue("dl_10" in unlocked)
    }
}
