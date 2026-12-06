package eu.kanade.translation.recognizer.online

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import eu.kanade.tachiyomi.network.await
import eu.kanade.translation.recognizer.OcrEngine
import eu.kanade.translation.recognizer.OcrEngineType
import eu.kanade.translation.recognizer.OcrImage
import eu.kanade.translation.recognizer.OcrPage
import eu.kanade.translation.recognizer.OcrPerformanceMetrics
import eu.kanade.translation.recognizer.OcrTextBlock
import eu.kanade.translation.recognizer.TextRecognizerLanguage
import eu.kanade.translation.translator.TranslationNetworkHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import tachiyomi.domain.translation.TranslationLlmProvider
import tachiyomi.domain.translation.TranslationPreferences
import java.io.ByteArrayOutputStream
import kotlin.math.max

class GeminiVisionOcrEngine(
    override val language: TextRecognizerLanguage,
    private val preferences: TranslationPreferences,
) : OcrEngine {
    override val type = OcrEngineType.GEMINI_VISION
    private val client by lazy { TranslationNetworkHelper.sharedClient }

    override suspend fun release() = Unit

    override suspend fun recognize(image: OcrImage): OcrPage = withContext(Dispatchers.IO) {
        val apiKey = preferences.llmApiKey(TranslationLlmProvider.GEMINI).get().trim()
        require(apiKey.isNotBlank()) {
            "Configure a chave da API Gemini nas configurações de OCR ou tradução."
        }

        val model = preferences.llmModel(TranslationLlmProvider.GEMINI)
            .get()
            .trim()
            .removePrefix("models/")
            .ifBlank { TranslationLlmProvider.GEMINI.defaultModel }
        val startedAt = System.nanoTime()
        val encoded = GeminiVisionBitmapEncoder.encode(image)
        val base64Image = Base64.encodeToString(encoded.bytes, Base64.NO_WRAP)

        val prompt = """
            Read this manga/comic page and extract only story dialogue inside speech balloons
            and narration inside story text boxes, in reading order. Do not translate or
            summarize; preserve the original wording and script. Ignore sound effects and
            onomatopoeia, titles, logos, author or staff credits, translator/cleaner credits,
            social links, promotions, watermarks, page numbers, and interface text.
            Return only a JSON array of objects with keys "text", "x", "y", "w", and "h".
            Coordinates must be normalized from 0 to 1000 relative to the full image:
            x/y are the top-left corner, w/h are width and height. If there is no story
            dialogue or narration, return [].
        """.trimIndent()

        val payload = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().put(
                        "parts",
                        JSONArray()
                            .put(JSONObject().put("text", prompt))
                            .put(
                                JSONObject().put(
                                    "inlineData",
                                    JSONObject()
                                        .put("mimeType", encoded.mimeType)
                                        .put("data", base64Image),
                                ),
                            ),
                    ),
                ),
            )
            put(
                "generationConfig",
                JSONObject()
                    .put("temperature", 0.0)
                    .put("responseMimeType", "application/json"),
            )
        }

        val request = Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent")
            .header("x-goog-api-key", apiKey)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val responseBody = client.newCall(request).await().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val message = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                error(
                    "Gemini Vision HTTP " + response.code +
                        message.takeIf { it.isNotBlank() }?.let { ": " + it }.orEmpty(),
                )
            }
            body
        }

        val parts = JSONObject(responseBody)
            .optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
        val textOutput = buildString {
            if (parts != null) {
                for (index in 0 until parts.length()) {
                    append(parts.optJSONObject(index)?.optString("text").orEmpty())
                }
            }
        }.trim()
        if (textOutput.isBlank()) {
            error("Gemini Vision retornou uma resposta vazia.")
        }

        val blocks = GeminiVisionBitmapEncoder.parseBlocks(textOutput, encoded.width, encoded.height)
        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L
        OcrPage(
            width = encoded.width,
            height = encoded.height,
            blocks = blocks,
            metrics = OcrPerformanceMetrics(
                initializationTimeMs = 0L,
                ocrTimeMs = elapsedMs,
                totalTimeMs = elapsedMs,
            ),
        )
    }
}

