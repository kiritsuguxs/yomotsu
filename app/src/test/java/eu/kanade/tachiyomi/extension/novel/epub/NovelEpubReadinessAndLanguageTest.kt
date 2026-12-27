package eu.kanade.tachiyomi.extension.novel.epub

import eu.kanade.tachiyomi.extension.novel.translation.NovelTranslator
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class NovelEpubReadinessAndLanguageTest {

    @Test
    fun `resolveEpubLanguageTag maps translated and original languages accurately`() {
        assertEquals("en", NovelEpubExporter.resolveEpubLanguageTag(preferTranslated = true, targetLanguageCode = "en", sourceLang = "ja"))
        assertEquals("es", NovelEpubExporter.resolveEpubLanguageTag(preferTranslated = true, targetLanguageCode = "es", sourceLang = "en"))
        assertEquals("pt-BR", NovelEpubExporter.resolveEpubLanguageTag(preferTranslated = true, targetLanguageCode = "pt-BR", sourceLang = "en"))
        assertEquals("ja", NovelEpubExporter.resolveEpubLanguageTag(preferTranslated = false, targetLanguageCode = "pt", sourceLang = "ja"))
        assertEquals("en", NovelEpubExporter.resolveEpubLanguageTag(preferTranslated = false, targetLanguageCode = "pt", sourceLang = "en-US"))
        assertEquals("und", NovelEpubExporter.resolveEpubLanguageTag(preferTranslated = false, targetLanguageCode = "pt", sourceLang = "all"))
    }

    @Test
    fun `normalizeForFingerprint ignores IMG tokens and line ending differences`() {
        val withImg = "Hello world\r\n[[IMG:https://example.com/1.png]]\r\nSecond paragraph  "
        val withoutImg = "Hello world\n\nSecond paragraph"
        assertEquals(
            NovelTranslator.normalizeForFingerprint(withoutImg),
            NovelTranslator.normalizeForFingerprint(withImg),
        )
    }
}
