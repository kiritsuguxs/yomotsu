package eu.kanade.presentation.more.settings.screen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState as collectFlowAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.translation.data.TranslationFont
import eu.kanade.translation.recognizer.OcrEngineType
import eu.kanade.translation.recognizer.OcrModelManager
import eu.kanade.translation.recognizer.TextRecognizerLanguage
import eu.kanade.translation.translator.TextTranslatorLanguage
import eu.kanade.translation.translator.TextTranslators
import eu.kanade.translation.translator.TranslationFallbackEngine
import eu.kanade.translation.TranslationManager
import eu.kanade.translation.model.Translation
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toPersistentList
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import tachiyomi.core.common.preference.Preference as PreferenceData
import tachiyomi.domain.translation.TranslationLlmProvider
import tachiyomi.domain.translation.TranslationPreferences
import tachiyomi.i18n.at.ATMR
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

internal enum class TranslationEngineSetting {
    LLM_API_KEY,
    LLM_MODEL,
    DEEPL_API_KEY,
}

internal fun translationEngineSettings(engine: TextTranslators): List<TranslationEngineSetting> {
    return when (engine) {
        TextTranslators.GEMINI,
        TextTranslators.GROQ,
        -> listOf(
            TranslationEngineSetting.LLM_API_KEY,
            TranslationEngineSetting.LLM_MODEL,
        )
        TextTranslators.DEEPL -> listOf(TranslationEngineSetting.DEEPL_API_KEY)
        TextTranslators.MLKIT,
        TextTranslators.GOOGLE,
        TextTranslators.MEGA,
        -> emptyList()
    }
}

object SettingsTranslationScreen : SearchableSettings {
    @ReadOnlyComposable
    @Composable
    override fun getTitleRes() = ATMR.strings.pref_category_translations

