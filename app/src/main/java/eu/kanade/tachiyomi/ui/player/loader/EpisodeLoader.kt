package eu.kanade.tachiyomi.ui.player.loader

import eu.kanade.domain.episode.model.toSEpisode
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.model.Hoster
import eu.kanade.tachiyomi.animesource.model.Hoster.Companion.toHosterList
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.animesource.online.ParsedAnimeHttpSource
import eu.kanade.tachiyomi.data.animedownload.AnimeDownloadManager
import eu.kanade.tachiyomi.source.online.HttpSource
import eu.kanade.tachiyomi.ui.player.controls.components.sheets.HosterState
import kotlinx.coroutines.CancellationException
import logcat.LogPriority
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.anime.model.Anime
import tachiyomi.domain.episode.model.Episode
import tachiyomi.domain.source.service.SourceManager
import tachiyomi.source.local.LocalAnimeSource
import tachiyomi.source.local.LocalSource
import tachiyomi.source.local.io.LocalAnimeSourceFileSystem
import tachiyomi.source.local.io.LocalSourceFileSystem
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/**
 * Loader used to retrieve the hosters for a given episode.
 */
class EpisodeLoader {
    companion object {

        /**
         * Returns a list of hosters of an [episode] based on the type of [source] used.
         *
         * @param episode the episode being parsed.
         * @param anime the anime of the episode.
         * @param source the source of the anime.
         */
        suspend fun getHosters(
            episode: Episode,
            anime: Anime,
            source: eu.kanade.tachiyomi.source.Source,
            sourceManager: SourceManager? = null,
        ): List<Hoster> {
            val isDownloaded = isDownload(episode, anime)
            return when {
                isDownloaded -> getHostersOnDownloaded(episode, anime, source)
                source is AnimeHttpSource -> getHostersOnHttp(episode, source)
                source is LocalAnimeSource -> getHostersOnLocalAnime(episode)
                source is LocalSource -> getHostersOnLocal(episode)
                else -> error("source not supported")
            }
        }

        /**
         * Returns true if the given [episode] is downloaded.
         *
         * @param episode the episode being parsed.
         * @param anime the anime of the episode.
         */
        fun isDownload(episode: Episode, anime: Anime): Boolean {
            val downloadManager: AnimeDownloadManager = Injekt.get()
            return downloadManager.isEpisodeDownloaded(
                episodeName = episode.name,
                episodeScanlator = episode.scanlator,
                animeTitle = anime.ogTitle,
                sourceId = anime.source,
                skipCache = true,
            ) || (
                anime.title != anime.ogTitle &&
                    downloadManager.isEpisodeDownloaded(
                        episodeName = episode.name,
                        episodeScanlator = episode.scanlator,
                        animeTitle = anime.title,
                        sourceId = anime.source,
                        skipCache = true,
                    )
                )
        }

        private fun checkHasHosters(source: AnimeHttpSource): Boolean {
            var current: Class<in AnimeHttpSource> = source.javaClass
            while (true) {
                if (current == ParsedAnimeHttpSource::class.java ||
                    current == AnimeHttpSource::class.java ||
                    current == AnimeSource::class.java
                ) {
                    return false
                }
                if (current.declaredMethods.any {
                        it.name in
                            listOf("getHosterList", "hosterListRequest", "hosterListParse")
                    }
                ) {
                    return true
                }
                current = current.superclass ?: return false
            }
        }

        /**
         * Returns a list of hosters when the [episode] is online.
         *
         * @param episode the episode being parsed.
         * @param source the online source of the episode.
         */
        private suspend fun getHostersOnHttp(episode: Episode, source: AnimeHttpSource): List<Hoster> {
            val hasHosters = checkHasHosters(source)
            return withIOContext {
                if (hasHosters) {
                    try {
                        val hosters = source.getHosterList(episode.toSEpisode())
                            .let { source.run { it.sortHosters() } }
                        if (hosters.isNotEmpty()) {
                            return@withIOContext hosters
                        }
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        logcat(LogPriority.WARN, e) {
                            "getHosterList failed for ${source.name}, trying getVideoList fallback"
                        }
                    }
                }

                try {
                    source.getVideoList(episode.toSEpisode())
                        .let { source.run { it.sortVideos() } }
                        .toHosterList()
                } catch (e: Throwable) {
                    if (e is CancellationException) throw e
                    logcat(LogPriority.ERROR, e) {
                        "Failed to get videos for episode: ${episode.name} on source: ${source.name}"
                    }
                    emptyList()
                }
            }
        }

        /**
         * Returns the hoster when the [episode] is downloaded.
         *
         * @param episode the episode being parsed.
         * @param anime the anime of the episode.
         * @param source the source of the anime.
         */
        private fun getHostersOnDownloaded(
            episode: Episode,
            anime: Anime,
            source: eu.kanade.tachiyomi.source.Source,
        ): List<Hoster> {
            val downloadManager: AnimeDownloadManager = Injekt.get()
            return try {
                val video = downloadManager.buildVideo(source, anime, episode)
                listOf(video).toHosterList()
            } catch (_: Throwable) {
                emptyList()
            }
        }

        /**
         * Returns the hoster when the [episode] is from local anime source.
         *
         * @param episode the episode being parsed.
         */
        private fun getHostersOnLocalAnime(
            episode: Episode,
        ): List<Hoster> {
            return try {
                val (animeDirName, episodeName) = episode.url.split('/', limit = 2)
                val fileSystem: LocalAnimeSourceFileSystem = Injekt.get()
                val videoFile = fileSystem.getAnimeDirectory(animeDirName)
                    ?.findFile(episodeName)
                    ?: return emptyList()
                val videoUri = videoFile.uri

                val video = Video(
                    videoUrl = videoUri.toString(),
                    videoTitle = episode.name,
                    initialized = true,
                ).apply { status = Video.State.Ready }
                listOf(video).toHosterList()
            } catch (e: Exception) {
                logcat(LogPriority.ERROR, e) { "Failed to get hosters for local anime episode: ${episode.name}" }
                emptyList()
            }
        }

        /**
         * Returns the hoster when the [episode] is from local source.
         *
         * @param episode the episode being parsed.
         */
        private fun getHostersOnLocal(
            episode: Episode,
        ): List<Hoster> {
            return try {
                val (animeDirName, episodeName) = episode.url.split('/', limit = 2)
                val fileSystem: LocalSourceFileSystem = Injekt.get()
                val videoFile = fileSystem.getBaseDirectory()
                    ?.findFile(animeDirName)
                    ?.findFile(episodeName)
                val videoUri = videoFile!!.uri

                val video = Video(
                    videoUri.toString(),
                    "Local source: ${episode.url}",
                )
                listOf(video).toHosterList()
            } catch (_: Exception) {
                emptyList()
            }
        }

        /**
         * Returns a list of videos of a [hoster] based on the type of [source] used.
         * Note that for every type of episode except non-downloaded online, `videoList`
         * will be set to null.
         *
         * @param source the source of the anime.
         * @param hoster the hoster.
         */
        private suspend fun getVideos(source: eu.kanade.tachiyomi.source.Source, hoster: Hoster): List<Video> {
            val videos = when {
                hoster.videoList != null && source is AnimeHttpSource -> {
                    try {
                        hoster.videoList!!.parseVideoUrls(source)
                    } catch (e: Throwable) {
                        if (e is CancellationException) throw e
                        logcat(LogPriority.ERROR, e) { "Failed to parse video URLs, using raw list" }
                        hoster.videoList!!
                    }
                }
                hoster.videoList != null -> hoster.videoList!!
                source is AnimeHttpSource -> getVideosOnHttp(source, hoster)
                else -> error("source not supported")
            }

            return if (source is AnimeHttpSource) {
                source.run { videos.sortVideos() }
            } else {
                videos
            }
        }

        /**
         * Returns a list of hosters when the [Episode] is online.
         *
         * @param source the online source of the episode.
         * @param hoster the hoster.
         */
        private suspend fun getVideosOnHttp(source: AnimeHttpSource, hoster: Hoster): List<Video> {
            return withIOContext { source.getVideoList(hoster) }
                .parseVideoUrls(source)
        }

        // Compatibility helper for video URL parsing with extension library
        private suspend fun List<Video>.parseVideoUrls(source: AnimeHttpSource): List<Video> {
            return withIOContext {
                this@parseVideoUrls.map { video ->
                    if (video.videoUrl != "null") return@map video

                    val newVideoUrl = source.getVideoUrl(video)
                    video.copy(videoUrl = newVideoUrl)
                }
            }
        }

        suspend fun loadHosterVideos(source: eu.kanade.tachiyomi.source.Source, hoster: Hoster, force: Boolean = false): HosterState {
            if (!force && hoster.lazy) {
                return HosterState.Idle(hoster.hosterName)
            }

            return try {
                val videos = getVideos(source, hoster)
                HosterState.Ready(hoster.hosterName, videos, List(videos.size) { Video.State.Queue })
            } catch (e: Throwable) {
                if (e is CancellationException) {
                    throw e
                }

                HosterState.Error(hoster.hosterName)
            }
        }
    }
}
