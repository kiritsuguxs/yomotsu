package eu.kanade.tachiyomi.extension.novel.download

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class NovelQueueStoreTest {

    @TempDir
    lateinit var tempDir: File

    @Test
    fun `legacy migration is idempotent and preserves existing items`() {
        val file = File(tempDir, "novel_queue.json")
        val store = NovelQueueStore(file)

        val migratedFirst = store.migrateLegacyIfNeeded(
            paused = true,
            entries = listOf(101L to 1L, 102L to 2L),
        )
        assertTrue(migratedFirst)
        assertTrue(store.load().pausedAll)
        assertEquals(2, store.load().pending.size)

        val migratedSecond = store.migrateLegacyIfNeeded(
            paused = false,
            entries = listOf(103L to 3L),
        )
        assertFalse(migratedSecond)
        assertEquals(listOf(101L, 102L), store.load().pending.map { it.chapterId })
    }

    @Test
    fun `failure removes from pending and persists across reload until retried or cancelled`() {
        val file = File(tempDir, "novel_queue.json")
        val store = NovelQueueStore(file)
        store.enqueue(mangaId = 10L, chapterIds = listOf(1L, 2L))

        store.markFailure(chapterId = 1L, mangaId = 10L, failedStep = "download", reason = "timeout")

        val reloaded = NovelQueueStore(file)
        val snap = reloaded.load()
        assertEquals(listOf(2L), snap.pending.map { it.chapterId })
        assertEquals(1, snap.failures.size)
        assertEquals("download", snap.failures.single().failedStep)
        assertEquals("timeout", snap.failures.single().reason)

        val retried = reloaded.retryFailures(listOf(1L))
        assertEquals(listOf(1L), retried.map { it.chapterId })
        assertTrue(reloaded.load().failures.isEmpty())
        assertEquals(setOf(1L, 2L), reloaded.load().pending.map { it.chapterId }.toSet())

        reloaded.cancel(1L)
        assertEquals(listOf(2L), reloaded.load().pending.map { it.chapterId })
    }

    @Test
    fun `per work pause does not affect other works`() {
        val file = File(tempDir, "novel_queue.json")
        val store = NovelQueueStore(file)
        store.enqueue(mangaId = 10L, chapterIds = listOf(1L))
        store.enqueue(mangaId = 20L, chapterIds = listOf(2L))

        store.setMangaPaused(10L, true)
        assertTrue(store.isWorkPaused(10L))
        assertFalse(store.isWorkPaused(20L))

        store.setMangaPaused(10L, false)
        assertFalse(store.isWorkPaused(10L))
        assertFalse(store.isWorkPaused(20L))
    }

    @Test
    fun `cancelManga removes pending failures and pause flag for that work only`() {
        val file = File(tempDir, "novel_queue.json")
        val store = NovelQueueStore(file)
        store.enqueue(mangaId = 10L, chapterIds = listOf(1L, 2L))
        store.enqueue(mangaId = 20L, chapterIds = listOf(3L))
        store.markFailure(chapterId = 2L, mangaId = 10L, failedStep = "download", reason = "io")
        store.setMangaPaused(10L, true)

        val removed = store.cancelManga(10L)
        assertEquals(setOf(1L, 2L), removed)
        val snap = store.load()
        assertEquals(listOf(3L), snap.pending.map { it.chapterId })
        assertTrue(snap.failures.isEmpty())
        assertFalse(10L in snap.pausedMangaIds)
    }
}