    @Composable
    override fun getPreferences(): List<Preference> {
        val translationPreferences = remember { Injekt.get<TranslationPreferences>() }
        val translationManager = remember { Injekt.get<TranslationManager>() }
        val translationQueue by translationManager.queueState.collectFlowAsState(initial = emptyList())
        val persistedQueue by translationManager.persistedQueueFlow.collectFlowAsState(initial = emptyList())
        val navigator = cafe.adriel.voyager.navigator.LocalNavigator.currentOrThrow
        val context = LocalContext.current
        val modelPackRevision by OcrModelManager.modelPackChanges.collectFlowAsState(initial = 0L)
        val installedOptionalOcr = remember(context, modelPackRevision) {
            buildSet {
                if (OcrModelManager.isPaddleMediumInstalled(context)) add(OcrEngineType.PADDLE_MEDIUM)
                if (OcrModelManager.isBaberuInstalled(context)) add(OcrEngineType.BABERU)
            }
        }
        val hasAotInpaintModel = remember(context, modelPackRevision) {
            OcrModelManager.isAotInpaintInstalled(context)
        }
        val hasBubblePopModel = remember(context, modelPackRevision) {
            OcrModelManager.isBubblePopInstalled(context)
        }
        val selectedCleanupEngine by translationPreferences.textCleanupEngine().collectAsState()
        LaunchedEffect(selectedCleanupEngine, hasAotInpaintModel, hasBubblePopModel) {
            val selectedModeIsInstalled = when (selectedCleanupEngine) {
                TranslationPreferences.TEXT_CLEANUP_DEFAULT -> true
                TranslationPreferences.TEXT_CLEANUP_AOT -> hasAotInpaintModel
                TranslationPreferences.TEXT_CLEANUP_BUBBLE_POP_AOT -> hasAotInpaintModel && hasBubblePopModel
                else -> false
            }
            if (!selectedModeIsInstalled) {
                translationPreferences.textCleanupEngine().set(TranslationPreferences.TEXT_CLEANUP_DEFAULT)
            }
        }
        val selectedOcr by translationPreferences.ocrEngine().collectAsState()
        LaunchedEffect(selectedOcr, installedOptionalOcr) {
            val selectedType = OcrEngineType.fromPreferenceValue(selectedOcr)
            if (selectedType in setOf(OcrEngineType.PADDLE_MEDIUM, OcrEngineType.BABERU) &&
                selectedType !in installedOptionalOcr
            ) {
                translationPreferences.ocrEngine().set(OcrEngineType.ML_KIT.preferenceValue)
            }
        }
        var llmModelPickerTarget by remember {
            mutableStateOf<Pair<TranslationLlmProvider, PreferenceData<String>>?>(null)
        }

        llmModelPickerTarget?.let { (provider, targetPreference) ->
            val apiKey by translationPreferences.llmApiKey(provider).collectAsState()
            when (provider) {
                TranslationLlmProvider.GROQ -> GroqModelsDialog(
                    preference = targetPreference,
                    apiKey = apiKey,
                    onDismissRequest = { llmModelPickerTarget = null },
                )
                TranslationLlmProvider.GEMINI -> GeminiModelsDialog(
                    preference = targetPreference,
                    apiKey = apiKey,
                    onDismissRequest = { llmModelPickerTarget = null },
                )
            }
        }

        return listOf(
            Preference.PreferenceItem.SwitchPreference(
                preference = translationPreferences.translateSoundEffects(),
                title = stringResource(ATMR.strings.pref_translate_sound_effects),
                subtitle = stringResource(ATMR.strings.pref_translate_sound_effects_summary),
            ),
            Preference.PreferenceItem.ListPreference(
                preference = translationPreferences.translationFont(),
                title = stringResource(ATMR.strings.pref_reader_font),
                entries = TranslationFont.selectableEntries
                    .associate { it.preferenceValue to it.label }
                    .toImmutableMap(),
            ),
            getTranslationLangGroup(translationPreferences),
            getTranslatioEngineGroup(
                translationPreferences = translationPreferences,
                onLlmModelPicker = { provider, pref -> llmModelPickerTarget = provider to pref },
            ),
            getNovelTranslationGroup(
                translationPreferences = translationPreferences,
                onLlmModelPicker = { provider, pref -> llmModelPickerTarget = provider to pref },
            ),
            getAutoTranslationGroup(
                translationPreferences = translationPreferences,
                onOpenRules = { navigator.push(SettingsAutoTranslateRulesScreen) },
            ),
            getTranslatedCbzGroup(translationPreferences),
            getOcrEngineGroup(translationPreferences, installedOptionalOcr),
            getTextCleanupGroup(translationPreferences, hasAotInpaintModel, hasBubblePopModel),
            getTranslatioAdvancedGroup(
                translationPreferences = translationPreferences,
                translationQueue = translationQueue,
                persistedQueue = persistedQueue,
                onOpenQueue = { navigator.push(eu.kanade.tachiyomi.ui.translation.TranslationQueueScreen) },
            ),
        )
    }

    @Composable
    private fun getAutoTranslationGroup(
        translationPreferences: TranslationPreferences,
        onOpenRules: () -> Unit,
    ): Preference.PreferenceGroup {
        val sourceLanguages = linkedMapOf(
            "en" to stringResource(ATMR.strings.language_english),
            "ja" to stringResource(ATMR.strings.language_japanese),
            "ko" to stringResource(ATMR.strings.language_korean),
            "zh" to stringResource(ATMR.strings.language_chinese),
        )
        return Preference.PreferenceGroup(
            title = stringResource(ATMR.strings.pref_auto_translation_downloads),
            preferenceItems = persistentListOf(
                Preference.PreferenceItem.SwitchPreference(
                    preference = translationPreferences.autoTranslateAfterDownload(),
                    title = stringResource(ATMR.strings.pref_auto_translation_downloads),
                    subtitle = stringResource(ATMR.strings.pref_auto_translation_downloads_summary),
                ),
                Preference.PreferenceItem.MultiSelectListPreference(
                    preference = translationPreferences.autoTranslateSourceLanguages(),
                    entries = sourceLanguages.toImmutableMap(),
                    title = stringResource(ATMR.strings.pref_auto_translation_languages),
                    subtitle = "%s",
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = translationPreferences.autoTranslateMaxParallelPages(),
                    title = stringResource(ATMR.strings.pref_auto_translation_parallel),
                    entries = mapOf(
                        0 to stringResource(ATMR.strings.pref_ocr_order_auto),
                        1 to "1",
                        2 to "2",
                        3 to "3",
                        4 to "4",
                        6 to "6",
                        8 to "8",
                        10 to "10",
                    ).toImmutableMap(),
                ),
                Preference.PreferenceItem.TextPreference(
                    title = stringResource(ATMR.strings.auto_translate_rules_title),
                    subtitle = stringResource(ATMR.strings.auto_translate_rules_summary),
                    onClick = onOpenRules,
                ),
            ),
        )
    }

