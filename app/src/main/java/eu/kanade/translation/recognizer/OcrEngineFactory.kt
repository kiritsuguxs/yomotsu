package eu.kanade.translation.recognizer

import android.content.Context
import eu.kanade.translation.recognizer.online.GeminiVisionOcrEngine
import tachiyomi.domain.translation.TranslationPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

object OcrEngineFactory {

    fun create(
        context: Context,
        type: OcrEngineType,
        language: TextRecognizerLanguage,
    ): OcrEngine {
        require(type.supports(language)) { "PaddleOCR does not support $language" }
        return when (type) {
            OcrEngineType.ML_KIT -> MlKitOcrEngine(context, language)
            OcrEngineType.PADDLE_OCR -> PaddleOcrEngine(context, language)
            OcrEngineType.AUTO_SMART -> SmartOcrEngine(context, language)
            OcrEngineType.PADDLE_MEDIUM -> {
                require(OcrModelManager.isPaddleMediumInstalled(context)) { "Baixe o pacote PP-OCRv6 Medium nas configurações de OCR." }
                PaddleOcrEngine(context, language, medium = true)
            }
            OcrEngineType.BABERU -> {
                require(OcrModelManager.isBaberuInstalled(context)) { "Baixe o pacote Baberu nas configurações de OCR." }
                BaberuOcrEngine(context, language)
            }
            OcrEngineType.GEMINI_VISION -> GeminiVisionOcrEngine(
                language = language,
                preferences = Injekt.get<TranslationPreferences>(),
            )
            OcrEngineType.MEGA_OCR -> MegaOcrEngine(context, language)
        }
    }
}
