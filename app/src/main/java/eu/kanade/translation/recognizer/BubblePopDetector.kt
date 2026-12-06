package eu.kanade.translation.recognizer

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import eu.kanade.translation.model.TranslationRegion
import java.io.Closeable
import java.io.File
import java.nio.FloatBuffer
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Small offline BubblePop ONNX runner. It keeps only the bubble/confidence score map
 * needed to check OCR footprints and never exposes the model output to the UI.
 */
internal class BubblePopDetector(context: Context) : Closeable {

    private val appContext = context.applicationContext
    private val environment by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { OrtEnvironment.getEnvironment() }
    private var session: OrtSession? = null
    private var inputName: String? = null

    @Synchronized
    fun detect(bitmap: Bitmap): BubblePopMask? = runCatching {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return@runCatching null
        val modelFile = eu.kanade.translation.recognizer.OcrModelManager.bubblePopModelFile(appContext)
        if (!modelFile.isFile || modelFile.length() != MODEL_BYTES) return@runCatching null
        val ortSession = getSession(modelFile) ?: return@runCatching null

        val scale = min(MODEL_WIDTH.toFloat() / bitmap.width, MODEL_HEIGHT.toFloat() / bitmap.height)
        val contentWidth = max(1, (bitmap.width * scale).roundToInt()).coerceAtMost(MODEL_WIDTH)
        val contentHeight = max(1, (bitmap.height * scale).roundToInt()).coerceAtMost(MODEL_HEIGHT)
        val offsetX = (MODEL_WIDTH - contentWidth) / 2
        val offsetY = (MODEL_HEIGHT - contentHeight) / 2
        val modelBitmap = Bitmap.createBitmap(MODEL_WIDTH, MODEL_HEIGHT, Bitmap.Config.ARGB_8888)
        try {
            Canvas(modelBitmap).apply {
                drawColor(Color.WHITE)
                drawBitmap(
                    bitmap,
                    null,
                    Rect(offsetX, offsetY, offsetX + contentWidth, offsetY + contentHeight),
                    Paint(Paint.FILTER_BITMAP_FLAG),
                )
            }
            val pixels = IntArray(MODEL_WIDTH * MODEL_HEIGHT)
            modelBitmap.getPixels(pixels, 0, MODEL_WIDTH, 0, 0, MODEL_WIDTH, MODEL_HEIGHT)
            val inputValues = FloatArray(pixels.size)
            for (index in pixels.indices) {
                val pixel = pixels[index]
                val gray = (Color.red(pixel) * 0.299f + Color.green(pixel) * 0.587f + Color.blue(pixel) * 0.114f) / 255f
                inputValues[index] = (gray - NORMALIZE_MEAN) / NORMALIZE_STD
            }

            val inputTensor = OnnxTensor.createTensor(
                environment,
                FloatBuffer.wrap(inputValues),
                longArrayOf(1, MODEL_HEIGHT.toLong(), MODEL_WIDTH.toLong(), 1),
            )
            try {
                val result = ortSession.run(mapOf(requireNotNull(inputName) to inputTensor))
                try {
                    val outputName = ortSession.outputNames.iterator().next()
                    val outputTensor = result.get(outputName)
                        .orElseThrow { IllegalStateException("BubblePop output tensor is missing") } as? OnnxTensor
                        ?: return@runCatching null
                    val expectedShape = longArrayOf(1, MODEL_HEIGHT.toLong(), MODEL_WIDTH.toLong(), OUTPUT_CHANNELS.toLong())
                    if (!outputTensor.info.shape.contentEquals(expectedShape)) return@runCatching null

                    val logits = outputTensor.floatBuffer.duplicate().apply { rewind() }
                    if (logits.remaining() < MODEL_WIDTH * MODEL_HEIGHT * OUTPUT_CHANNELS) return@runCatching null
                    val scores = FloatArray(MODEL_WIDTH * MODEL_HEIGHT)
                    for (pixelIndex in scores.indices) {
                        val maskLogit = logits.get(pixelIndex * OUTPUT_CHANNELS)
                        if (maskLogit >= 0f) {
                            val confidenceLogit = logits.get(pixelIndex * OUTPUT_CHANNELS + 2)
                            scores[pixelIndex] = (sigmoid(maskLogit) + sigmoid(confidenceLogit)) * 0.5f
                        }
                    }
                    BubblePopMask(
                        scores = scores,
                        contentX = offsetX,
                        contentY = offsetY,
                        contentWidth = contentWidth,
                        contentHeight = contentHeight,
                    )
                } finally {
                    result.close()
                }
            } finally {
                inputTensor.close()
            }
        } finally {
            modelBitmap.recycle()
        }
    }.getOrNull()