    @Composable
    private fun getTranslatedCbzGroup(
        translationPreferences: TranslationPreferences,
    ): Preference.PreferenceGroup = Preference.PreferenceGroup(
        title = stringResource(ATMR.strings.pref_translated_cbz),
        preferenceItems = persistentListOf(
            Preference.PreferenceItem.SwitchPreference(
                preference = translationPreferences.autoExportTranslatedCbz(),
                title = stringResource(ATMR.strings.pref_auto_export_translated_cbz),
                subtitle = stringResource(ATMR.strings.pref_auto_export_translated_cbz_summary),
            ),
        ),
    )

    @Composable
    private fun getNovelTranslationGroup(
        translationPreferences: TranslationPreferences,
        onLlmModelPicker: (TranslationLlmProvider, PreferenceData<String>) -> Unit,
    ): Preference.PreferenceGroup {
        val engines = TextTranslators.entries
        val novelEnginePref = translationPreferences.novelTranslationEngine()
        val selectedNovelEngineValue by novelEnginePref.collectAsState()
        val selectedNovelEngine = engines.getOrNull(selectedNovelEngineValue) ?: TextTranslators.GOOGLE
        val engineSettings = translationEngineSettings(selectedNovelEngine)
        val llmProvider = selectedNovelEngine.llmProvider
        androidx.compose.runtime.LaunchedEffect(llmProvider) {
            llmProvider?.let(translationPreferences::migrateLegacyLlmSettings)
        }

        val items = buildList<Preference.PreferenceItem<out Any, out Any>> {
            add(
                Preference.PreferenceItem.SwitchPreference(
                    preference = translationPreferences.autoTranslateNovels(),
                    title = stringResource(ATMR.strings.pref_auto_translate_novels),
                    subtitle = stringResource(ATMR.strings.pref_auto_translate_novels_summary),
                ),
            )
            add(
                Preference.PreferenceItem.ListPreference(
                    preference = novelEnginePref,
                    title = stringResource(ATMR.strings.pref_translator_engine),
                    entries = mapOf(
                        TextTranslators.GOOGLE.ordinal to getTranslatorLabel(TextTranslators.GOOGLE),
                        TextTranslators.GEMINI.ordinal to getTranslatorLabel(TextTranslators.GEMINI),
                        TextTranslators.GROQ.ordinal to getTranslatorLabel(TextTranslators.GROQ),
                        TextTranslators.DEEPL.ordinal to getTranslatorLabel(TextTranslators.DEEPL),
                    ).toImmutableMap(),
                ),
            )
            if (TranslationEngineSetting.LLM_API_KEY in engineSettings) {
                add(
                    Preference.PreferenceItem.EditTextPreference(
                        preference = translationPreferences.llmApiKey(requireNotNull(llmProvider)),
                        subtitle = stringResource(ATMR.strings.pref_sub_engine_api_key),
                        title = stringResource(ATMR.strings.pref_engine_api_key),
                    ),
                )
            }
            if (TranslationEngineSetting.LLM_MODEL in engineSettings) {
                val provider = requireNotNull(llmProvider)
                val modelPreference = translationPreferences.novelLlmModel(provider)
                val pickerLabel = getLlmModelsActionLabel(provider)
                add(
                    Preference.PreferenceItem.EditTextPreference(
                        preference = modelPreference,
                        title = "${stringResource(ATMR.strings.pref_engine_model)} (${stringResource(ATMR.strings.novels)})",
                        secondaryActionLabel = pickerLabel,
                        onSecondaryAction = { onLlmModelPicker(provider, modelPreference) },
                    ),
                )
            }
            if (TranslationEngineSetting.DEEPL_API_KEY in engineSettings) {
                add(
                    Preference.PreferenceItem.EditTextPreference(
                        preference = translationPreferences.deepLApiKey(),
                        subtitle = stringResource(ATMR.strings.pref_sub_deepl_api_key),
                        title = stringResource(ATMR.strings.pref_deepl_api_key),
                    ),
                )
            }
        }

        return Preference.PreferenceGroup(
            title = stringResource(ATMR.strings.novels),
            preferenceItems = items,
        )
    }

