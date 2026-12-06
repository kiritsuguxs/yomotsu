package eu.kanade.translation.recognizer.online

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import tachiyomi.domain.translation.TranslationPreferences
import java.io.ByteArrayOutputStream
import kotlin.math.max

class AzureVisionOcrEngine(
    override val language: TextRecognizerLanguage,
    private val preferences: TranslationPreferences,
) : OcrEngine {
    override val type = OcrEngineType.AZURE_AI_VISION
    private val client by lazy { TranslationNetworkHelper.sharedClient }

    override suspend fun release() = Unit

    override suspend fun recognize(image: OcrImage): OcrPage = withContext(Dispatchers.IO) {
        val apiKey = preferences.ocrAzureVisionApiKey().get().trim()
        val endpoint = preferences.ocrAzureVisionEndpoint().get().trim().trimEnd('/')
        require(apiKey.isNotBlank()) { "Configure a chave da API do Azure AI Vision nas configurações de OCR." }
        val endpointUrl = endpoint.toHttpUrlOrNull()
        require(endpointUrl != null && endpointUrl.isHttps && endpointUrl.encodedQuery == null && endpointUrl.encodedFragment == null) {
            "Configure um endpoint HTTPS válido do Azure AI Vision nas configurações de OCR."
        }

        val startedAt = System.nanoTime()
        val encoded = AzureVisionBitmapEncoder.encode(image)
        val requestUrl = endpointUrl.newBuilder()
            .addPathSegments("computervision/imageanalysis:analyze")
            .addQueryParameter("api-version", "2024-02-01")
            .addQueryParameter("features", "read")
            .build()
        val request = Request.Builder()
            .url(requestUrl)
            .header("Ocp-Apim-Subscription-Key", apiKey)
            .post(encoded.bytes.toRequestBody("application/octet-stream".toMediaType()))
            .build()

        val responseBody = client.newCall(request).await().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val serviceMessage = runCatching {
                    JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                }.getOrDefault("")
                error(
                    "Azure AI Vision HTTP ${response.code}" +
                        serviceMessage.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty(),
                )
            }
            body
        }

        val root = JSONObject(responseBody)
        val readResult = root.optJSONObject("readResult")
            ?: error("O Azure AI Vision retornou uma resposta sem resultado de leitura.")
        val blocks = buildList {
            val readBlocks = readResult.optJSONArray("blocks") ?: return@buildList
            for (blockIndex in 0 until readBlocks.length()) {
                val lines = readBlocks.optJSONObject(blockIndex)?.optJSONArray("lines") ?: continue
                for (lineIndex in 0 until lines.length()) {
                    val line = lines.optJSONObject(lineIndex) ?: continue
                    val text = line.optString("text").trim()
                    val polygon = line.optJSONArray("boundingPolygon") ?: continue
                    if (text.isBlank() || polygon.length() < 4) continue

                    var minX = Float.MAX_VALUE
                    var minY = Float.MAX_VALUE
                    var maxX = 0f
                    var maxY = 0f
                    for (pointIndex in 0 until polygon.length()) {
                        val point = polygon.optJSONObject(pointIndex) ?: continue
                        val x = point.optDouble("x", Double.NaN).toFloat()
                        val y = point.optDouble("y", Double.NaN).toFloat()
                        if (!x.isFinite() || !y.isFinite()) continue
                        minX = minOf(minX, x * encoded.scaleX)
                        minY = minOf(minY, y * encoded.scaleY)
                        maxX = maxOf(maxX, x * encoded.scaleX)
                        maxY = maxOf(maxY, y * encoded.scaleY)
                    }
                    val left = minX.coerceIn(0f, encoded.originalWidth.toFloat())
                    val top = minY.coerceIn(0f, encoded.originalHeight.toFloat())
                    val right = maxX.coerceIn(0f, encoded.originalWidth.toFloat())
                    val bottom = maxY.coerceIn(0f, encoded.originalHeight.toFloat())
                    if (right <= left || bottom <= top) continue

                    val height = bottom - top
                    add(
                        OcrTextBlock(
                            text = text,
                            x = left,
                            y = top,
                            width = right - left,
                            height = height,
                            symbolWidth = max(height * 0.65f, 1f),
                            symbolHeight = height,
                            angle = 0f,
                        ),
                    )
                }
            }
        }

        val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000L
        OcrPage(
            width = encoded.originalWidth,
            height = encoded.originalHeight,
            blocks = blocks,
            metrics = OcrPerformanceMetrics(
                initializationTimeMs = 0L,
                ocrTimeMs = elapsedMs,
                totalTimeMs = elapsedMs,
            ),
        )
    }
}

private object AzureVisionBitmapEncoder {
    private const val MAX_SIDE_PX = 4096
    private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024

    data class EncodedImage(
        val bytes: ByteArray,
        val originalWidth: Int,
        val originalHeight: Int,
        val scaleX: Float,
        val scaleY: Float,
    )

    fun encode(image: OcrImage): EncodedImage {
        val originalBytes = image.openInputStream().use { it.readBytes() }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(originalBytes, 0, originalBytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Não foi possível abrir a imagem para o OCR Azure." }

        var sampleSize = 1
        while (max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > MAX_SIDE_PX) {
            sampleSize *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeByteArray(originalBytes, 0, originalBytes.size, options)
            ?: error("Não foi possível decodificar a imagem para o OCR Azure.")
        try {
            var quality = 92
            var jpegBytes: ByteArray
            do {
                val output = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, output)
                jpegBytes = output.toByteArray()
                quality -= 8
            } while (jpegBytes.size > MAX_IMAGE_BYTES && quality >= 52)

            require(jpegBytes.size <= MAX_IMAGE_BYTES) {
                "A imagem ficou grande demais para enviar ao Azure AI Vision."
            }
            return EncodedImage(
                bytes = jpegBytes,
                originalWidth = bounds.outWidth,
                originalHeight = bounds.outHeight,
                scaleX = bounds.outWidth.toFloat() / bitmap.width.coerceAtLeast(1),
                scaleY = bounds.outHeight.toFloat() / bitmap.height.coerceAtLeast(1),
            )
        } finally {
            bitmap.recycle()
        }
    }
}
