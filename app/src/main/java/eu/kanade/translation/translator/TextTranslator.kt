package eu.kanade.translation.translator

import eu.kanade.translation.model.PageTranslation
import eu.kanade.translation.recognizer.TextRecognizerLanguage
import eu.kanade.translation.TranslationRequestOrigin
import tachiyomi.core.common.preference.Preference
import tachiyomi.domain.translation.TranslationLlmProvider
import tachiyomi.domain.translation.TranslationPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.Closeable

interface TextTranslator : Closeable {
    val fromLang: TextRecognizerLanguage
    val toLang: TextTranslatorLanguage
    suspend fun translate(
        pages: MutableMap<String, PageTranslation>,
        context: ComicTranslationContext = ComicTranslationContext.EMPTY,
    )
}

data class ComicTranslationContext(
    val mangaTitle: String,
    val chapterName: String,
    val onProgress: ((completedPages: Int, totalPages: Int, completedBatches: Int, totalBatches: Int) -> Unit)? = null,
) {
    companion object {
        val EMPTY = ComicTranslationContext(mangaTitle = "", chapterName = "")
    }
}

enum class TextTranslators(
    val label: String,
    val llmProvider: TranslationLlmProvider? = null,
) {
    MLKIT("MlKit (On Device)"),
    GOOGLE("Google Translate"),
    GEMINI("Gemini AI [API KEY]", TranslationLlmProvider.GEMINI),
    GROQ("Groq [API KEY]", TranslationLlmProvider.GROQ),
    DEEPL("DeepL [API KEY]");

    fun build(
        pref: TranslationPreferences = Injekt.get(),
        fromLang: TextRecognizerLanguage = TextRecognizerLanguage.fromPref(pref.translateFromLanguage()),
        toLang: TextTranslatorLanguage = TextTranslatorLanguage.fromPref(pref.translateToLanguage()),
        origin: TranslationRequestOrigin = TranslationRequestOrigin.USER_ACTION,
    ): TextTranslator {
        val strictOffline = pref.translationStrictOfflineMode().get()
        val consentGranted = pref.onlineTranslationConsentGranted().get()
        val effectiveEngine = when {
            strictOffline && this != MLKIT -> MLKIT
            origin == TranslationRequestOrigin.DOWNLOAD_COMPLETION &&
                !consentGranted &&
                this != MLKIT &&
                toLang in TextTranslatorLanguage.mlkitSupportedLanguages() -> MLKIT
            origin == TranslationRequestOrigin.DOWNLOAD_COMPLETION && !consentGranted && this != MLKIT ->
                throw IllegalStateException(
                    "A tradução automática está sem autorização para enviar texto a serviços online e o ML Kit não oferece esse idioma.",
                )
            else -> this
        }
        val localEngineWasForced = effectiveEngine == MLKIT && this != MLKIT
        if (localEngineWasForced && toLang !in TextTranslatorLanguage.mlkitSupportedLanguages()) {
            throw IllegalStateException(
                "A tradução automática não tem autorização para usar serviços online e o idioma de destino não está disponível no ML Kit.",
            )
        }
        val delegate = effectiveEngine.buildRaw(pref, fromLang, toLang)
        val fallback = TranslationFallbackEngine
            .fromValue(pref.translationFallbackEngine().get())
            .resolve(
                primary = effectiveEngine,
                mlKitTargetSupported = toLang in TextTranslatorLanguage.mlkitSupportedLanguages(),
            )
            ?.takeUnless {
                strictOffline && it != MLKIT ||
                    origin == TranslationRequestOrigin.DOWNLOAD_COMPLETION && !consentGranted && it != MLKIT
            }
        return ReliableTextTranslator(
            delegate = delegate,
            retryFactory = { effectiveEngine.buildRaw(pref, fromLang, toLang) },
            fallbackFactory = fallback?.let { engine ->
                { engine.buildRaw(pref, fromLang, toLang) }
            },
        )
    }

    private fun buildRaw(
        pref: TranslationPreferences,
        fromLang: TextRecognizerLanguage,
        toLang: TextTranslatorLanguage,
    ): TextTranslator {
        val maxOutputTokens = pref.translationEngineMaxOutputTokens().get().toIntOrNull() ?: 8914
        val temperature = pref.translationEngineTemperature().get().toFloatOrNull()
            ?.coerceIn(0f, 0.5f)
            ?: 0.3f
        llmProvider?.let(pref::migrateLegacyLlmSettings)
        val modelName = llmProvider?.let { pref.llmModel(it).get() }.orEmpty()
        val apiKey = llmProvider?.let { pref.llmApiKey(it).get() }.orEmpty()
        return when (this) {
            MLKIT -> MLKitTranslator(fromLang, toLang)
            GOOGLE -> GoogleTranslator(fromLang, toLang)
            GEMINI -> GeminiTranslator(fromLang, toLang, apiKey, modelName, maxOutputTokens, temperature)
            GROQ -> GroqTranslator(fromLang, toLang, apiKey, modelName, maxOutputTokens, temperature)
            DEEPL -> DeepLTranslator(fromLang, toLang, pref.deepLApiKey().get())
        }
    }

    companion object {
        fun fromPref(pref: Preference<Int>): TextTranslators {
            val translator = entries.getOrNull(pref.get())
            if (translator == null) {
                pref.set(0)
                return MLKIT
            }
            return translator
        }
    }
}

