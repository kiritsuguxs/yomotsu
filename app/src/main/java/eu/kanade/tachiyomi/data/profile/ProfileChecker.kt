package eu.kanade.tachiyomi.data.profile

import android.content.Context
import androidx.compose.ui.util.fastDistinctBy
import eu.kanade.domain.manga.resolveEntryContentType
import eu.kanade.tachiyomi.data.animedownload.AnimeDownloadManager
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.extension.novel.download.NovelDownloadManager
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.repository.EntryMediaTypeRepository
import tachiyomi.domain.merge.model.ContentType
import tachiyomi.domain.source.service.SourceManager
import uy.kohesive.injekt.api.get
import uy.kohesive.injekt.Injekt

object ProfileChecker {

    suspend fun checkAchievements(
        context: Context,
        getLibraryManga: GetLibraryManga = Injekt.get(),
        downloadManager: DownloadManager = Injekt.get(),
        animeDownloadManager: AnimeDownloadManager = Injekt.get(),
        sourceManager: SourceManager = Injekt.get(),
        profilePreferences: ProfilePreferences = Injekt.get(),
        entryMediaTypeRepository: EntryMediaTypeRepository = Injekt.get(),
    ) {
        val notifiedSet = profilePreferences.getNotifiedAchievements()
        val persistedUnlocked = profilePreferences.getUnlockedAchievements()

        val libraryManga = getLibraryManga.await()
        val distinctLibraryManga = libraryManga.fastDistinctBy { it.id }
        val storedTypes = entryMediaTypeRepository.all()

        val mediaTypeById = distinctLibraryManga.associate { item ->
            item.manga.id to resolveEntryContentType(sourceManager.get(item.manga.source), storedTypes[item.manga.id])
        }
        val animeList = distinctLibraryManga.filter { mediaTypeById[it.manga.id] == ContentType.ANIME }
        val novelList = distinctLibraryManga.filter { mediaTypeById[it.manga.id] == ContentType.NOVEL }
        val mangaList = distinctLibraryManga.filter {
            val t = mediaTypeById[it.manga.id]
            t != ContentType.ANIME && t != ContentType.NOVEL
        }

        val mangaChaptersRead = mangaList.sumOf { it.readCount }.toInt()
        val novelChaptersRead = novelList.sumOf { it.readCount }.toInt()
        val currentMangaDownloads = downloadManager.getDownloadCount()
        val currentAnimeDownloads = animeDownloadManager.getDownloadCount()
        val currentNovelDownloads = novelList.sumOf { NovelDownloadManager.getDownloadCount(it.manga.id) }

        val milestones = profilePreferences.syncDownloadHighWaterMarks(
            currentManga = currentMangaDownloads,
            currentAnime = currentAnimeDownloads,
            currentNovel = currentNovelDownloads,
        )

        val stats = AchievementStats(
            chaptersRead = mangaChaptersRead + novelChaptersRead,
            mangasInLibrary = mangaList.size,
            downloads = milestones.maxMangaDownloads,
            episodesWatched = animeList.sumOf { it.readCount }.toInt(),
            animesInLibrary = animeList.size,
            animeDownloads = milestones.maxAnimeDownloads,
            novelsInLibrary = novelList.size,
            novelChaptersRead = novelChaptersRead,
            novelDownloads = milestones.maxNovelDownloads,
        )

        val unlockedIds = ProfileXpCalculator.resolveUnlockedAchievementIds(
            stats = stats,
            persistedUnlocked = persistedUnlocked,
            persistedNotified = notifiedSet,
        )
        profilePreferences.mergeUnlockedAchievements(unlockedIds)

        val newlyUnlocked = YomotsuAchievementManager.ALL_ACHIEVEMENTS.filter {
            it.id in unlockedIds && it.id !in notifiedSet
        }

        if (newlyUnlocked.isNotEmpty()) {
            val notifier = ProfileNotifier(context)
            val updatedSet = notifiedSet.toMutableSet()

            for (achievement in newlyUnlocked) {
                notifier.showAchievementUnlocked(achievement)
                updatedSet.add(achievement.id)
            }

            profilePreferences.setNotifiedAchievements(updatedSet)
        }
    }
}
