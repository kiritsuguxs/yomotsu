package eu.kanade.translation.recognizer

import android.content.Context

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
        }
    }
}
