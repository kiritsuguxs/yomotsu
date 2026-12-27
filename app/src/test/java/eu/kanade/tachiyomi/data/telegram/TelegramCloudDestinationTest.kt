package eu.kanade.tachiyomi.data.telegram

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import tachiyomi.core.common.preference.InMemoryPreferenceStore
import tachiyomi.domain.telegram.TelegramPreferences

class TelegramCloudDestinationTest {

    private fun prefs(): TelegramPreferences {
        return TelegramPreferences(InMemoryPreferenceStore()).apply {
            chatId.set("-100999")
        }
    }

    @Test
    fun `homonymous works with distinct IDs stay isolated on upsert, resolve, and clear`() {
        val p = prefs()
        TelegramCloudDestination.upsertWorkDestination(
            p,
            TelegramWorkDestination(mangaId = 10L, sourceId = 1L, mangaTitle = "Eclipse", chatId = "-1001", topicId = 101L, topicTitle = "Eclipse A"),
        )
        TelegramCloudDestination.upsertWorkDestination(
            p,
            TelegramWorkDestination(mangaId = 20L, sourceId = 2L, mangaTitle = "Eclipse", chatId = "-1002", topicId = 202L, topicTitle = "Eclipse B"),
        )

        assertEquals(101L, TelegramCloudDestination.resolveDestination(p, mangaId = 10L, mangaTitle = "Eclipse", sourceId = 1L)?.topicId)
        assertEquals(202L, TelegramCloudDestination.resolveDestination(p, mangaId = 20L, mangaTitle = "Eclipse", sourceId = 2L)?.topicId)

        // Third homonymous work with no override must fall back to global chat, not borrow #101 or #202
        val unresolved = TelegramCloudDestination.resolveDestination(p, mangaId = 30L, mangaTitle = "Eclipse", sourceId = 3L)
        assertEquals(-100999L, unresolved?.chatId)
        assertNull(unresolved?.topicId)

        // Updating ID 10 keeps ID 20 intact
        TelegramCloudDestination.upsertWorkDestination(
            p,
            TelegramWorkDestination(mangaId = 10L, sourceId = 1L, mangaTitle = "Eclipse", chatId = "-1001", topicId = 109L, topicTitle = "Eclipse A2"),
        )
        assertEquals(109L, TelegramCloudDestination.findWorkDestination(p, mangaId = 10L, mangaTitle = "Eclipse")?.topicId)
        assertEquals(202L, TelegramCloudDestination.findWorkDestination(p, mangaId = 20L, mangaTitle = "Eclipse")?.topicId)

        // Title-only lookup with conflicting homonymous entries returns null and exposes conflicts
        assertNull(TelegramCloudDestination.findWorkDestination(p, mangaId = 0L, mangaTitle = "Eclipse"))
        assertEquals(2, TelegramCloudDestination.findConflictingWorkDestinations(p, "Eclipse").size)
        assertEquals(1, TelegramCloudDestination.findConflictingWorkDestinations(p, "Eclipse", excludeMangaId = 10L).size)

        // Clearing ID 10 keeps ID 20 intact
        TelegramCloudDestination.clearWorkDestination(p, mangaId = 10L, mangaTitle = "Eclipse")
        assertNull(TelegramCloudDestination.findWorkDestination(p, mangaId = 10L, mangaTitle = "Eclipse"))
        assertEquals(202L, TelegramCloudDestination.findWorkDestination(p, mangaId = 20L, mangaTitle = "Eclipse")?.topicId)
    }

    @Test
    fun `unambiguous legacy title-only destination resolves and migrates cleanly`() {
        val p = prefs()
        TelegramCloudDestination.upsertWorkDestination(
            p,
            TelegramWorkDestination(mangaId = 0L, mangaTitle = "Solo Legend", chatId = "-1005", topicId = 55L),
        )

        assertEquals(55L, TelegramCloudDestination.findWorkDestination(p, mangaId = 40L, mangaTitle = "Solo Legend")?.topicId)

        TelegramCloudDestination.upsertWorkDestination(
            p,
            TelegramWorkDestination(mangaId = 40L, sourceId = 9L, mangaTitle = "Solo Legend", chatId = "-1005", topicId = 56L),
        )
        val stored = TelegramCloudDestination.loadWorkDestinations(p)
        assertEquals(1, stored.size)
        assertEquals(40L, stored.single().mangaId)
        assertEquals(56L, stored.single().topicId)
    }
}
