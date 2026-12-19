package eu.kanade.tachiyomi.data.telegram

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class TelegramCloudDeletionTest {

    @Test
    fun `only interrupted packaging is safe to resume automatically`() {
        assertEquals("PENDING", restoredUploadStatus("PACKAGING"))
        assertEquals("FAILED", restoredUploadStatus("UPLOADING"))
        assertEquals("FAILED", restoredUploadStatus("VERIFYING"))
        assertEquals("COMPLETED", restoredUploadStatus("COMPLETED"))
        assertEquals("CANCELLED", restoredUploadStatus("CANCELLED"))
    }

    @Test
    fun `pending upload identity includes chat and message ids`() {
        assertNotEquals(PendingUploadKey(chatId = 10L, messageId = 20L), PendingUploadKey(chatId = 11L, messageId = 20L))
    }

    @Test
    fun `deletion groups chapters by their stored chat`() {
        val batches = buildTelegramDeletionBatches(
            chapters = listOf(
                chapter(messageId = 2_000_001L, chatId = -100L),
                chapter(messageId = 2_000_002L, chatId = 25L),
                chapter(messageId = 2_000_003L, chatId = -100L),
            ),
            fallbackChatId = 99L,
        )

        assertEquals(
            listOf(
                TelegramDeletionBatch(chatId = -100L, messageIds = listOf(2_000_001L, 2_000_003L)),
                TelegramDeletionBatch(chatId = 25L, messageIds = listOf(2_000_002L)),
            ),
            batches,
        )
    }

    @Test
    fun `legacy chapter uses configured destination when chat is absent`() {
        val batches = buildTelegramDeletionBatches(
            chapters = listOf(chapter(messageId = 2_000_001L, chatId = 0L)),
            fallbackChatId = -200L,
        )

        assertEquals(listOf(TelegramDeletionBatch(-200L, listOf(2_000_001L))), batches)
    }

    @Test
    fun `deletion is blocked when a stored message has no known chat`() {
        val batches = buildTelegramDeletionBatches(
            chapters = listOf(chapter(messageId = 2_000_001L, chatId = 0L)),
            fallbackChatId = 0L,
        )

        assertNull(batches)
    }

    private fun chapter(messageId: Long, chatId: Long) = CloudChapter(
        name = "Chapter 1",
        messageId = messageId,
        fileId = 0,
        remoteFileId = "",
        chatId = chatId,
    )
}
