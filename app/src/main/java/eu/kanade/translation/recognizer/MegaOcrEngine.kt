package eu.kanade.translation.recognizer

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import kotlinx.coroutines.CancellationException

/**
 * Selective local OCR ensemble. It keeps the existing adaptive Smart OCR route as its primary
 * engine and runs a second ML Kit pass only when the page is empty or the first result is weak.
 * High confidence blocks are kept intact; secondary results can replace weak overlaps or fill gaps.
 */
class MegaOcrEngine(
    context: Context,
    override val language: TextRecognizerLanguage,
) : OcrEngine {
    override val type = OcrEngineType.MEGA_OCR

    private val appContext = context.applicationContext
    private val primary = SmartOcrEngine(appContext, language)
    private var secondary: MlKitOcrEngine? = null

    override suspend fun recognize(image: OcrImage): OcrPage {
        val primaryPage = primary.recognize(image)
        if (!hasMemoryHeadroom() || !needsSecondPass(primaryPage)) return primaryPage

        val crossCheck = secondary ?: MlKitOcrEngine(appContext, language).also { secondary = it }
        val secondaryPage = try {
            crossCheck.recognize(image)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return primaryPage
        }
        if (secondaryPage.blocks.isEmpty()) return primaryPage

        val merged = mergeBlocks(primaryPage.blocks, secondaryPage.blocks)
        val primaryMetrics = primaryPage.metrics
        val secondaryMetrics = secondaryPage.metrics
        return primaryPage.copy(
            blocks = merged,
            metrics = primaryMetrics?.let { metrics ->
                metrics.copy(
                    ocrTimeMs = metrics.ocrTimeMs + (secondaryMetrics?.ocrTimeMs ?: 0L),
                    totalTimeMs = metrics.totalTimeMs + (secondaryMetrics?.totalTimeMs ?: 0L),
                )
            } ?: secondaryMetrics,
        )
    }

    private fun needsSecondPass(page: OcrPage): Boolean {
        if (page.blocks.isEmpty()) return true
        val weak = page.blocks.count { (it.confidence ?: 1f) < SECOND_PASS_CONFIDENCE }
        val weakRatio = weak.toFloat() / page.blocks.size.coerceAtLeast(1)
        val fragmentedLatin = language == TextRecognizerLanguage.ENGLISH && page.blocks.any { block ->
            val words = block.text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            val fragments = words.count { word ->
                val clean = word.trim(',', '.', ';', ':', '!', '?', '\'', '"', '-', '(', ')')
                clean.length == 1 && clean.firstOrNull()?.isLetter() == true
            }
            words.size >= 4 && fragments >= 2
        }
        return weakRatio >= SECOND_PASS_WEAK_RATIO || weak >= 2 || fragmentedLatin
    }

    private fun mergeBlocks(
        primaryBlocks: List<OcrTextBlock>,
        secondaryBlocks: List<OcrTextBlock>,
    ): List<OcrTextBlock> {
        val output = ArrayList<OcrTextBlock>(primaryBlocks.size + secondaryBlocks.size)
        val usedSecondary = BooleanArray(secondaryBlocks.size)

        for (primaryBlock in primaryBlocks) {
            val primaryConfidence = primaryBlock.confidence ?: 0.65f
            if (primaryConfidence >= HIGH_CONFIDENCE_KEEP) {
                output += primaryBlock
                continue
            }

            val match = secondaryBlocks.indices
                .asSequence()
                .filterNot { usedSecondary[it] }
                .map { index -> index to secondaryBlocks[index] }
                .filter { (_, block) ->
                    usefulText(block.text) && overlaps(primaryBlock, block) && areaRatio(primaryBlock, block) in 0.25f..3.5f
                }
                .maxByOrNull { (_, block) ->
                    val confidence = block.confidence ?: 0.62f
                    confidence + block.text.count(Char::isLetterOrDigit).coerceAtMost(24) / 240f
                }

            if (match != null) {
                val (index, candidate) = match
                val candidateConfidence = candidate.confidence ?: 0.62f
                if (candidateConfidence > primaryConfidence + 0.04f || !usefulText(primaryBlock.text)) {
                    usedSecondary[index] = true
                    output += candidate.copy(confidence = candidateConfidence)
                } else {
                    output += primaryBlock
                }
            } else {
                output += primaryBlock
            }
        }

        for (index in secondaryBlocks.indices) {
            if (usedSecondary[index]) continue
            val candidate = secondaryBlocks[index]
            val confidence = candidate.confidence ?: 0.62f
            if (confidence < UNMATCHED_CONFIDENCE || !usefulText(candidate.text)) continue
            if (output.none { overlaps(it, candidate) }) output += candidate.copy(confidence = confidence)
        }
        return output.sortedWith(compareBy<OcrTextBlock> { it.y }.thenBy { it.x })
    }

    private fun usefulText(text: String): Boolean = text.any(Char::isLetterOrDigit)

    private fun overlaps(first: OcrTextBlock, second: OcrTextBlock): Boolean =
        first.x < second.x + second.width && first.x + first.width > second.x &&
            first.y < second.y + second.height && first.y + first.height > second.y

    private fun areaRatio(first: OcrTextBlock, second: OcrTextBlock): Float =
        (second.width * second.height).coerceAtLeast(1f) / (first.width * first.height).coerceAtLeast(1f)

    private fun hasMemoryHeadroom(): Boolean {
        if (Debug.getNativeHeapAllocatedSize() >= MAX_NATIVE_HEAP_BYTES) return false
        val manager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return true
        if (manager.isLowRamDevice) return false
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return !info.lowMemory && info.availMem >= MIN_AVAILABLE_BYTES
    }

    override suspend fun releaseRescueCaches() {
        primary.releaseRescueCaches()
        secondary?.releaseRescueCaches()
        secondary = null
    }

    override suspend fun release() {
        primary.release()
        secondary?.release()
        secondary = null
    }

    private companion object {
        const val SECOND_PASS_CONFIDENCE = 0.72f
        const val SECOND_PASS_WEAK_RATIO = 0.20f
        const val HIGH_CONFIDENCE_KEEP = 0.84f
        const val UNMATCHED_CONFIDENCE = 0.70f
        const val MIN_AVAILABLE_BYTES = 512L * 1024L * 1024L
        const val MAX_NATIVE_HEAP_BYTES = 300L * 1024L * 1024L
    }
}
