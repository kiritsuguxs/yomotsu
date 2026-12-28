package eu.kanade.tachiyomi.data.profile

import tachiyomi.domain.merge.model.ContentType

data class ProfileDownloadMilestones(
    val maxMangaDownloads: Int = 0,
    val maxAnimeDownloads: Int = 0,
    val maxNovelDownloads: Int = 0,
) {
    val totalChapterDownloads: Int get() = maxMangaDownloads + maxNovelDownloads
}

data class ProfileXpSummary(
    val totalXp: Long,
    val level: Int,
    val progress: Float,
    val milestones: ProfileDownloadMilestones,
)

object ProfileXpCalculator {

    fun resolveDownloadMilestones(
        currentManga: Int,
        currentAnime: Int,
        currentNovel: Int,
        storedMaxManga: Int,
        storedMaxAnime: Int,
        storedMaxNovel: Int,
        awardedMangaCount: Int,
        awardedAnimeCount: Int,
        awardedNovelCount: Int,
    ): ProfileDownloadMilestones {
        return ProfileDownloadMilestones(
            maxMangaDownloads = maxOf(currentManga, storedMaxManga, awardedMangaCount).coerceAtLeast(0),
            maxAnimeDownloads = maxOf(currentAnime, storedMaxAnime, awardedAnimeCount).coerceAtLeast(0),
            maxNovelDownloads = maxOf(currentNovel, storedMaxNovel, awardedNovelCount).coerceAtLeast(0),
        )
    }

    fun calculateXpSummary(
        chaptersRead: Int,
        episodesWatched: Int,
        milestones: ProfileDownloadMilestones,
    ): ProfileXpSummary {
        val totalXp = (chaptersRead.coerceAtLeast(0) * YomotsuLevelManager.XP_PER_CHAPTER_READ.toLong()) +
            (milestones.totalChapterDownloads.coerceAtLeast(0) * YomotsuLevelManager.XP_PER_CHAPTER_DOWNLOAD.toLong()) +
            (episodesWatched.coerceAtLeast(0) * YomotsuLevelManager.XP_PER_EPISODE_WATCHED.toLong()) +
            (milestones.maxAnimeDownloads.coerceAtLeast(0) * YomotsuLevelManager.XP_PER_EPISODE_DOWNLOAD.toLong())

        val level = YomotsuLevelManager.calculateLevelFromXp(totalXp)
        val currentLevelXp = YomotsuLevelManager.getXpRequiredForLevel(level)
        val nextLevelXp = YomotsuLevelManager.getXpRequiredForLevel(level + 1)
        val progress = if (nextLevelXp > currentLevelXp) {
            ((totalXp - currentLevelXp).toFloat() / (nextLevelXp - currentLevelXp).toFloat()).coerceIn(0f, 1f)
        } else {
            1f
        }
        return ProfileXpSummary(
            totalXp = totalXp,
            level = level,
            progress = progress,
            milestones = milestones,
        )
    }

    fun resolveUnlockedAchievementIds(
        stats: AchievementStats,
        persistedUnlocked: Set<String>,
        persistedNotified: Set<String>,
        achievements: List<YomotsuAchievement> = YomotsuAchievementManager.ALL_ACHIEVEMENTS,
    ): Set<String> {
        val result = HashSet<String>(persistedUnlocked.size + persistedNotified.size + achievements.size)
        result.addAll(persistedUnlocked)
        result.addAll(persistedNotified)
        for (achievement in achievements) {
            if (achievement.isUnlocked(stats)) {
                result.add(achievement.id)
            }
        }
        return result
    }

    fun partitionDurations(
        durationByManga: Map<Long, Long>,
        mediaTypeByManga: Map<Long, ContentType>,
    ): Pair<Long, Long> {
        var readMs = 0L
        var watchMs = 0L
        for ((mangaId, duration) in durationByManga) {
            if (duration <= 0L) continue
            if (mediaTypeByManga[mangaId] == ContentType.ANIME) {
                watchMs += duration
            } else {
                readMs += duration
            }
        }
        return readMs to watchMs
    }

    fun hasUnmeasuredWatchHistory(
        watchedEpisodesCount: Int,
        watchDurationMs: Long,
    ): Boolean = watchedEpisodesCount > 0 && watchDurationMs <= 0L
}
