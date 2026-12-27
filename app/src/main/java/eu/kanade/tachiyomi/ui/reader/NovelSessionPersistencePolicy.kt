package eu.kanade.tachiyomi.ui.reader

/**
 * Pure policy helpers governing persistence, cleanup, achievements, and tracker sync
 * during a novel reading session.
 */
object NovelSessionPersistencePolicy {
    fun shouldPersistHistory(incognitoMode: Boolean): Boolean = !incognitoMode

    fun shouldPersistProgress(incognitoMode: Boolean): Boolean = !incognitoMode

    fun shouldPersistScrollPrefs(incognitoMode: Boolean): Boolean = !incognitoMode

    fun shouldAutoDeleteAfterRead(incognitoMode: Boolean): Boolean = !incognitoMode

    fun shouldCheckAchievements(incognitoMode: Boolean): Boolean = !incognitoMode

    fun shouldSyncTrack(incognitoMode: Boolean, autoUpdateTrack: Boolean): Boolean =
        !incognitoMode && autoUpdateTrack

    fun resolveTrackTargetIds(
        primaryMangaId: Long,
        mergedMangaIdsWithTracks: Collection<Long>,
        isMerged: Boolean,
    ): List<Long> {
        if (!isMerged) return listOf(primaryMangaId)
        return mergedMangaIdsWithTracks.distinct().ifEmpty { listOf(primaryMangaId) }
    }
}