    @Composable
    private fun getOcrEngineGroup(
        translationPreferences: TranslationPreferences,
        installedOptionalOcr: Set<OcrEngineType>,
    ): Preference.PreferenceGroup {
        val navigator = LocalNavigator.currentOrThrow
        val selectedOcr by translationPreferences.ocrEngine().collectAsState()
        val selectedEngine = OcrEngineType.fromPreferenceValue(selectedOcr)
        LaunchedEffect(selectedEngine) {
            if (selectedEngine == OcrEngineType.GEMINI_VISION) {
                translationPreferences.migrateLegacyLlmSettings(TranslationLlmProvider.GEMINI)
            }
        }
        val items = buildList<Preference.PreferenceItem<out Any, out Any>> {
            add(
                Preference.PreferenceItem.ListPreference(
                    preference = translationPreferences.ocrEngine(),
                    title = stringResource(ATMR.strings.pref_ocr_engine),
                    entries = OcrEngineType.entries
                        .filter { it !in setOf(OcrEngineType.PADDLE_MEDIUM, OcrEngineType.BABERU) || it in installedOptionalOcr }
                        .associate { it.preferenceValue to getOcrEngineLabel(it) }
                        .toImmutableMap(),
                ),
            )
            if (selectedEngine == OcrEngineType.GEMINI_VISION) {
                add(
                    Preference.PreferenceItem.TextPreference(
                        title = stringResource(ATMR.strings.ocr_gemini_cloud_info_title),
                        subtitle = stringResource(ATMR.strings.ocr_gemini_cloud_info_summary),
                    ),
                )
                add(
                    Preference.PreferenceItem.EditTextPreference(
                        preference = translationPreferences.llmApiKey(TranslationLlmProvider.GEMINI),
                        title = stringResource(ATMR.strings.ocr_gemini_api_key),
                        subtitle = stringResource(ATMR.strings.ocr_gemini_api_key_summary),
                    ),
                )
            }
            add(
                Preference.PreferenceItem.SwitchPreference(
                    preference = translationPreferences.dbnetExperimental(),
                    title = stringResource(ATMR.strings.pref_ocr_dbnet),
                    subtitle = stringResource(ATMR.strings.pref_ocr_dbnet_summary),
                ),
            )
            add(
                Preference.PreferenceItem.ListPreference(
                    preference = translationPreferences.ocrReadingOrderMode(),
                    title = stringResource(ATMR.strings.pref_ocr_reading_order),
                    entries = mapOf(
                        0 to stringResource(ATMR.strings.pref_ocr_order_auto),
                        1 to stringResource(ATMR.strings.pref_ocr_order_rtl),
                        2 to stringResource(ATMR.strings.pref_ocr_order_ltr),
                    ).toImmutableMap(),
                ),
            )
            add(
                Preference.PreferenceItem.ListPreference(
                    preference = translationPreferences.ocrPerformanceProfile(),
                    title = stringResource(ATMR.strings.pref_ocr_performance_profile),
                    entries = mapOf(
                        0 to stringResource(ATMR.strings.pref_ocr_order_auto),
                        1 to stringResource(ATMR.strings.pref_ocr_profile_light),
                        2 to stringResource(ATMR.strings.pref_ocr_profile_quality),
                    ).toImmutableMap(),
                ),
            )
            add(
                Preference.PreferenceItem.TextPreference(
                    title = stringResource(ATMR.strings.ocr_models_title),
                    subtitle = stringResource(ATMR.strings.ocr_models_summary),
                    onClick = { navigator.push(SettingsOcrModelsScreen) },
                ),
            )
        }.toPersistentList()
        return Preference.PreferenceGroup(
            title = stringResource(ATMR.strings.pref_group_ocr),
            preferenceItems = items,
        )
    }

