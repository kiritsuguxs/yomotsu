package eu.kanade.translation.recognizer

import android.graphics.Bitmap
import eu.kanade.translation.model.TranslationBlock
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Detects a dark panel divider in the space between two OCR blocks. */
internal class PanelBarrierDetector(
    bitmap: Bitmap,
    private val pageWidth: Int,
    private val pageHeight: Int,
) {
    private val bitmapWidth = bitmap.width
    private val bitmapHeight = bitmap.height
    private val pixels = IntArray(bitmapWidth * bitmapHeight).also {
        bitmap.getPixels(it, 0, bitmapWidth, 0, 0, bitmapWidth, bitmapHeight)
    }

    fun hasBarrierBetween(first: TranslationBlock, second: TranslationBlock): Boolean {
        if (pageWidth <= 0 || pageHeight <= 0 || bitmapWidth <= 0 || bitmapHeight <= 0) return false

        val firstCenterX = first.x + first.width / 2f
        val firstCenterY = first.y + first.height / 2f
        val secondCenterX = second.x + second.width / 2f
        val secondCenterY = second.y + second.height / 2f

        if (abs(secondCenterY - firstCenterY) >= abs(secondCenterX - firstCenterX)) {
            val gapStart = min(first.y + first.height, second.y + second.height)
            val gapEnd = max(first.y, second.y)
            if (gapEnd - gapStart < 2f) return false
            val xStart = min(first.x, second.x).coerceAtLeast(0f)
            val xEnd = max(first.x + first.width, second.x + second.width).coerceAtMost(pageWidth.toFloat())
            return sampleHorizontalDivider((gapStart + gapEnd) / 2f, xStart, xEnd)
        }

        val gapStart = min(first.x + first.width, second.x + second.width)
        val gapEnd = max(first.x, second.x)
        if (gapEnd - gapStart < 2f) return false
        val yStart = min(first.y, second.y).coerceAtLeast(0f)
        val yEnd = max(first.y + first.height, second.y + second.height).coerceAtMost(pageHeight.toFloat())
        return sampleVerticalDivider((gapStart + gapEnd) / 2f, yStart, yEnd)
    }

    private fun sampleHorizontalDivider(y: Float, xStart: Float, xEnd: Float): Boolean {
        val sampleY = (y * bitmapHeight / pageHeight).toInt().coerceIn(0, bitmapHeight - 1)
        val left = (xStart * bitmapWidth / pageWidth).toInt().coerceIn(0, bitmapWidth - 1)
        val right = (xEnd * bitmapWidth / pageWidth).toInt().coerceIn(left + 1, bitmapWidth)
        val span = right - left
        if (span < MIN_DIVIDER_SPAN_PX) return false
        val sampleCount = min(MAX_SAMPLES, span)
        var dark = 0
        repeat(sampleCount) { index ->
            val x = left + (index * (span - 1) / max(1, sampleCount - 1))
            if (isDark(pixels[sampleY * bitmapWidth + x])) dark++
        }
        return dark.toFloat() / sampleCount >= MIN_DARK_RATIO
    }

    private fun sampleVerticalDivider(x: Float, yStart: Float, yEnd: Float): Boolean {
        val sampleX = (x * bitmapWidth / pageWidth).toInt().coerceIn(0, bitmapWidth - 1)
        val top = (yStart * bitmapHeight / pageHeight).toInt().coerceIn(0, bitmapHeight - 1)
        val bottom = (yEnd * bitmapHeight / pageHeight).toInt().coerceIn(top + 1, bitmapHeight)
        val span = bottom - top
        if (span < MIN_DIVIDER_SPAN_PX) return false
        val sampleCount = min(MAX_SAMPLES, span)
        var dark = 0
        repeat(sampleCount) { index ->
            val y = top + (index * (span - 1) / max(1, sampleCount - 1))
            if (isDark(pixels[y * bitmapWidth + sampleX])) dark++
        }
        return dark.toFloat() / sampleCount >= MIN_DARK_RATIO
    }

    private fun isDark(color: Int): Boolean {
        val luminance = 0.299f * ((color shr 16) and 0xff) +
            0.587f * ((color shr 8) and 0xff) +
            0.114f * (color and 0xff)
        return luminance < DARK_DIVIDER_THRESHOLD
    }

    private companion object {
        const val DARK_DIVIDER_THRESHOLD = 90f
        const val MIN_DARK_RATIO = 0.72f
        const val MIN_DIVIDER_SPAN_PX = 12
        const val MAX_SAMPLES = 128
    }
}
