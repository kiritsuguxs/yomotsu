package eu.kanade.tachiyomi.extension.novel.tts

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NovelTtsChunkPlannerTest {

    @Test
    fun `buildChunksFromBlocks starts exactly at requested blockIndex and skips images and dividers`() {
        val blocks = listOf(
            "Primeiro parágrafo que já foi lido.",
            "Segundo parágrafo que também já foi lido.",
            "[[IMG:https://example.com/art1.png]]",
            "---",
            "Parágrafo alvo onde o usuário parou de ler.",
            "Continuação imediata logo após o ponto de parada.",
        )

        val chunks = NovelTtsChunkPlanner.buildChunksFromBlocks(
            blocks = blocks,
            startBlockIndex = 2,
        )

        assertTrue(chunks.isNotEmpty())
        assertEquals(4, chunks.first().startBlockIndex)
        assertTrue(chunks.first().text.startsWith("Parágrafo alvo onde o usuário parou"))
        assertFalse(chunks.any { it.text.contains("Primeiro parágrafo") })
        assertFalse(chunks.any { it.text.contains("Segundo parágrafo") })
        assertEquals(5, chunks.last().endBlockIndex)
    }

    @Test
    fun `buildChunksFromBlocks splits oversized single paragraph while preserving its blockIndex`() {
        val longParagraph = buildString {
            repeat(12) { idx ->
                append("Esta é a frase número $idx com bastante texto para ultrapassar o limite do bloco inicial e subsequente de síntese. ")
            }
        }.trim()

        val chunks = NovelTtsChunkPlanner.buildChunksFromBlocks(
            blocks = listOf("Intro curta.", longParagraph),
            startBlockIndex = 1,
            initialChunkMax = 200,
            subsequentChunkMax = 320,
        )

        assertTrue(chunks.size >= 3)
        assertTrue(chunks.all { it.startBlockIndex == 1 && it.endBlockIndex == 1 })
    }

    @Test
    fun `findLastSpeakableBlockIndex skips trailing images and decorative symbols`() {
        val blocks = listOf(
            "Texto inicial.",
            "Último parágrafo falável do capítulo.",
            "[[IMG:https://example.com/end.png]]",
            "* * *",
        )

        assertEquals(1, NovelTtsChunkPlanner.findLastSpeakableBlockIndex(blocks, upToBlockIndex = 3))
        assertNull(NovelTtsChunkPlanner.findLastSpeakableBlockIndex(listOf("---", "[[IMG:x]]")))
    }

    @Test
    fun `resolveVisibleReadingTarget picks substantially visible block and skips mostly scrolled top item`() {
        val entries = listOf(
            NovelTtsEntryDescriptor(chapterId = 10L, blockIndex = null, isImage = false, isReady = true), // 0: header
            NovelTtsEntryDescriptor(chapterId = 10L, blockIndex = 0, isImage = false, isReady = true), // 1: block 0
            NovelTtsEntryDescriptor(chapterId = 10L, blockIndex = 1, isImage = true, isReady = true), // 2: image
            NovelTtsEntryDescriptor(chapterId = 10L, blockIndex = 2, isImage = false, isReady = true), // 3: block 2
            NovelTtsEntryDescriptor(chapterId = 11L, blockIndex = null, isImage = false, isReady = true), // 4: next header
            NovelTtsEntryDescriptor(chapterId = 11L, blockIndex = 0, isImage = false, isReady = true), // 5: ch11 block 0
        )

        // Top item scrolled 80% out of view -> skips to next item (image at idx 2 -> advances to speakable block 2 at idx 3)
        val skippedToNext = NovelTtsChunkPlanner.resolveVisibleReadingTarget(
            visibleItems = listOf(
                VisibleListItemSnapshot(entryIndex = 1, offset = -160, size = 200),
                VisibleListItemSnapshot(entryIndex = 2, offset = 40, size = 120),
                VisibleListItemSnapshot(entryIndex = 3, offset = 160, size = 180),
            ),
            firstVisibleItemIndex = 1,
            entries = entries,
        )
        assertEquals(NovelTtsStartTarget(chapterId = 10L, blockIndex = 2, renderEntryIndex = 3), skippedToNext)

        // Long paragraph only 30% scrolled off -> keeps block 0
        val keptCurrent = NovelTtsChunkPlanner.resolveVisibleReadingTarget(
            visibleItems = listOf(
                VisibleListItemSnapshot(entryIndex = 1, offset = -60, size = 200),
                VisibleListItemSnapshot(entryIndex = 2, offset = 140, size = 120),
            ),
            firstVisibleItemIndex = 1,
            entries = entries,
        )
        assertEquals(NovelTtsStartTarget(chapterId = 10L, blockIndex = 0, renderEntryIndex = 1), keptCurrent)

        // Next chapter header at top -> starts at chapter 11 block 0
        val nextHeader = NovelTtsChunkPlanner.resolveVisibleReadingTarget(
            visibleItems = listOf(
                VisibleListItemSnapshot(entryIndex = 4, offset = 10, size = 90),
                VisibleListItemSnapshot(entryIndex = 5, offset = 100, size = 180),
            ),
            firstVisibleItemIndex = 4,
            entries = entries,
        )
        assertEquals(NovelTtsStartTarget(chapterId = 11L, blockIndex = 0, renderEntryIndex = 5), nextHeader)
    }

    @Test
    fun `shouldResumePausedSession resumes only when user has not scrolled away or changed mode`() {
        val paused = PausedTtsResumeKey(
            chapterId = 42L,
            isTranslated = false,
            anchorBlockIndex = 12,
            chunkStartBlockIndex = 12,
            chunkEndBlockIndex = 14,
        )

        assertTrue(
            NovelTtsChunkPlanner.shouldResumePausedSession(
                pausedKey = paused,
                currentChapterId = 42L,
                currentBlockIndex = 12,
                currentIsTranslated = false,
            ),
        )
        assertTrue(
            NovelTtsChunkPlanner.shouldResumePausedSession(
                pausedKey = paused,
                currentChapterId = 42L,
                currentBlockIndex = 13,
                currentIsTranslated = false,
            ),
        )
        // User scrolled ahead silently -> start from new spot instead of jumping back
        assertFalse(
            NovelTtsChunkPlanner.shouldResumePausedSession(
                pausedKey = paused,
                currentChapterId = 42L,
                currentBlockIndex = 28,
                currentIsTranslated = false,
            ),
        )
        // User scrolled backward -> start from new spot
        assertFalse(
            NovelTtsChunkPlanner.shouldResumePausedSession(
                pausedKey = paused,
                currentChapterId = 42L,
                currentBlockIndex = 4,
                currentIsTranslated = false,
            ),
        )
        // Toggled translation or changed chapter -> rebuild chunks
        assertFalse(
            NovelTtsChunkPlanner.shouldResumePausedSession(
                pausedKey = paused,
                currentChapterId = 42L,
                currentBlockIndex = 12,
                currentIsTranslated = true,
            ),
        )
        assertFalse(
            NovelTtsChunkPlanner.shouldResumePausedSession(
                pausedKey = paused,
                currentChapterId = 43L,
                currentBlockIndex = 12,
                currentIsTranslated = false,
            ),
        )
    }
}