    private fun getSession(modelFile: File): OrtSession? {
        session?.let { return it }
        val options = OrtSession.SessionOptions().apply {
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            setIntraOpNumThreads(min(4, Runtime.getRuntime().availableProcessors().coerceAtLeast(1)))
        }
        return try {
            val created = environment.createSession(modelFile.absolutePath, options)
            inputName = created.inputNames.iterator().next()
            session = created
            created
        } finally {
            options.close()
        }
    }

    @Synchronized
    override fun close() {
        runCatching { session?.close() }
        session = null
        inputName = null
    }

    private fun sigmoid(value: Float): Float = (1.0 / (1.0 + kotlin.math.exp(-value.toDouble()))).toFloat()

    private companion object {
        const val MODEL_WIDTH = 768
        const val MODEL_HEIGHT = 1024
        const val OUTPUT_CHANNELS = 3
        const val MODEL_BYTES = 3_752_020L
        const val NORMALIZE_MEAN = 0.449f
        const val NORMALIZE_STD = 0.226f
    }
}

class BubblePopMask(
    private val scores: FloatArray,
    private val contentX: Int,
    private val contentY: Int,
    private val contentWidth: Int,
    private val contentHeight: Int,
) {
    fun contains(region: TranslationRegion, pageWidth: Int, pageHeight: Int): Boolean {
        if (pageWidth <= 0 || pageHeight <= 0 || region.width <= 0f || region.height <= 0f) return false
        val left = contentX + (region.x / pageWidth * contentWidth).coerceIn(0f, contentWidth.toFloat())
        val top = contentY + (region.y / pageHeight * contentHeight).coerceIn(0f, contentHeight.toFloat())
        val right = contentX + ((region.x + region.width) / pageWidth * contentWidth).coerceIn(0f, contentWidth.toFloat())
        val bottom = contentY + ((region.y + region.height) / pageHeight * contentHeight).coerceIn(0f, contentHeight.toFloat())
        if (right <= left || bottom <= top || (right - left) * (bottom - top) < MIN_SAMPLE_AREA) return false

        val sampleColumns = 7
        val sampleRows = 7
        var total = 0
        var positives = 0
        var confidence = 0f
        for (row in 0 until sampleRows) {
            val y = floor(top + (row + 0.5f) / sampleRows * (bottom - top)).toInt()
                .coerceIn(contentY, contentY + contentHeight - 1)
            for (column in 0 until sampleColumns) {
                val x = floor(left + (column + 0.5f) / sampleColumns * (right - left)).toInt()
                    .coerceIn(contentX, contentX + contentWidth - 1)
                total++
                val score = scores[y * MODEL_WIDTH + x]
                if (score > 0f) {
                    positives++
                    confidence += score
                }
            }
        }
        if (positives < MIN_POSITIVE_SAMPLES || total == 0) return false
        val positiveRatio = positives / total.toFloat()
        val meanConfidence = confidence / positives.toFloat()
        return positiveRatio >= MIN_POSITIVE_RATIO && meanConfidence >= MIN_COMPONENT_CONFIDENCE
    }

    private companion object {
        const val MODEL_WIDTH = 768
        const val MIN_SAMPLE_AREA = 20f
        const val MIN_POSITIVE_SAMPLES = 5
        const val MIN_POSITIVE_RATIO = 0.35f
        const val MIN_COMPONENT_CONFIDENCE = 0.60f
    }
}
