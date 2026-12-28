package eu.kanade.tachiyomi.ui.profile

import android.app.Application
import android.net.Uri
import androidx.compose.ui.util.fastDistinctBy
import androidx.lifecycle.viewModelScope
import eu.kanade.domain.manga.resolveEntryContentType
import eu.kanade.tachiyomi.data.animedownload.AnimeDownloadManager
import eu.kanade.tachiyomi.data.download.DownloadManager
import eu.kanade.tachiyomi.data.profile.AchievementStats
import eu.kanade.tachiyomi.data.profile.ProfilePreferences
import eu.kanade.tachiyomi.data.profile.ProfileXpCalculator
import eu.kanade.tachiyomi.data.profile.YomotsuAchievement
import eu.kanade.tachiyomi.data.profile.YomotsuAchievementManager
import eu.kanade.tachiyomi.data.profile.YomotsuLevelManager
import eu.kanade.tachiyomi.data.profile.YomotsuTitle
import eu.kanade.tachiyomi.data.track.TrackerManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import mihon.core.viewmodel.StateViewModel
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.domain.history.interactor.GetDurationByManga
import tachiyomi.domain.manga.interactor.GetLibraryManga
import tachiyomi.domain.manga.repository.EntryMediaTypeRepository
import tachiyomi.domain.merge.model.ContentType
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.domain.track.interactor.GetTracks
import tachiyomi.domain.track.model.Track
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File
import java.io.FileOutputStream

sealed interface UserProfileState {
    data object Loading : UserProfileState
    data class Success(
        val username: String,
        val totalXp: Long,
        val totalChaptersRead: Int,
        val totalChapters: Int,
        val totalMangas: Int,
        val totalNovels: Int,
        val novelDownloads: Int,
        val completedNovels: Int,
        val totalEpisodesWatched: Int,
        val totalEpisodes: Int,
        val totalAnimes: Int,
        val totalDownloads: Int,
        val mangaDownloads: Int,
        val animeDownloads: Int,
        val completedMangas: Int,
        val completedAnimes: Int,
        val trackedTitleCount: Int,
        val meanScore: Double,
        val trackerCount: Int,
        val trackerNames: String,
        val unlockedAchievements: List<YomotsuAchievement>,
        val lockedAchievements: List<YomotsuAchievement>,
        val achievementStats: AchievementStats,
        val equippedTitle: YomotsuTitle,
        val unlockedTitles: List<YomotsuTitle>,
        val avatarUri: String?,
        val avatarPreset: String,
        val avatarType: String,
        val avatarBorder: String,
        val bannerUri: String?,
        val bannerPreset: String,
        val bannerType: String,
        val totalReadDurationMs: Long,
        val totalWatchDurationMs: Long,
        val hasUnmeasuredWatchHistory: Boolean = false,
    ) : UserProfileState
}

