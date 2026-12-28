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

    @Test
    fun `resolveFinishedChapterIndices never marks peeked or unvisited chapters read`() {
        // Opening a short chapter without scrolling marks nothing read even if reachedEnd is true
        assertEquals(
            emptyList<Int>(),
            NovelSessionPersistencePolicy.resolveFinishedChapterIndices(
                loadedCount = 2,
                currentChapterIdx = 0,
                lastVisibleChapterIdx = 1,
                reachedEnd = true,
                isLastAtLastParagraph = true,
                userHasScrolled = false,
            ),
        )
        // Still inside chapter 0 while chapter 1 peeks at the bottom -> mark nothing read
        assertEquals(
            emptyList<Int>(),
            NovelSessionPersistencePolicy.resolveFinishedChapterIndices(
                loadedCount = 2,
                currentChapterIdx = 0,
                lastVisibleChapterIdx = 1,
                reachedEnd = true,
                isLastAtLastParagraph = true,
                userHasScrolled = true,
            ),
        )
        // Scrolled into chapter 1 -> mark only chapter 0 read, never chapter 1
        assertEquals(
            listOf(0),
            NovelSessionPersistencePolicy.resolveFinishedChapterIndices(
                loadedCount = 2,
                currentChapterIdx = 1,
                lastVisibleChapterIdx = 1,
                reachedEnd = false,
                isLastAtLastParagraph = false,
                userHasScrolled = true,
            ),
        )
        // Reached bottom of the final loaded chapter after scrolling -> mark it read too
        assertEquals(
            listOf(0, 1),
            NovelSessionPersistencePolicy.resolveFinishedChapterIndices(
                loadedCount = 2,
                currentChapterIdx = 1,
                lastVisibleChapterIdx = 1,
                reachedEnd = true,
                isLastAtLastParagraph = true,
                userHasScrolled = true,
            ),
        )
    }

    @Test
    fun `shouldTrimLeadingChapter keeps previous current and next chapters bounded`() {
        assertFalse(NovelSessionPersistencePolicy.shouldTrimLeadingChapter(loadedCount = 1, currentChapterIdx = 0))
        assertFalse(NovelSessionPersistencePolicy.shouldTrimLeadingChapter(loadedCount = 2, currentChapterIdx = 1))
        assertFalse(NovelSessionPersistencePolicy.shouldTrimLeadingChapter(loadedCount = 3, currentChapterIdx = 1))
        assertTrue(NovelSessionPersistencePolicy.shouldTrimLeadingChapter(loadedCount = 3, currentChapterIdx = 2))
        assertTrue(NovelSessionPersistencePolicy.shouldTrimLeadingChapter(loadedCount = 4, currentChapterIdx = 2))
    }
}
