package eu.kanade.tachiyomi.extension.novel.tts

/**
 * A synthesized TTS chunk mapped back to the exact range of UI paragraph blocks it covers.
 */
data class NovelTtsChunk(
    val text: String,
    val startBlockIndex: Int,
    val endBlockIndex: Int,
)

/**
 * Lightweight snapshot of a visible LazyColumn item for pure reading-position resolution.
 */
data class VisibleListItemSnapshot(
    val entryIndex: Int,
    val offset: Int,
    val size: Int,
)

/**
 * Metadata describing a render entry in the continuous novel reader.
 */
data class NovelTtsEntryDescriptor(
    val chapterId: Long,
    val blockIndex: Int?,
    val isImage: Boolean,
    val isReady: Boolean,
) {
    val isSpeakableBlock: Boolean
        get() = blockIndex != null && !isImage
}

/**
 * Resolved chapter and paragraph block from which TTS should start speaking.
 */
data class NovelTtsStartTarget(
    val chapterId: Long,
    val blockIndex: Int,
    val renderEntryIndex: Int,
)

/**
 * Tracks the reading anchor when TTS was paused so Play resumes mid-chunk only when
 * the user has not scrolled away or changed chapter/translation mode.
 */
data class PausedTtsResumeKey(
    val chapterId: Long,
    val isTranslated: Boolean,
    val anchorBlockIndex: Int,
    val chunkStartBlockIndex: Int,
    val chunkEndBlockIndex: Int,
)

object NovelTtsChunkPlanner {

    const val DEFAULT_INITIAL_CHUNK_MAX = 260
    const val DEFAULT_SUBSEQUENT_CHUNK_MAX = 550

    private val LINE_BREAK_REGEX = Regex("\\r?\\n+")

    fun isImageToken(block: String): Boolean {
        val trimmed = block.trim()
        return trimmed.startsWith("[[IMG:") && trimmed.endsWith("]]")
    }

    /**
     * Builds ordered TTS chunks from [blocks] starting at [startBlockIndex].
     * Skips image tokens and blocks that sanitize to blank text while preserving exact block indices.
     */
    fun buildChunksFromBlocks(
        blocks: List<String>,
        startBlockIndex: Int = 0,
        initialChunkMax: Int = DEFAULT_INITIAL_CHUNK_MAX,
        subsequentChunkMax: Int = DEFAULT_SUBSEQUENT_CHUNK_MAX,
    ): List<NovelTtsChunk> {
        if (blocks.isEmpty()) return emptyList()
        val safeStart = startBlockIndex.coerceAtLeast(0)
        if (safeStart >= blocks.size) return emptyList()

        val safeInitialMax = initialChunkMax.coerceAtLeast(80)
        val safeSubsequentMax = subsequentChunkMax.coerceAtLeast(120)

        val chunks = mutableListOf<NovelTtsChunk>()
        val current = StringBuilder()
        var currentStartBlock = -1
        var currentEndBlock = -1
        var isFirstChunk = true

        fun currentMax(): Int = if (isFirstChunk) safeInitialMax else safeSubsequentMax

        fun flushCurrent() {
            if (current.isNotEmpty() && currentStartBlock >= 0) {
                val flushed = current.toString().trim()
                if (flushed.isNotEmpty()) {
                    chunks.add(
                        NovelTtsChunk(
                            text = flushed,
                            startBlockIndex = currentStartBlock,
                            endBlockIndex = currentEndBlock.coerceAtLeast(currentStartBlock),
                        ),
                    )
                    isFirstChunk = false
                }
                current.clear()
                currentStartBlock = -1
                currentEndBlock = -1
            }
        }

        for (blockIdx in safeStart until blocks.size) {
            val rawBlock = blocks[blockIdx]
            if (rawBlock.isBlank() || isImageToken(rawBlock)) continue
            val sanitized = NovelSpeechSanitizer.sanitize(rawBlock)
            if (sanitized.isBlank()) continue

            val lines = sanitized.split(LINE_BREAK_REGEX).map { it.trim() }.filter { it.isNotEmpty() }
            for (line in lines) {
                val max = currentMax()
                if (current.length + line.length + 1 > max) {
                    if (current.isNotEmpty()) {
                        flushCurrent()
                    }
                    val updatedMax = currentMax()
                    if (line.length > updatedMax) {
                        var remaining = line
                        while (remaining.length > currentMax()) {
                            val limit = currentMax()
                            val splitIdx = remaining.take(limit)
                                .lastIndexOfAny(charArrayOf('.', '!', '?', ';', ':', '—', '–', ',', ' '))
                                .takeIf { it > 50 } ?: limit
                            val piece = remaining.substring(0, splitIdx).trim()
                            if (piece.isNotEmpty()) {
                                chunks.add(
                                    NovelTtsChunk(
                                        text = piece,
                                        startBlockIndex = blockIdx,
                                        endBlockIndex = blockIdx,
                                    ),
                                )
                                isFirstChunk = false
                            }
                            remaining = remaining.substring(splitIdx).trim()
                        }
                        if (remaining.isNotEmpty()) {
                            current.append(remaining)
                            currentStartBlock = blockIdx
                            currentEndBlock = blockIdx
                        }
                    } else {
                        current.append(line)
                        currentStartBlock = blockIdx
                        currentEndBlock = blockIdx
                    }
                } else {
                    if (current.isEmpty()) {
                        currentStartBlock = blockIdx
                    } else {
                        current.append(" ")
                    }
                    current.append(line)
                    currentEndBlock = blockIdx
                    if (isFirstChunk &&
                        current.length >= 100 &&
                        (line.endsWith('.') || line.endsWith('!') || line.endsWith('?'))
                    ) {
                        flushCurrent()
                    }
                }
            }
        }
        flushCurrent()
        return chunks
    }