class UserProfileViewModel(
    private val downloadManager: DownloadManager = Injekt.get(),
    private val animeDownloadManager: AnimeDownloadManager = Injekt.get(),
    private val sourceManager: SourceManager = Injekt.get(),
    private val getLibraryManga: GetLibraryManga = Injekt.get(),
    private val getDurationByManga: GetDurationByManga = Injekt.get(),
    private val entryMediaTypeRepository: EntryMediaTypeRepository = Injekt.get(),
    private val getTracks: GetTracks = Injekt.get(),
    private val trackerManager: TrackerManager = Injekt.get(),
    private val profilePreferences: ProfilePreferences = Injekt.get(),
    private val context: Application = Injekt.get()
) : StateViewModel<UserProfileState>(UserProfileState.Loading) {

    private var loadJob: Job? = null

    init {
        loadProfile()
        observeLibraryChanges()
    }

    @OptIn(kotlinx.coroutines.FlowPreview::class)
    private fun observeLibraryChanges() {
        viewModelScope.launchIO {
            getLibraryManga.subscribe()
                .drop(1)
                .debounce(300L)
                .collectLatest { loadProfile() }
        }
    }

    fun loadProfile() {
        loadJob?.cancel()
        loadJob = viewModelScope.launchIO {
            val libraryManga = getLibraryManga.await()
            val distinctLibraryManga = libraryManga.fastDistinctBy { it.id }
            val storedTypes = entryMediaTypeRepository.all()

            val mediaTypeById = HashMap<Long, ContentType>(distinctLibraryManga.size + storedTypes.size)
            mediaTypeById.putAll(storedTypes)
            for (item in distinctLibraryManga) {
                mediaTypeById[item.manga.id] = resolveEntryContentType(
                    sourceManager.get(item.manga.source),
                    storedTypes[item.manga.id],
                )
            }

            val animeList = distinctLibraryManga.filter { mediaTypeById[it.manga.id] == ContentType.ANIME }
            val novelList = distinctLibraryManga.filter { mediaTypeById[it.manga.id] == ContentType.NOVEL }
            val mangaList = distinctLibraryManga.filter {
                val t = mediaTypeById[it.manga.id]
                t != ContentType.ANIME && t != ContentType.NOVEL
            }

            val totalMangas = mangaList.size
            val completedMangas = mangaList.count { it.manga.status.toInt() == eu.kanade.tachiyomi.source.model.SManga.COMPLETED && it.unreadCount == 0L }

            val totalNovels = novelList.size
            val completedNovels = novelList.count { it.manga.status.toInt() == eu.kanade.tachiyomi.source.model.SManga.COMPLETED && it.unreadCount == 0L }

            val readChapterCount = mangaList.sumOf { it.readCount }.toInt() + novelList.sumOf { it.readCount }.toInt()
            val totalChapterCount = mangaList.sumOf { it.totalChapters }.toInt() + novelList.sumOf { it.totalChapters }.toInt()
            val downloadCount = downloadManager.getDownloadCount()
            val novelDownloadCount = novelList.sumOf {
                eu.kanade.tachiyomi.extension.novel.download.NovelDownloadManager.getDownloadCount(it.manga.id)
            }
            val totalAnimes = animeList.size
            val watchedEpisodesCount = animeList.sumOf { it.readCount }.toInt()
            val totalEpisodeCount = animeList.sumOf { it.totalChapters }.toInt()
            val completedAnimes = animeList.count { it.manga.status.toInt() == eu.kanade.tachiyomi.source.model.SManga.COMPLETED && it.unreadCount == 0L }
            val animeDownloadCount = animeDownloadManager.getDownloadCount()

            val totalDownloads = downloadCount + novelDownloadCount + animeDownloadCount

            val durationByManga = getDurationByManga.await()
            val (totalReadDurationMs, totalWatchDurationMs) = ProfileXpCalculator.partitionDurations(
                durationByManga = durationByManga,
                mediaTypeByManga = mediaTypeById,
            )
            val hasUnmeasuredWatchHistory = ProfileXpCalculator.hasUnmeasuredWatchHistory(
                watchedEpisodesCount = watchedEpisodesCount,
                watchDurationMs = totalWatchDurationMs,
            )

            val milestones = profilePreferences.syncDownloadHighWaterMarks(
                currentManga = downloadCount,
                currentAnime = animeDownloadCount,
                currentNovel = novelDownloadCount,
            )
            val xpSummary = ProfileXpCalculator.calculateXpSummary(
                chaptersRead = readChapterCount,
                episodesWatched = watchedEpisodesCount,
                milestones = milestones,
            )
            val totalXp = xpSummary.totalXp
            val currentLevel = xpSummary.level
            val unlockedTitles = YomotsuLevelManager.getUnlockedTitles(currentLevel)

            val savedTitleId = profilePreferences.getEquippedTitleId()
            val equippedTitle = unlockedTitles.find { it.name == savedTitleId }
                ?: unlockedTitles.firstOrNull()
                ?: YomotsuLevelManager.ALL_TITLES.first()

            val stats = AchievementStats(
                chaptersRead = readChapterCount,
                mangasInLibrary = totalMangas,
                downloads = milestones.maxMangaDownloads,
                episodesWatched = watchedEpisodesCount,
                animesInLibrary = totalAnimes,
                novelsInLibrary = totalNovels,
                novelChaptersRead = novelList.sumOf { it.readCount }.toInt(),
                novelDownloads = milestones.maxNovelDownloads,
                animeDownloads = milestones.maxAnimeDownloads,
            )

            val unlockedIds = ProfileXpCalculator.resolveUnlockedAchievementIds(
                stats = stats,
                persistedUnlocked = profilePreferences.getUnlockedAchievements(),
                persistedNotified = profilePreferences.getNotifiedAchievements(),
            )
            profilePreferences.mergeUnlockedAchievements(unlockedIds)

            val unlocked = YomotsuAchievementManager.ALL_ACHIEVEMENTS.filter {
                it.id in unlockedIds
            }
            val locked = YomotsuAchievementManager.ALL_ACHIEVEMENTS.filterNot {
                it.id in unlockedIds
            }

            val loggedInTrackers = trackerManager.loggedInTrackers()
            val loggedInTrackerIds = loggedInTrackers.map { it.id }.toHashSet()
            val libraryMangaIds = distinctLibraryManga.map { it.id }.toHashSet()

            val allLibraryTracks = getTracks.awaitAll()
                .filter { it.mangaId in libraryMangaIds && it.trackerId in loggedInTrackerIds }
            val mangaTrackMap = allLibraryTracks.groupBy { it.mangaId }
            val trackedTitleCount = mangaTrackMap.count { it.value.isNotEmpty() }

            val scoredTracks = allLibraryTracks.filter { it.score > 0.0 }
            val meanScore = if (scoredTracks.isNotEmpty()) {
                scoredTracks.mapNotNull { track ->
                    val service = trackerManager.get(track.trackerId)
                    service?.get10PointScore(track)
                }.filter { !it.isNaN() }.average()
            } else {
                Double.NaN
            }

            val trackerNames = if (loggedInTrackers.isNotEmpty()) {
                loggedInTrackers.joinToString(" • ") { it.name }
            } else {
                ""
            }

            mutableState.update {
                UserProfileState.Success(
                    username = profilePreferences.getUsername(),
                    totalXp = totalXp,
                    totalChaptersRead = readChapterCount,
                    totalChapters = totalChapterCount,
                    totalMangas = totalMangas,
                    totalNovels = totalNovels,
                    novelDownloads = novelDownloadCount,
                    completedNovels = completedNovels,
                    totalEpisodesWatched = watchedEpisodesCount,
                    totalEpisodes = totalEpisodeCount,
                    totalAnimes = totalAnimes,
                    totalDownloads = totalDownloads,
                    mangaDownloads = downloadCount,
                    animeDownloads = animeDownloadCount,
                    completedMangas = completedMangas,
                    completedAnimes = completedAnimes,
                    trackedTitleCount = trackedTitleCount,
                    meanScore = meanScore,
                    trackerCount = loggedInTrackers.size,
                    trackerNames = trackerNames,
                    unlockedAchievements = unlocked,
                    lockedAchievements = locked,
                    achievementStats = stats,
                    equippedTitle = equippedTitle,
                    unlockedTitles = unlockedTitles,
                    avatarUri = profilePreferences.getAvatarUri(),
                    avatarPreset = profilePreferences.getAvatarPreset(),
                    avatarType = profilePreferences.getAvatarType(),
                    avatarBorder = profilePreferences.getAvatarBorder(),
                    bannerUri = profilePreferences.getBannerUri(),
                    bannerPreset = profilePreferences.getBannerPreset(),
                    bannerType = profilePreferences.getBannerType(),
                    totalReadDurationMs = totalReadDurationMs,
                    totalWatchDurationMs = totalWatchDurationMs,
                    hasUnmeasuredWatchHistory = hasUnmeasuredWatchHistory,
                )
            }
        }
    }

    private inline fun updateSuccessState(transform: (UserProfileState.Success) -> UserProfileState.Success) {
        mutableState.update { current ->
            if (current is UserProfileState.Success) transform(current) else current
        }
    }

    fun setEquippedTitle(title: YomotsuTitle) {
        profilePreferences.setEquippedTitleId(title.name)
        updateSuccessState { it.copy(equippedTitle = title) }
    }

    fun setAvatarBorder(borderId: String) {
        profilePreferences.setAvatarBorder(borderId)
        updateSuccessState { it.copy(avatarBorder = borderId) }
    }

    fun setUsername(name: String) {
        profilePreferences.setUsername(name)
        updateSuccessState { it.copy(username = name.ifBlank { "Veterano Yomotsu" }) }
    }

    fun setAvatarPreset(presetId: String) {
        profilePreferences.setAvatarPreset(presetId)
        updateSuccessState { it.copy(avatarType = "preset", avatarPreset = presetId, avatarUri = null) }
    }

    fun setBannerPreset(presetId: String) {
        profilePreferences.setBannerPreset(presetId)
        updateSuccessState { it.copy(bannerType = "preset", bannerPreset = presetId, bannerUri = null) }
    }

    fun setAvatarCustom(uriString: String?) {
        viewModelScope.launchIO {
            if (uriString == null) {
                profilePreferences.setAvatarPreset("preset_sung_jinwoo")
                updateSuccessState {
                    it.copy(avatarType = "preset", avatarPreset = "preset_sung_jinwoo", avatarUri = null)
                }
                return@launchIO
            }
            val oldUri = profilePreferences.getAvatarUri()
            if (oldUri != null && oldUri.contains("profile_images")) {
                try { File(oldUri).delete() } catch (e: Exception) {
                    logcat.logcat("UserProfileViewModel", logcat.LogPriority.WARN) { "Failed to delete old avatar file: ${e.message}" }
                }
            }
            val ext = try { getExtensionFromUri(Uri.parse(uriString)) } catch (_: Exception) { "jpg" }
            val localPath = copyUriToLocal(uriString, "avatar_${System.currentTimeMillis()}.$ext")
            if (localPath != null) {
                profilePreferences.setAvatarCustom(localPath)
                updateSuccessState { it.copy(avatarType = "custom", avatarUri = localPath) }
            }
        }
    }

    fun setBannerCustom(uriString: String?) {
        viewModelScope.launchIO {
            if (uriString == null) {
                profilePreferences.setBannerPreset("banner_abyss")
                updateSuccessState {
                    it.copy(bannerType = "preset", bannerPreset = "banner_abyss", bannerUri = null)
                }
                return@launchIO
            }
            val oldUri = profilePreferences.getBannerUri()
            if (oldUri != null && oldUri.contains("profile_images")) {
                try { File(oldUri).delete() } catch (e: Exception) {
                    logcat.logcat("UserProfileViewModel", logcat.LogPriority.WARN) { "Failed to delete old banner file: ${e.message}" }
                }
            }
            val ext = try { getExtensionFromUri(Uri.parse(uriString)) } catch (_: Exception) { "jpg" }
            val localPath = copyUriToLocal(uriString, "banner_${System.currentTimeMillis()}.$ext")
            if (localPath != null) {
                profilePreferences.setBannerCustom(localPath)
                updateSuccessState { it.copy(bannerType = "custom", bannerUri = localPath) }
            }
        }
    }

    // Compatibility aliases
    fun setAvatarUri(uriString: String?) = setAvatarCustom(uriString)
    fun setBannerUri(uriString: String?) = setBannerCustom(uriString)

    private fun getExtensionFromUri(uri: Uri): String {
        val mimeType = try { context.contentResolver.getType(uri) } catch (_: Exception) { null }
        return when {
            mimeType?.contains("gif", ignoreCase = true) == true -> "gif"
            mimeType?.contains("webp", ignoreCase = true) == true -> "webp"
            mimeType?.contains("png", ignoreCase = true) == true -> "png"
            mimeType?.contains("jpeg", ignoreCase = true) == true || mimeType?.contains("jpg", ignoreCase = true) == true -> "jpg"
            else -> {
                try {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val bytes = ByteArray(12)
                        val count = stream.read(bytes)
                        if (count >= 3 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte()) {
                            return "gif"
                        }
                        if (count >= 12 && bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte() && bytes[3] == 'F'.code.toByte() &&
                            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() && bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
                        ) {
                            return "webp"
                        }
                        if (count >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte() && bytes[2] == 'N'.code.toByte() && bytes[3] == 'G'.code.toByte()) {
                            return "png"
                        }
                    }
                } catch (e: Exception) {
                    logcat.logcat("UserProfileViewModel", logcat.LogPriority.WARN) { "Failed to sniff image extension from URI: ${e.message}" }
                }
                "jpg"
            }
        }
    }

    private fun copyUriToLocal(uriString: String?, filename: String): String? {
        if (uriString == null) return null
        if (!uriString.startsWith("content://") && !uriString.startsWith("file://")) return uriString

        return try {
            val uri = Uri.parse(uriString)
            val inputStream = context.contentResolver.openInputStream(uri) ?: return null
            val profileDir = File(context.filesDir, "profile_images")
            if (!profileDir.exists()) profileDir.mkdirs()
            val destFile = File(profileDir, filename)

            FileOutputStream(destFile).use { output ->
                inputStream.copyTo(output)
            }
            destFile.absolutePath
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
