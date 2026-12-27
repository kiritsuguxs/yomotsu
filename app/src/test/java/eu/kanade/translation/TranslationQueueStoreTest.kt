package eu.kanade.translation

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class TranslationQueueStoreTest {

    @TempDir
    lateinit var tempDir: File

    private fun job(
        chapterId: Long = 1L,
        state: PersistedTranslationState = PersistedTranslationState.PENDING,
    ) = PersistedTranslationJob(
        chapterId = chapterId,
        mangaId = 10L,
        mangaTitle = "Test Manga",
        chapterName = "Ch $chapterId",
        scanlator = null,
        sourceId = 100L,
        fromLangName = "ENGLISH",
        toLangName = "PORTUGUESE",
        state = state,
    )

    @Test
    fun `decodes legacy JSON missing export and telegram fields`() {
        val file = File(tempDir, "translation_queue.json")
        file.writeText(
            """[{"chapterId":42,"mangaId":10,"mangaTitle":"Legacy","chapterName":"Ch 1","scanlator":null,"sourceId":9,"fromLangName":"ENGLISH","toLangName":"PORTUGUESE","state":"COMPLETED"}]""",
        )

        val loaded = TranslationQueueStore(file).loadAll().single()
        assertEquals(42L, loaded.chapterId)
        assertEquals(PersistedTranslationState.COMPLETED, loaded.state)
        assertFalse(loaded.cbzExported)
        assertFalse(loaded.cbzExportFailed)
        assertNull(loaded.cbzExportError)
        assertFalse(loaded.telegramUploaded)
    }

    @Test
    fun `cbz export failure persists across COMPLETED update until cleared`() = runBlocking {
        val file = File(tempDir, "translation_queue.json")
        val store = TranslationQueueStore(file)
        store.upsert(job(chapterId = 7L, state = PersistedTranslationState.FINALIZING))

        store.updateExportStatus(
            chapterId = 7L,
            cbzExported = false,
            cbzExportFailed = true,
            cbzExportError = "Storage unavailable",
        )
        store.updateProgress(
            chapterId = 7L,
            state = PersistedTranslationState.COMPLETED,
            progressPercent = 100,
            errorMessage = null,
        )

        val reloaded = TranslationQueueStore(file).findJob(7L)!!
        assertEquals(PersistedTranslationState.COMPLETED, reloaded.state)
        assertTrue(reloaded.cbzExportFailed)
        assertEquals("Storage unavailable", reloaded.cbzExportError)

        store.updateExportStatus(
            chapterId = 7L,
            cbzExported = true,
            cbzExportFailed = false,
            clearCbzError = true,
            telegramUploaded = true,
        )
        val updated = store.jobsFlow.first().single()
        assertTrue(updated.cbzExported)
        assertFalse(updated.cbzExportFailed)
        assertNull(updated.cbzExportError)
        assertTrue(updated.telegramUploaded)
    }

    @Test
    fun `clearCompletedAndFailed removes finished jobs while keeping active and paused jobs`() {
        val file = File(tempDir, "translation_queue.json")
        val store = TranslationQueueStore(file)
        store.upsert(job(1L, PersistedTranslationState.PENDING))
        store.upsert(job(2L, PersistedTranslationState.PAUSED))
        store.upsert(job(3L, PersistedTranslationState.COMPLETED))
        store.upsert(job(4L, PersistedTranslationState.FAILED))
        store.upsert(job(5L, PersistedTranslationState.CANCELLED))

        store.clearCompletedAndFailed()
        assertEquals(setOf(1L, 2L), store.loadAll().map { it.chapterId }.toSet())
    }
}
