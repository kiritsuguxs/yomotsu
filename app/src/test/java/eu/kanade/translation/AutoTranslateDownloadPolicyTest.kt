package eu.kanade.translation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AutoTranslateDownloadPolicyTest {

    @Test
    fun `user action always translates even when source and target match`() {
        val decision = AutoTranslateDownloadPolicy.evaluate(
            origin = TranslationRequestOrigin.USER_ACTION,
            sourceLangRaw = "pt-BR",
            targetLangRaw = "PORTUGUESE",
            globalEnabled = false,
            allowedSourceLanguages = emptySet(),
            perSourceRule = AutoTranslateDownloadPolicy.RULE_NEVER,
            perMangaRule = AutoTranslateDownloadPolicy.RULE_NEVER,
        )
        assertTrue(decision.shouldTranslate)
        assertEquals(AutoTranslateDecisionReason.USER_REQUESTED, decision.reason)
    }

    @Test
    fun `same language beats manga RULE_ALWAYS`() {
        val decision = AutoTranslateDownloadPolicy.evaluate(
            origin = TranslationRequestOrigin.DOWNLOAD_COMPLETION,
            sourceLangRaw = "pt-BR",
            targetLangRaw = "PORTUGUESE",
            globalEnabled = true,
            allowedSourceLanguages = setOf("pt", "en"),
            perSourceRule = AutoTranslateDownloadPolicy.RULE_ALWAYS,
            perMangaRule = AutoTranslateDownloadPolicy.RULE_ALWAYS,
        )
        assertFalse(decision.shouldTranslate)
        assertEquals(AutoTranslateDecisionReason.SAME_LANGUAGE_SKIPPED, decision.reason)
    }

    @Test
    fun `precedence follows manga over source over global`() {
        val mangaNever = AutoTranslateDownloadPolicy.evaluate(
            origin = TranslationRequestOrigin.DOWNLOAD_COMPLETION,
            sourceLangRaw = "en",
            targetLangRaw = "PORTUGUESE",
            globalEnabled = true,
            allowedSourceLanguages = setOf("en"),
            perSourceRule = AutoTranslateDownloadPolicy.RULE_ALWAYS,
            perMangaRule = AutoTranslateDownloadPolicy.RULE_NEVER,
        )
        assertFalse(mangaNever.shouldTranslate)
        assertEquals(AutoTranslateDecisionReason.MANGA_RULE_NEVER, mangaNever.reason)

        val mangaAlways = AutoTranslateDownloadPolicy.evaluate(
            origin = TranslationRequestOrigin.DOWNLOAD_COMPLETION,
            sourceLangRaw = "ja",
            targetLangRaw = "PORTUGUESE",
            globalEnabled = false,
            allowedSourceLanguages = setOf("en"),
            perSourceRule = AutoTranslateDownloadPolicy.RULE_NEVER,
            perMangaRule = AutoTranslateDownloadPolicy.RULE_ALWAYS,
        )
        assertTrue(mangaAlways.shouldTranslate)
        assertEquals(AutoTranslateDecisionReason.ALLOWED_BY_MANGA_RULE, mangaAlways.reason)

        val sourceNever = AutoTranslateDownloadPolicy.evaluate(
            origin = TranslationRequestOrigin.DOWNLOAD_COMPLETION,
            sourceLangRaw = "en",
            targetLangRaw = "PORTUGUESE",
            globalEnabled = true,
            allowedSourceLanguages = setOf("en"),
            perSourceRule = AutoTranslateDownloadPolicy.RULE_NEVER,
            perMangaRule = AutoTranslateDownloadPolicy.RULE_GLOBAL,
        )
        assertFalse(sourceNever.shouldTranslate)
        assertEquals(AutoTranslateDecisionReason.SOURCE_RULE_NEVER, sourceNever.reason)

        val sourceAlways = AutoTranslateDownloadPolicy.evaluate(
            origin = TranslationRequestOrigin.DOWNLOAD_COMPLETION,
            sourceLangRaw = "ko",
            targetLangRaw = "PORTUGUESE",
            globalEnabled = false,
            allowedSourceLanguages = setOf("en"),
            perSourceRule = AutoTranslateDownloadPolicy.RULE_ALWAYS,
            perMangaRule = AutoTranslateDownloadPolicy.RULE_GLOBAL,
        )
        assertTrue(sourceAlways.shouldTranslate)
        assertEquals(AutoTranslateDecisionReason.ALLOWED_BY_SOURCE_RULE, sourceAlways.reason)
    }

    @Test
    fun `global policy filters disallowed source languages`() {
        val filtered = AutoTranslateDownloadPolicy.evaluate(
            origin = TranslationRequestOrigin.DOWNLOAD_COMPLETION,
            sourceLangRaw = "fr",
            targetLangRaw = "PORTUGUESE",
            globalEnabled = true,
            allowedSourceLanguages = setOf("en", "ja"),
            perSourceRule = AutoTranslateDownloadPolicy.RULE_GLOBAL,
            perMangaRule = AutoTranslateDownloadPolicy.RULE_GLOBAL,
        )
        assertFalse(filtered.shouldTranslate)
        assertEquals(AutoTranslateDecisionReason.SOURCE_LANGUAGE_FILTERED, filtered.reason)
    }
}
