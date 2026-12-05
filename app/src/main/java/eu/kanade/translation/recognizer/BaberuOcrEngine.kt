package eu.kanade.translation.recognizer

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive

/** Baberu reads cropped dialogue; bundled Paddle only locates text regions. */
class BaberuOcrEngine(context: Context, override val language: TextRecognizerLanguage) : OcrEngine {
    override val type = OcrEngineType.BABERU
    private val detector = PaddleOcrEngine(context, language, detectorOnly = true)
    private val recognizer = BaberuCropRecognizer(context)
    private val appContext = context.applicationContext
    private var fallback: PaddleOcrEngine? = null
    private var baberuUnavailable = false

    override suspend fun recognize(image: OcrImage): OcrPage {
        if (baberuUnavailable) return fallbackPage(image)
        val start = System.nanoTime()
        val page = detector.recognize(image)
        if (page.blocks.isEmpty()) return page
        val region = runCatching {
            image.openInputStream().use { input ->
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) BitmapRegionDecoder.newInstance(input)
                else {
                    @Suppress("DEPRECATION")
                    BitmapRegionDecoder.newInstance(input, false)
                }
            }
        }.getOrNull() ?: return fallbackPage(image)
        try {
            val sx = region.width.toFloat() / page.width.coerceAtLeast(1)
            val sy = region.height.toFloat() / page.height.coerceAtLeast(1)
            val blocks = page.blocks.mapNotNull { block ->
                val left = (block.x * sx).toInt().coerceIn(0, region.width - 1)
                val top = (block.y * sy).toInt().coerceIn(0, region.height - 1)
                val right = ((block.x + block.width) * sx).toInt().coerceIn(left + 1, region.width)
                val bottom = ((block.y + block.height) * sy).toInt().coerceIn(top + 1, region.height)
                if (right - left < 8 || bottom - top < 8) return@mapNotNull null
                val crop = region.decodeRegion(Rect(left, top, right, bottom), null) ?: return fallbackPage(image)
                try {
                    val recognized = recognizer.recognizeCrop(crop)
                    if (recognized.isBlank()) return@mapNotNull null
                    PaddleTextBlockMapper.map(
                        text = recognized,
                        confidence = 1f,
                        points = listOf(
                            OcrPoint(block.x, block.y),
                            OcrPoint(block.x + block.width, block.y),
                            OcrPoint(block.x + block.width, block.y + block.height),
                            OcrPoint(block.x, block.y + block.height),
                        ),
                        pageWidth = page.width,
                        sourceLanguage = language,
                    )?.copy(angle = block.angle)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    baberuUnavailable = true
                    return fallbackPage(image)
                } finally {
                    crop.recycle()
                }
            }
            val elapsedMs = (System.nanoTime() - start) / 1_000_000L
            val detectorMs = page.metrics?.totalTimeMs ?: 0L
            return page.copy(
                blocks = blocks,
                metrics = page.metrics?.copy(
                    ocrTimeMs = elapsedMs,
                    totalTimeMs = elapsedMs,
                    recognitionTimeMs = (elapsedMs - detectorMs).coerceAtLeast(0L),
                ),
            )
        } finally {
            region.recycle()
        }
    }

    private suspend fun fallbackPage(image: OcrImage): OcrPage =
        (fallback ?: PaddleOcrEngine(appContext, language).also { fallback = it }).recognize(image)

    override suspend fun release() {
        try { recognizer.release() } finally {
            try { detector.release() } finally { fallback?.release(); fallback = null }
        }
    }
}

/** ONNX host loop ported from the model author's onnx_infer.py (Apache-2.0). */
internal class BaberuCropRecognizer(context: Context) {
    private val appContext = context.applicationContext
    private val lock = Mutex()
    private val env = OrtEnvironment.getEnvironment()
    private var vision: OrtSession? = null
    private var prefill: OrtSession? = null
    private var step: OrtSession? = null
    private var chars: List<String> = emptyList()
    private val pastNames = (0 until 6).map { "past_k$it" } + (0 until 6).map { "past_v$it" }