private object GeminiVisionBitmapEncoder {
    private const val MAX_SIDE_PX = 1800
    private const val MAX_IMAGE_BYTES = 950 * 1024

    data class EncodedImage(
        val bytes: ByteArray,
        val width: Int,
        val height: Int,
        val mimeType: String,
    )

    fun encode(image: OcrImage): EncodedImage {
        val raw = image.openInputStream().use { it.readBytes() }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        val originalWidth = bounds.outWidth
        val originalHeight = bounds.outHeight
        require(originalWidth > 0 && originalHeight > 0) {
            "Não foi possível abrir a imagem para o OCR Gemini."
        }

        var sampleSize = 1
        while (max(originalWidth / sampleSize, originalHeight / sampleSize) > MAX_SIDE_PX) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size, options)
            ?: error("Não foi possível decodificar a imagem para o OCR Gemini.")
        try {
            var quality = 88
            var encodedBytes: ByteArray
            do {
                val output = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
                encodedBytes = output.toByteArray()
                quality -= 10
            } while (encodedBytes.size > MAX_IMAGE_BYTES && quality >= 45)

            require(encodedBytes.size <= MAX_IMAGE_BYTES) {
                "A imagem ficou grande demais para enviar ao OCR Gemini."
            }
            return EncodedImage(
                bytes = encodedBytes,
                width = originalWidth,
                height = originalHeight,
                mimeType = "image/jpeg",
            )
        } finally {
            bitmap.recycle()
        }
    }

    fun parseBlocks(rawText: String, pageWidth: Int, pageHeight: Int): List<OcrTextBlock> {
        val cleaned = rawText.trim()
        val start = cleaned.indexOf('[')
        val end = cleaned.lastIndexOf(']')
        if (start < 0 || end <= start) return emptyList()
        val array = runCatching {
            JSONArray(cleaned.substring(start, end + 1))
        }.getOrNull() ?: return emptyList()
        val blocks = ArrayList<OcrTextBlock>(array.length())

        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val text = item.optString("text", "").trim()
            if (text.isBlank()) continue

            val normalizedX = item.optDouble("x", Double.NaN).toFloat()
            val normalizedY = item.optDouble("y", Double.NaN).toFloat()
            val normalizedWidth = item.optDouble("w", item.optDouble("width", Double.NaN)).toFloat()
            val normalizedHeight = item.optDouble("h", item.optDouble("height", Double.NaN)).toFloat()
            if (!normalizedX.isFinite() || !normalizedY.isFinite() ||
                !normalizedWidth.isFinite() || !normalizedHeight.isFinite()
            ) {
                continue
            }

            val x = (normalizedX / 1000f * pageWidth).coerceIn(0f, pageWidth.toFloat())
            val y = (normalizedY / 1000f * pageHeight).coerceIn(0f, pageHeight.toFloat())
            val width = (normalizedWidth / 1000f * pageWidth).coerceAtLeast(1f)
            val height = (normalizedHeight / 1000f * pageHeight).coerceAtLeast(1f)
            val boundedWidth = minOf(width, pageWidth - x)
            val boundedHeight = minOf(height, pageHeight - y)
            if (boundedWidth <= 0f || boundedHeight <= 0f) continue

            val symbolHeight = (boundedHeight / text.lines().size.coerceAtLeast(1)).coerceIn(10f, 64f)
            blocks.add(
                OcrTextBlock(
                    text = text,
                    x = x,
                    y = y,
                    width = boundedWidth,
                    height = boundedHeight,
                    symbolWidth = symbolHeight * 0.65f,
                    symbolHeight = symbolHeight,
                    angle = 0f,
                    confidence = 0.9f,
                ),
            )
        }
        return blocks
    }
}