    @Composable
    private fun getTextCleanupGroup(
        translationPreferences: TranslationPreferences,
        hasAotInpaintModel: Boolean,
        hasBubblePopModel: Boolean,
    ): Preference.PreferenceGroup {
        val navigator = LocalNavigator.currentOrThrow
        val items = buildList<Preference.PreferenceItem<out Any, out Any>> {
            if (hasAotInpaintModel) {
                val entries = linkedMapOf(
                    TranslationPreferences.TEXT_CLEANUP_DEFAULT to stringResource(ATMR.strings.pref_text_cleanup_engine_default),
                    TranslationPreferences.TEXT_CLEANUP_AOT to stringResource(ATMR.strings.pref_text_cleanup_engine_aot),
                )
                if (hasBubblePopModel) {
                    entries[TranslationPreferences.TEXT_CLEANUP_BUBBLE_POP_AOT] =
                        stringResource(ATMR.strings.pref_text_cleanup_engine_bubble_pop)
                }
                add(
                    Preference.PreferenceItem.ListPreference(
                        preference = translationPreferences.textCleanupEngine(),
                        title = stringResource(ATMR.strings.pref_text_cleanup_engine),
                        subtitle = stringResource(ATMR.strings.pref_text_cleanup_engine_summary),
                        entries = entries.toImmutableMap(),
                    ),
                )
                add(
                    Preference.PreferenceItem.SwitchPreference(
                        preference = translationPreferences.hybridInpainting(),
                        title = stringResource(ATMR.strings.pref_translation_hybrid_inpainting),
                        subtitle = stringResource(ATMR.strings.pref_translation_hybrid_inpainting_summary),
                    ),
                )
            }
            add(
                Preference.PreferenceItem.TextPreference(
                    title = stringResource(ATMR.strings.text_cleanup_models_title),
                    subtitle = stringResource(ATMR.strings.text_cleanup_models_summary),
                    onClick = { navigator.push(SettingsTextCleanupModelsScreen) },
                ),
            )
        }.toPersistentList()
        return Preference.PreferenceGroup(
            title = stringResource(ATMR.strings.pref_group_text_cleanup),
            preferenceItems = items,
        )
    }

    @Composable
    private fun getTranslationLangGroup(
        translationPreferences: TranslationPreferences,
    ): Preference.PreferenceGroup {
        val fromLangs = TextRecognizerLanguage.entries
        val toLangs = TextTranslatorLanguage.entries
        return Preference.PreferenceGroup(
            title = stringResource(ATMR.strings.pref_group_setup),
            preferenceItems = persistentListOf(
                Preference.PreferenceItem.ListPreference(
                    preference = translationPreferences.translateFromLanguage(),
                    title = stringResource(ATMR.strings.pref_translate_from),
                    entries = fromLangs.associate { it.name to getSourceLanguageLabel(it) }.toImmutableMap(),
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = translationPreferences.translateToLanguage(),
                    title = stringResource(ATMR.strings.pref_translate_to),
                    entries = toLangs.associate { it.name to it.label }.toImmutableMap(),
                ),
            ),
        )
    }

