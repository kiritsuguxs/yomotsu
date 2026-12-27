package eu.kanade.tachiyomi.ui.reader

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NovelSessionPersistencePolicyTest {

    @Test
    fun `incognito mode disables all writes, cleanup, achievements, and tracking`() {
        assertFalse(NovelSessionPersistencePolicy.shouldPersistHistory(incognitoMode = true))
        assertFalse(NovelSessionPersistencePolicy.shouldPersistProgress(incognitoMode = true))
        assertFalse(NovelSessionPersistencePolicy.shouldPersistScrollPrefs(incognitoMode = true))
        assertFalse(NovelSessionPersistencePolicy.shouldAutoDeleteAfterRead(incognitoMode = true))
        assertFalse(NovelSessionPersistencePolicy.shouldCheckAchievements(incognitoMode = true))
        assertFalse(NovelSessionPersistencePolicy.shouldSyncTrack(incognitoMode = true, autoUpdateTrack = true))
        assertFalse(NovelSessionPersistencePolicy.shouldSyncTrack(incognitoMode = true, autoUpdateTrack = false))
    }

    @Test
    fun `normal mode persists state and respects autoUpdateTrack`() {
        assertTrue(NovelSessionPersistencePolicy.shouldPersistHistory(incognitoMode = false))
        assertTrue(NovelSessionPersistencePolicy.shouldPersistProgress(incognitoMode = false))
        assertTrue(NovelSessionPersistencePolicy.shouldPersistScrollPrefs(incognitoMode = false))
        assertTrue(NovelSessionPersistencePolicy.shouldAutoDeleteAfterRead(incognitoMode = false))
        assertTrue(NovelSessionPersistencePolicy.shouldCheckAchievements(incognitoMode = false))
        assertFalse(NovelSessionPersistencePolicy.shouldSyncTrack(incognitoMode = false, autoUpdateTrack = false))
        assertTrue(NovelSessionPersistencePolicy.shouldSyncTrack(incognitoMode = false, autoUpdateTrack = true))
    }

    @Test
    fun `resolveTrackTargetIds handles merged and single works cleanly`() {
        assertEquals(
            listOf(10L),
            NovelSessionPersistencePolicy.resolveTrackTargetIds(
                primaryMangaId = 10L,
                mergedMangaIdsWithTracks = listOf(20L, 30L),
                isMerged = false,
            ),
        )
        assertEquals(
            listOf(20L, 30L),
            NovelSessionPersistencePolicy.resolveTrackTargetIds(
                primaryMangaId = 10L,
                mergedMangaIdsWithTracks = listOf(20L, 30L, 20L),
                isMerged = true,
            ),
        )
        assertEquals(
            listOf(10L),
            NovelSessionPersistencePolicy.resolveTrackTargetIds(
                primaryMangaId = 10L,
                mergedMangaIdsWithTracks = emptyList(),
                isMerged = true,
            ),
        )
    }
}
