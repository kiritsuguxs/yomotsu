package eu.kanade.translation

import tachiyomi.domain.translation.TranslationPreferences

enum class AutoTranslateDecisionReason {
    USER_REQUESTED,
    SAME_LANGUAGE_SKIPPED,
    MANGA_RULE_NEVER,
    SOURCE_RULE_NEVER,
    GLOBAL_DISABLED,
    SOURCE_LANGUAGE_FILTERED,
    WAITING_FOR_WIFI,
    WAITING_FOR_CHARGING,
    ALLOWED_BY_MANGA_RULE,
    ALLOWED_BY_SOURCE_RULE,
    ALLOWED_BY_GLOBAL_POLICY,
}

data class AutoTranslateDecision(
    val shouldTranslate: Boolean,
    val reason: AutoTranslateDecisionReason,
    val normalizedSourceLang: String,
    val normalizedTargetLang: String,
)

/**
 * Policy governing automatic chapter translation after downloads finish, reconciling
 * source/target language normalization (never auto-translating when equal), per-manga and
 * per-source overrides and the global toggle.
 */
object AutoTranslateDownloadPolicy {

    const val RULE_GLOBAL = 0
    const val RULE_ALWAYS = 1
    const val RULE_NEVER = 2

    fun normalizeLanguageCode(raw: String?): String {
        val clean = raw?.trim().orEmpty().lowercase().replace('_', '-')
        if (clean.isEmpty() || clean == "all" || clean == "multi" || clean == "other") return ""
        return when {
            clean == "portuguese" || clean.startsWith("pt") -> "pt"
            clean == "english" || clean.startsWith("en") -> "en"
            clean == "japanese" || clean.startsWith("ja") || clean == "jp" -> "ja"
            clean == "korean" || clean.startsWith("ko") || clean == "kr" -> "ko"
            clean == "chinese" || clean.startsWith("zh") -> "zh"
            clean == "spanish" || clean.startsWith("es") -> "es"
            clean == "french" || clean.startsWith("fr") -> "fr"
            clean == "german" || clean.startsWith("de") -> "de"
            clean == "italian" || clean.startsWith("it") -> "it"
            clean == "russian" || clean.startsWith("ru") -> "ru"
            clean == "indonesian" || clean.startsWith("id") -> "id"
            clean == "vietnamese" || clean.startsWith("vi") -> "vi"
            clean == "thai" || clean.startsWith("th") -> "th"
            else -> clean.substringBefore('-')
        }
    }

    fun isSameLanguage(sourceLang: String?, targetLang: String?): Boolean {
        val src = normalizeLanguageCode(sourceLang)
        val dst = normalizeLanguageCode(targetLang)
        return src.isNotEmpty() && dst.isNotEmpty() && src == dst
    }

    fun evaluate(
        origin: TranslationRequestOrigin,
        sourceLangRaw: String?,
        targetLangRaw: String?,
        globalEnabled: Boolean,
        allowedSourceLanguages: Set<String>,
        perSourceRule: Int,
        perMangaRule: Int,
    ): AutoTranslateDecision {
        val normSrc = normalizeLanguageCode(sourceLangRaw)
        val normDst = normalizeLanguageCode(targetLangRaw)

        if (origin == TranslationRequestOrigin.USER_ACTION) {
            return AutoTranslateDecision(true, AutoTranslateDecisionReason.USER_REQUESTED, normSrc, normDst)
        }

        // Never auto-translate chapters already in the reader's configured target language.
        if (normSrc.isNotEmpty() && normDst.isNotEmpty() && normSrc == normDst) {
            return AutoTranslateDecision(false, AutoTranslateDecisionReason.SAME_LANGUAGE_SKIPPED, normSrc, normDst)
        }

        if (perMangaRule == RULE_NEVER) {
            return AutoTranslateDecision(false, AutoTranslateDecisionReason.MANGA_RULE_NEVER, normSrc, normDst)
        }
        val allowReason: AutoTranslateDecisionReason? = when {
            perMangaRule == RULE_ALWAYS ->
                AutoTranslateDecisionReason.ALLOWED_BY_MANGA_RULE
            perSourceRule == RULE_NEVER ->
                return AutoTranslateDecision(false, AutoTranslateDecisionReason.SOURCE_RULE_NEVER, normSrc, normDst)
            perSourceRule == RULE_ALWAYS ->
                AutoTranslateDecisionReason.ALLOWED_BY_SOURCE_RULE
            !globalEnabled ->
                return AutoTranslateDecision(false, AutoTranslateDecisionReason.GLOBAL_DISABLED, normSrc, normDst)
            else -> {
                val normalizedAllowed = allowedSourceLanguages.map(::normalizeLanguageCode).filter { it.isNotEmpty() }.toSet()
                val matchesLang = normalizedAllowed.isEmpty() || normSrc.isEmpty() || normSrc in normalizedAllowed
                if (!matchesLang) {
                    return AutoTranslateDecision(
                        false,
                        AutoTranslateDecisionReason.SOURCE_LANGUAGE_FILTERED,
                        normSrc,
                        normDst,
                    )
                }
                AutoTranslateDecisionReason.ALLOWED_BY_GLOBAL_POLICY
            }
        }

        return AutoTranslateDecision(true, allowReason!!, normSrc, normDst)
    }

    fun evaluateForDevice(
        preferences: TranslationPreferences,
        origin: TranslationRequestOrigin,
        sourceLangRaw: String?,
        sourceId: Long,
        mangaId: Long,
    ): AutoTranslateDecision {
        return evaluate(
            origin = origin,
            sourceLangRaw = sourceLangRaw,
            targetLangRaw = preferences.translateToLanguage().get(),
            globalEnabled = preferences.autoTranslateAfterDownload().get(),
            allowedSourceLanguages = preferences.autoTranslateSourceLanguages().get(),
            perSourceRule = preferences.autoTranslateSourceRule(sourceId).get(),
            perMangaRule = preferences.autoTranslateMangaRule(mangaId).get(),
        )
    }
}