    @Composable
    private fun getTranslatioEngineGroup(
        translationPreferences: TranslationPreferences,
        onLlmModelPicker: (TranslationLlmProvider, PreferenceData<String>) -> Unit,
    ): Preference.PreferenceGroup {
        val engines = TextTranslators.entries
        val enginePreference = translationPreferences.translationEngine()
        val selectedEngineValue by enginePreference.collectAsState()
        val selectedEngine = engines.getOrNull(selectedEngineValue) ?: TextTranslators.MLKIT
        val engineSettings = translationEngineSettings(selectedEngine)
        val llmProvider = selectedEngine.llmProvider
        androidx.compose.runtime.LaunchedEffect(llmProvider) {
            llmProvider?.let(translationPreferences::migrateLegacyLlmSettings)
        }
        val items = buildList<Preference.PreferenceItem<out Any, out Any>> {
            add(
                Preference.PreferenceItem.ListPreference(
                    preference = enginePreference,
                    title = stringResource(ATMR.strings.pref_translator_engine),
                    entries = engines.withIndex()
                        .associate { it.index to getTranslatorLabel(it.value) }
                        .toImmutableMap(),
                ),
            )
            add(
                Preference.PreferenceItem.ListPreference(
                    preference = translationPreferences.translationFallbackEngine(),
                    title = stringResource(ATMR.strings.pref_translation_fallback),
                    entries = TranslationFallbackEngine.entries
                        .associate { it.preferenceValue to getFallbackLabel(it) }
                        .toImmutableMap(),
                ),
            )
            if (TranslationEngineSetting.LLM_API_KEY in engineSettings) {
                add(
                    Preference.PreferenceItem.EditTextPreference(
                        preference = translationPreferences.llmApiKey(requireNotNull(llmProvider)),
                        subtitle = stringResource(ATMR.strings.pref_sub_engine_api_key),
                        title = stringResource(ATMR.strings.pref_engine_api_key),
                    ),
                )
            }
            if (TranslationEngineSetting.LLM_MODEL in engineSettings) {
                val provider = requireNotNull(llmProvider)
                val modelPreference = translationPreferences.llmModel(provider)
                val pickerLabel = getLlmModelsActionLabel(provider)
                add(
                    Preference.PreferenceItem.EditTextPreference(
                        preference = modelPreference,
                        title = stringResource(ATMR.strings.pref_engine_model),
                        secondaryActionLabel = pickerLabel,
                        onSecondaryAction = { onLlmModelPicker(provider, modelPreference) },
                    ),
                )
            }
            if (TranslationEngineSetting.DEEPL_API_KEY in engineSettings) {
                add(
                    Preference.PreferenceItem.EditTextPreference(
                        preference = translationPreferences.deepLApiKey(),
                        subtitle = stringResource(ATMR.strings.pref_sub_deepl_api_key),
                        title = stringResource(ATMR.strings.pref_deepl_api_key),
                    ),
                )
            }
        }
        return Preference.PreferenceGroup(
            title = stringResource(ATMR.strings.pref_group_engine),
            preferenceItems = items,
        )
    }

    @Composable
    private fun getTranslatioAdvancedGroup(
        translationPreferences: TranslationPreferences,
        translationQueue: List<Translation>,
        persistedQueue: List<eu.kanade.translation.PersistedTranslationJob>,
        onOpenQueue: () -> Unit,
    ): Preference.PreferenceGroup {
        val liveIds = translationQueue.mapTo(mutableSetOf()) { it.chapter.id }
        val activeLive = translationQueue.count {
            it.status == Translation.State.QUEUE || it.status == Translation.State.TRANSLATING
        }
        val completedLive = translationQueue.count { it.status == Translation.State.TRANSLATED }
        val failedLive = translationQueue.count { it.status == Translation.State.ERROR }
        val extraPersisted = persistedQueue.filter { it.chapterId !in liveIds }
        val activePersisted = extraPersisted.count {
            it.state != eu.kanade.translation.PersistedTranslationState.COMPLETED &&
                it.state != eu.kanade.translation.PersistedTranslationState.FAILED &&
                it.state != eu.kanade.translation.PersistedTranslationState.CANCELLED
        }
        val completedPersisted = extraPersisted.count {
            it.state == eu.kanade.translation.PersistedTranslationState.COMPLETED
        }
        val failedPersisted = extraPersisted.count {
            it.state == eu.kanade.translation.PersistedTranslationState.FAILED || it.cbzExportFailed
        } + persistedQueue.count { it.chapterId in liveIds && it.cbzExportFailed }
        return Preference.PreferenceGroup(
            title = stringResource(ATMR.strings.pref_group_advanced),
            preferenceItems = persistentListOf(
                Preference.PreferenceItem.TextPreference(
                    title = stringResource(ATMR.strings.pref_translation_queue),
                    subtitle = stringResource(
                        ATMR.strings.translation_queue_summary_extended,
                        activeLive + activePersisted,
                        completedLive + completedPersisted,
                        failedLive + failedPersisted,
                    ),
                    onClick = onOpenQueue,
                ),
                Preference.PreferenceItem.EditTextPreference(
                    preference = translationPreferences.translationEngineTemperature(),
                    title = stringResource(ATMR.strings.pref_engine_temperature),
                ),
                Preference.PreferenceItem.EditTextPreference(
                    preference = translationPreferences.translationEngineMaxOutputTokens(),
                    title = stringResource(ATMR.strings.pref_engine_max_output),
                ),
            ),
        )
    }

