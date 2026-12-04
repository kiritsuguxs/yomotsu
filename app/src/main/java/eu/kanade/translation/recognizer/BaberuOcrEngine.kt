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

/** Baberu reads cropped dialogue; bundled Paddle supplies the page-level text locations. */
class BaberuOcrEngine(context: Context, override val language: TextRecognizerLanguage) : OcrEngine {
    override val type = OcrEngineType.BABERU
    private val detector = PaddleOcrEngine(context, language)
    private val recognizer = BaberuCropRecognizer(context)

    override suspend fun recognize(image: OcrImage): OcrPage {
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
        }.getOrNull() ?: return page
        try {
            val sx = region.width.toFloat() / page.width.coerceAtLeast(1)
            val sy = region.height.toFloat() / page.height.coerceAtLeast(1)
            val blocks = page.blocks.map { block ->
                val left = (block.x * sx).toInt().coerceIn(0, region.width - 1)
                val top = (block.y * sy).toInt().coerceIn(0, region.height - 1)
                val right = ((block.x + block.width) * sx).toInt().coerceIn(left + 1, region.width)
                val bottom = ((block.y + block.height) * sy).toInt().coerceIn(top + 1, region.height)
                if (right - left < 8 || bottom - top < 8) return@map block
                val crop = region.decodeRegion(Rect(left, top, right, bottom), null) ?: return@map block
                try {
                    val recognized = recognizer.recognizeCrop(crop)
                    if (recognized.isBlank()) block else block.copy(text = recognized)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    block
                } finally {
                    crop.recycle()
                }
            }
            return page.copy(blocks = blocks)
        } finally {
            region.recycle()
        }
    }

    override suspend fun release() {
        try { recognizer.release() } finally { detector.release() }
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
                    var state = pre.run(mapOf("vision_embeds" to embedded, "input_ids" to bos)).use(::readState)
                    val tokens = ArrayList<Int>()
                    val seen = HashSet<Int>().apply { add(1) }
                    var position = embeddingShape[1] + 1
                    repeat(256) {
                        val logits = state.logits
                        for (id in seen) {
                            val score = logits[id]
                            logits[id] = if (score < 0f) score * 1.2f else score / 1.2f
                        }
                        val last = tokens.lastOrNull()
                        if (last != null && last >= 4) {
                            val ch = chars.getOrNull(last - 4).orEmpty()
                            val content = ch.length == 1 && ch !in setOf("ー", "ｰ", "〜", "~") &&
                                (Character.isLetterOrDigit(ch[0]))
                            val cap = if (content) 12 else 16
                            if (tokens.asReversed().takeWhile { it == last }.count() >= cap) logits[last] = Float.NEGATIVE_INFINITY
                        }
                        val next = logits.indices.maxByOrNull { logits[it] } ?: return@withContext tokens.decode()
                        if (next == 2) return@withContext tokens.decode()
                        tokens.add(next)
                        seen.add(next)
                        if (tokens.size >= 256) return@withContext tokens.decode()
                        val feeds = HashMap<String, OnnxTensor>()
                        try {
                            feeds["input_ids"] = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(next.toLong())), longArrayOf(1, 1))
                            feeds["position_ids"] = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(position)), longArrayOf(1, 1))
                            pastNames.forEachIndexed { index, name ->
                                feeds[name] = OnnxTensor.createTensor(env, FloatBuffer.wrap(state.cache[index].first), state.cache[index].second)
                            }
                            state = stp.run(feeds).use(::readState)
                        } finally {
                            feeds.values.forEach { it.close() }
                        }
                        position++
                    }
                    tokens.decode()
                }
            }
        }
    }

    private fun List<Int>.decode(): String = joinToString("") { id -> chars.getOrNull(id - 4).orEmpty() }.trim()

    private data class State(val logits: FloatArray, val cache: List<Pair<FloatArray, LongArray>>)

    private fun readState(result: OrtSession.Result): State {
        val logitsTensor = result[0] as OnnxTensor
        val width = logitsTensor.info.shape.last().toInt()
        val all = logitsTensor.floatBuffer
        val logits = FloatArray(width)
        all.position(all.limit() - width)
        all.get(logits)
        val cache = (1..12).map { index ->
            val tensor = result[index] as OnnxTensor
            tensor.floatBuffer.let { buffer -> FloatArray(buffer.remaining()).also(buffer::get) } to tensor.info.shape
        }
        return State(logits, cache)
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