    /**
     * Converts raw plain text into [NovelTtsChunk] entries for callers that do not pass block lists.
     */
    fun buildChunksFromText(
        text: String,
        initialChunkMax: Int = DEFAULT_INITIAL_CHUNK_MAX,
        subsequentChunkMax: Int = DEFAULT_SUBSEQUENT_CHUNK_MAX,
    ): List<NovelTtsChunk> {
        if (text.isBlank()) return emptyList()
        val lines = text.split(LINE_BREAK_REGEX).map { it.trim() }.filter { it.isNotEmpty() }
        return buildChunksFromBlocks(
            blocks = lines,
            startBlockIndex = 0,
            initialChunkMax = initialChunkMax,
            subsequentChunkMax = subsequentChunkMax,
        )
    }

    /**
     * Finds the nearest preceding speakable paragraph up to [upToBlockIndex] when the trailing
     * block(s) at the user's cursor contain only illustrations or dividers.
     */
    fun findLastSpeakableBlockIndex(
        blocks: List<String>,
        upToBlockIndex: Int = blocks.lastIndex,
    ): Int? {
        if (blocks.isEmpty()) return null
        val limit = upToBlockIndex.coerceIn(0, blocks.lastIndex)
        for (idx in limit downTo 0) {
            val candidate = blocks[idx]
            if (candidate.isBlank() || isImageToken(candidate)) continue
            if (NovelSpeechSanitizer.sanitize(candidate).isNotBlank()) {
                return idx
            }
        }
        return null
    }

    /**
     * Determines the active chapter and paragraph block at the user's current scroll position.
     * Items scrolled more than 60% off the top edge yield to the next substantially visible item.
     */
    fun resolveVisibleReadingTarget(
        visibleItems: List<VisibleListItemSnapshot>,
        firstVisibleItemIndex: Int,
        entries: List<NovelTtsEntryDescriptor>,
    ): NovelTtsStartTarget? {
        if (entries.isEmpty()) return null

        val primaryVisibleIdx = visibleItems.firstOrNull { snap ->
            snap.entryIndex in entries.indices &&
                (snap.offset >= 0 || snap.size <= 0 || (-snap.offset) <= (snap.size * 0.6f))
        }?.entryIndex
            ?: visibleItems.firstOrNull { it.entryIndex in entries.indices }?.entryIndex
            ?: firstVisibleItemIndex.coerceIn(0, entries.lastIndex)

        val anchorEntry = entries[primaryVisibleIdx]
        val anchorChapterId = anchorEntry.chapterId

        // If the visible item is already a speakable block, start right on it.
        if (anchorEntry.isSpeakableBlock && anchorEntry.blockIndex != null) {
            return NovelTtsStartTarget(
                chapterId = anchorChapterId,
                blockIndex = anchorEntry.blockIndex,
                renderEntryIndex = primaryVisibleIdx,
            )
        }

        // Otherwise (chapter header, divider/image, etc.), advance to the first speakable block in the same chapter.
        for (idx in primaryVisibleIdx until entries.size) {
            val candidate = entries[idx]
            if (candidate.chapterId != anchorChapterId) break
            if (candidate.isSpeakableBlock && candidate.blockIndex != null) {
                return NovelTtsStartTarget(
                    chapterId = anchorChapterId,
                    blockIndex = candidate.blockIndex,
                    renderEntryIndex = idx,
                )
            }
        }

        // Fallback if the user stopped on a trailing image at the very end of the chapter.
        if (anchorEntry.blockIndex != null) {
            return NovelTtsStartTarget(
                chapterId = anchorChapterId,
                blockIndex = anchorEntry.blockIndex,
                renderEntryIndex = primaryVisibleIdx,
            )
        }

        return null
    }

    /**
     * Resumes the exact paused chunk only if chapter, translation mode, and visible scroll anchor still match.
     */
    fun shouldResumePausedSession(
        pausedKey: PausedTtsResumeKey?,
        currentChapterId: Long?,
        currentBlockIndex: Int?,
        currentIsTranslated: Boolean,
    ): Boolean {
        if (pausedKey == null || currentChapterId == null || currentBlockIndex == null) return false
        if (pausedKey.chapterId != currentChapterId) return false
        if (pausedKey.isTranslated != currentIsTranslated) return false
        return currentBlockIndex == pausedKey.anchorBlockIndex ||
            currentBlockIndex in pausedKey.chunkStartBlockIndex..pausedKey.chunkEndBlockIndex
    }
}
