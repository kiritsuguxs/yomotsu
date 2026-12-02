package eu.kanade.tachiyomi.data.telegram

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TelegramChapterIdentityTest {
    @Test
    fun `chapter one never restores chapter ten or a decimal chapter`() {
        for (chapter in listOf("Capítulo 10", "Capítulo 1.5")) {
            val caption = "#YomotsuNovel\n\n📖 Obra: Example\n📄 Capítulo: $chapter"
            assertFalse(TelegramChapterIdentity.matches(caption, "chapter.txt", "Example", "Capítulo 1", true))
        }
        assertTrue(TelegramChapterIdentity.matches("#YomotsuNovel\n📖 Obra: Example\n📄 Capítulo: Capítulo 1", "chapter.txt", "Example", "Capítulo 1", true))
    }

    @Test
    fun `legacy leading zero chapter numbers remain compatible without prefix matches`() {
        val caption = "#YomotsuNovel\n📖 Obra: Example\n📄 Capítulo: Capítulo 001"
        assertTrue(TelegramChapterIdentity.matches(caption, "chapter.txt", "Example", "Capítulo 1", true))
        assertFalse(TelegramChapterIdentity.matches(caption, "chapter.txt", "Example", "Capítulo 10", true))
        assertFalse(TelegramChapterIdentity.matches(caption, "chapter.txt", "Example", "Capítulo 1.5", true))
    }

    @Test
    fun `same title does not cross between manga and novel`() {
        val caption = "#Yomotsu\n📖 Obra: Example\n📄 Capítulo: Capítulo 1"
        assertTrue(TelegramChapterIdentity.matches(caption, "chapter.cbz", "Example", "Capítulo 1", false))
        assertFalse(TelegramChapterIdentity.matches(caption, "chapter.cbz", "Example", "Capítulo 1", true))
        assertFalse(CloudManga("Example").matches("Example", isNovel = true))
        assertTrue(CloudManga("Example", isNovel = true).matches("EXAMPLE", isNovel = true))
    }

    @Test
    fun `title and chapter mentioned in synopsis are not an identity match`() {
        val caption = "#YomotsuNovel\n📖 Obra: Other Example\n📄 Capítulo: Capítulo 10\n📝 Sinopse: Example Capítulo 1"
        assertFalse(TelegramChapterIdentity.matches(caption, "chapter.txt", "Example", "Capítulo 1", true))
    }

    @Test
    fun `legacy caption and filename require exact values`() {
        assertTrue(TelegramChapterIdentity.matches("#YomotsuNovel\nExample\nCapítulo 1", "chapter.txt", "Example", "Capítulo 1", true))
        assertTrue(TelegramChapterIdentity.matches("", "Example - Capítulo 1.cbz", "Example", "Capítulo 1", false))
        assertFalse(TelegramChapterIdentity.matches("", "Example - Capítulo 10.cbz", "Example", "Capítulo 1", false))
    }
}
