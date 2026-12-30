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

    /**
     * Marks a chapter as finished only after the user has scrolled past it into a later chapter,
     * or genuinely reached the last paragraph of the bottom-most loaded chapter after scrolling.
     * Peeking the start of the next chapter never marks the next chapter (or skipped chapters) read.
     */
    fun resolveFinishedChapterIndices(
        loadedCount: Int,
        currentChapterIdx: Int,
        lastVisibleChapterIdx: Int,
        reachedEnd: Boolean,
        isLastAtLastParagraph: Boolean,
        userHasScrolled: Boolean,
    ): List<Int> {
        if (loadedCount <= 0 || !userHasScrolled) return emptyList()
        val safeCurrent = currentChapterIdx.coerceIn(0, loadedCount - 1)
        val result = mutableListOf<Int>()
        for (idx in 0 until safeCurrent) {
            result.add(idx)
        }
        if (reachedEnd && safeCurrent == lastVisibleChapterIdx && isLastAtLastParagraph) {
            result.add(safeCurrent)
        }
        return result
    }

    /**
     * Keeps the continuous novel LazyColumn bounded to a small sliding window (previous, current, next)
     * like the manga continuous reader instead of accumulating every opened chapter in memory.
     */
    fun shouldTrimLeadingChapter(
        loadedCount: Int,
        currentChapterIdx: Int,
        minKeepPrevious: Int = 1,
    ): Boolean {
        return currentChapterIdx > minKeepPrevious && loadedCount > minKeepPrevious + 1
    }

    data class ScrollMenuHideResult(
        val nextAccumulatedDeltaPx: Float,
        val shouldHideMenu: Boolean,
    )

    /**
     * Accumulates user scroll deltas in one direction and signals hiding floating reader bars
     * once the configured threshold is reached. Reversing scroll direction resets accumulation.
     */
    fun evaluateScrollMenuHide(
        menuVisible: Boolean,
        accumulatedDeltaPx: Float,
        deltaYPx: Float,
        thresholdPx: Float,
    ): ScrollMenuHideResult {
        if (!menuVisible) {
            return ScrollMenuHideResult(nextAccumulatedDeltaPx = 0f, shouldHideMenu = false)
        }
        if (deltaYPx == 0f) {
            return ScrollMenuHideResult(nextAccumulatedDeltaPx = accumulatedDeltaPx, shouldHideMenu = false)
        }
        val safeThreshold = thresholdPx.coerceAtLeast(1f)
        val base = if ((accumulatedDeltaPx > 0f && deltaYPx < 0f) || (accumulatedDeltaPx < 0f && deltaYPx > 0f)) {
            0f
        } else {
            accumulatedDeltaPx
        }
        val next = base + deltaYPx
        return if (kotlin.math.abs(next) >= safeThreshold) {
            ScrollMenuHideResult(nextAccumulatedDeltaPx = 0f, shouldHideMenu = true)
        } else {
            ScrollMenuHideResult(nextAccumulatedDeltaPx = next, shouldHideMenu = false)
        }
    }
}