    suspend fun recognizeCrop(crop: Bitmap): String = lock.withLock {
        withContext(Dispatchers.IO) {
            ensureLoaded()
            val vis = requireNotNull(vision)
            val pre = requireNotNull(prefill)
            val stp = requireNotNull(step)
            val pixels = preprocess(crop)
            val embeddings: FloatArray
            val embeddingShape: LongArray
            OnnxTensor.createTensor(env, FloatBuffer.wrap(pixels), longArrayOf(1, 3, 224, 224)).use { input ->
                vis.run(mapOf("pixel_values" to input)).use { output ->
                    val tensor = output[0] as OnnxTensor
                    embeddingShape = tensor.info.shape
                    embeddings = tensor.floatBuffer.let { buffer -> FloatArray(buffer.remaining()).also(buffer::get) }
                }
            }
            OnnxTensor.createTensor(env, FloatBuffer.wrap(embeddings), embeddingShape).use { embedded ->
                OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(1)), longArrayOf(1, 1)).use { bos ->
                    var state = pre.run(mapOf("vision_embeds" to embedded, "input_ids" to bos))
                    try {
                        val tokens = ArrayList<Int>()
                        val seen = BooleanArray(chars.size + 4).apply { this[1] = true }
                        var position = embeddingShape[1] + 1
                        var lastToken = -1
                        var runLength = 0
                        repeat(256) {
                            coroutineContext.ensureActive()
                            val next = pickNextToken(state, seen, lastToken, runLength)
                            if (next == 2) return@withContext tokens.decode()
                            tokens.add(next)
                            if (next < seen.size) seen[next] = true
                            runLength = if (next == lastToken) runLength + 1 else 1
                            lastToken = next
                            if (tokens.size >= 256) return@withContext tokens.decode()
                            OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(next.toLong())), longArrayOf(1, 1)).use { inputId ->
                                OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(position)), longArrayOf(1, 1)).use { posId ->
                                    val feeds = HashMap<String, OnnxTensor>(14)
                                    feeds["input_ids"] = inputId
                                    feeds["position_ids"] = posId
                                    pastNames.forEachIndexed { index, name ->
                                        feeds[name] = state[index + 1] as OnnxTensor
                                    }
                                    // ORT can consume the previous result tensors directly. Keep them open until run returns.
                                    val nextState = stp.run(feeds)
                                    state.close()
                                    state = nextState
                                }
                            }
                            position++
                        }
                        tokens.decode()
                    } finally {
                        state.close()
                    }
                }
            }
        }
    }

    private fun List<Int>.decode(): String = joinToString("") { id -> chars.getOrNull(id - 4).orEmpty() }.trim()

    private fun pickNextToken(result: OrtSession.Result, seen: BooleanArray, lastToken: Int, runLength: Int): Int {
        val logitsTensor = result[0] as OnnxTensor
        val width = logitsTensor.info.shape.last().toInt()
        val logits = logitsTensor.floatBuffer
        val offset = logits.limit() - width
        val lastCharacter = chars.getOrNull(lastToken - 4).orEmpty()
        val isContent = lastCharacter.length == 1 && lastCharacter !in setOf("ー", "ｰ", "〜", "~") &&
            Character.isLetterOrDigit(lastCharacter[0])
        val cap = if (isContent) 12 else 16
        var bestId = 0
        var bestScore = Float.NEGATIVE_INFINITY
        for (id in 0 until width) {
            var score = logits.get(offset + id)
            if (id < seen.size && seen[id]) score = if (score < 0f) score * 1.2f else score / 1.2f
            if (id == lastToken && lastToken >= 4 && runLength >= cap) score = Float.NEGATIVE_INFINITY
            if (score > bestScore) {
                bestScore = score
                bestId = id
            }
        }
        return bestId
    }

    private fun ensureLoaded() {
        if (vision != null) return
        val dir = File(appContext.filesDir, OcrModelManager.BABERU_RELATIVE_DIR)
        val options = OrtSession.SessionOptions().apply {
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            setIntraOpNumThreads(minOf(4, Runtime.getRuntime().availableProcessors().coerceAtLeast(1)))
        }
        try {
            val vocab = JSONArray(File(dir, "vocab.json").readText())
            chars = List(vocab.length()) { vocab.getString(it) }
            vision = env.createSession(File(dir, "vision_int4.onnx").absolutePath, options)
            prefill = env.createSession(File(dir, "decoder_prefill_int8.onnx").absolutePath, options)
            step = env.createSession(File(dir, "decoder_step_int8.onnx").absolutePath, options)
        } catch (error: Throwable) {
            releaseSessions()
            throw error
        } finally {
            options.close()
        }
    }

    private fun preprocess(crop: Bitmap): FloatArray {
        val scaled = Bitmap.createScaledBitmap(crop, 224, 224, true)
        val pixels = IntArray(224 * 224)
        scaled.getPixels(pixels, 0, 224, 0, 0, 224, 224)
        if (scaled !== crop) scaled.recycle()
        val output = FloatArray(3 * pixels.size)
        val means = floatArrayOf(0.485f, 0.456f, 0.406f)
        val stds = floatArrayOf(0.229f, 0.224f, 0.225f)
        pixels.forEachIndexed { i, pixel ->
            for (channel in 0..2) {
                val value = (pixel ushr (16 - channel * 8)) and 0xff
                output[channel * pixels.size + i] = (value / 255f - means[channel]) / stds[channel]
            }
        }
        return output
    }

    suspend fun release() = lock.withLock { releaseSessions() }

    private fun releaseSessions() {
        runCatching { vision?.close() }
        runCatching { prefill?.close() }
        runCatching { step?.close() }
        vision = null
        prefill = null
        step = null
    }
}