    @Composable
    private fun getSourceLanguageLabel(language: TextRecognizerLanguage): String {
        return when (language) {
            TextRecognizerLanguage.CHINESE -> stringResource(ATMR.strings.language_chinese)
            TextRecognizerLanguage.JAPANESE -> stringResource(ATMR.strings.language_japanese)
            TextRecognizerLanguage.KOREAN -> stringResource(ATMR.strings.language_korean)
            TextRecognizerLanguage.ENGLISH -> stringResource(ATMR.strings.language_english)
        }
    }

    @Composable
    private fun getTranslatorLabel(translator: TextTranslators): String {
        return when (translator) {
            TextTranslators.MLKIT -> stringResource(ATMR.strings.translator_mlkit)
            TextTranslators.GOOGLE -> stringResource(ATMR.strings.translator_google)
            TextTranslators.GEMINI -> stringResource(ATMR.strings.translator_gemini)
            TextTranslators.GROQ -> stringResource(ATMR.strings.translator_groq)
            TextTranslators.DEEPL -> "DeepL"
            TextTranslators.MEGA -> stringResource(ATMR.strings.translator_mega)
        }
    }

    @Composable
    private fun getFallbackLabel(fallback: TranslationFallbackEngine): String {
        return when (fallback) {
            TranslationFallbackEngine.NONE -> stringResource(ATMR.strings.translation_fallback_none)
            TranslationFallbackEngine.ML_KIT -> stringResource(ATMR.strings.translator_mlkit)
            TranslationFallbackEngine.GOOGLE -> stringResource(ATMR.strings.translator_google)
        }
    }

    @Composable
    private fun getOcrEngineLabel(engine: OcrEngineType): String {
        return when (engine) {
            OcrEngineType.ML_KIT -> stringResource(ATMR.strings.ocr_mlkit)
            OcrEngineType.PADDLE_OCR -> stringResource(ATMR.strings.ocr_paddle_english)
            OcrEngineType.AUTO_SMART -> stringResource(ATMR.strings.ocr_auto_smart)
            OcrEngineType.PADDLE_MEDIUM -> stringResource(ATMR.strings.ocr_paddle_medium)
            OcrEngineType.BABERU -> stringResource(ATMR.strings.ocr_baberu)
            OcrEngineType.GEMINI_VISION -> stringResource(ATMR.strings.ocr_gemini_vision)
            OcrEngineType.MEGA_OCR -> stringResource(ATMR.strings.ocr_mega)
        }
    }

    @Composable
    private fun getLlmModelsActionLabel(provider: TranslationLlmProvider): String {
        return when (provider) {
            TranslationLlmProvider.GROQ -> stringResource(ATMR.strings.pref_groq_models)
            TranslationLlmProvider.GEMINI -> stringResource(ATMR.strings.pref_gemini_models)
        }
    }
}
