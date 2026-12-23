package eu.kanade.translation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Base64
import androidx.core.content.res.ResourcesCompat
import eu.kanade.translation.data.TranslationFont
import eu.kanade.translation.detection.DbnetCleanupMask
import eu.kanade.translation.model.AotPatchCleanup
import eu.kanade.translation.model.DbnetMaskCleanup
import eu.kanade.translation.model.LegacyCleanup
import eu.kanade.translation.model.NoCleanup
import eu.kanade.translation.model.PageTranslation
import eu.kanade.translation.model.TranslationBlock
import eu.kanade.translation.model.clamped
import eu.kanade.translation.model.normalizeTranslationText
import eu.kanade.translation.model.resolveCleanup
import eu.kanade.translation.model.resolvedLayoutRegion
import eu.kanade.translation.model.withReliableSourceMetrics
import eu.kanade.translation.model.TranslationLayoutCollisionResolver
import java.io.File
import kotlin.math.abs

/** Rasterizes translated text using the same Yomotsu geometry and cleanup data as the reader. */
internal object TranslatedCbzPageRenderer {

    fun render(
        context: Context,
        sourceFile: File,
        page: PageTranslation,
        font: TranslationFont,
    ): Bitmap? {
        val options = BitmapFactory.Options().apply {
            inMutable = true
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = BitmapFactory.decodeFile(sourceFile.absolutePath, options) ?: return null
        return try {
            val pageWidth = page.imgWidth.takeIf { it.isFinite() && it >= 1f } ?: bitmap.width.toFloat()
            val pageHeight = page.imgHeight.takeIf { it.isFinite() && it >= 1f } ?: bitmap.height.toFloat()
            val canvas = Canvas(bitmap)
            canvas.save()
            canvas.scale(bitmap.width / pageWidth, bitmap.height / pageHeight)

            val translatedBlocks = page.blocks.filter { normalizeTranslationText(it.translation).isNotEmpty() }
            val maskPageValid = DbnetCleanupMask.areValidForPage(
                translatedBlocks.mapNotNull { it.dbnetCleanupMask },
                pageWidth,
                pageHeight,
            )
            translatedBlocks.forEach { block ->
                drawCleanup(canvas, block, pageWidth, pageHeight, maskPageValid)
            }

            val layouts = TranslationLayoutCollisionResolver.computeNonOverlappingLayouts(
                page.blocks,
                pageWidth,
                pageHeight,
            )
            val typeface = ResourcesCompat.getFont(context, font.res) ?: Typeface.DEFAULT_BOLD
            page.blocks.forEachIndexed { index, block ->
                val translatedText = normalizeTranslationText(block.translation)
                if (translatedText.isEmpty()) return@forEachIndexed
                val region = layouts.getOrNull(index) ?: block.resolvedLayoutRegion(pageWidth, pageHeight)
                drawText(canvas, block, translatedText, region.clamped(pageWidth, pageHeight), typeface, context)
            }
            canvas.restore()
            bitmap
        } catch (_: Throwable) {
            bitmap.recycle()
            null
        }
    }

    private fun drawCleanup(
        canvas: Canvas,
        block: TranslationBlock,
        pageWidth: Float,
        pageHeight: Float,
        maskPageValid: Boolean,
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = block.backgroundColor ?: Color.WHITE
            style = Paint.Style.FILL
        }
        if (Color.alpha(paint.color) == 0) return

        when (val cleanup = block.resolveCleanup(pageWidth, pageHeight, maskPageValid)) {
            is LegacyCleanup -> {
                if (block.balloonDetected && !block.layoutCustomized && block.layoutRegion != null) {
                    val layout = block.layoutRegion!!.clamped(pageWidth, pageHeight)
                    val radius = minOf(layout.width, layout.height) * 0.35f
                    canvas.drawRoundRect(layout.toRectF(), radius, radius, paint)
                }
                cleanup.patches.forEach { patch ->
                    val region = patch.region
                    val radius = maxOf(
                        patch.cornerRadius.takeIf(Float::isFinite) ?: 0f,
                        minOf(region.width, region.height) * 0.24f,
                    )
                    canvas.drawRoundRect(region.toRectF(), radius, radius, paint)
                }
            }
            is DbnetMaskCleanup -> {
                val mask = cleanup.mask
                val padding = (pageWidth * 0.003f).coerceAtLeast(2f)
                mask.forEachRun(mask.pageWidth, mask.pageHeight) { y, x, length ->
                    canvas.drawRect(
                        x - padding,
                        y - padding,
                        x + length + padding,
                        y + 1f + padding,
                        paint,
                    )
                }
            }
            is AotPatchCleanup -> {
                val patch = runCatching {
                    val bytes = Base64.decode(cleanup.patchBase64, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }.getOrNull()
                if (patch != null) {
                    canvas.drawBitmap(patch, null, cleanup.region.toRectF(), paint)
                    patch.recycle()
                } else {
                    canvas.drawRect(cleanup.region.toRectF(), paint)
                }
            }
            NoCleanup -> Unit
        }
    }

    private fun drawText(
        canvas: Canvas,
        block: TranslationBlock,
        text: String,
        region: eu.kanade.translation.model.TranslationRegion,
        typeface: Typeface,
        context: Context,
    ) {
        if (region.width < 1f || region.height < 1f) return
        val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
        val sourceSymbolHeight = block.withReliableSourceMetrics().symHeight
        val maximumTextSize = minOf(sourceSymbolHeight * 1.45f, 48f * density).coerceAtLeast(4f * density)
        val minimumTextSize = minOf(2f * density, maximumTextSize)
        val textWidth = (region.width * 0.9f).toInt().coerceAtLeast(1)
        val textHeight = region.height * 0.9f
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.typeface = typeface
            color = block.foregroundColor ?: Color.BLACK
            textAlign = Paint.Align.CENTER
        }

        var textSize = maximumTextSize
        paint.textSize = textSize
        var layout = makeLayout(text, paint, textWidth)
        while (layout.height > textHeight && textSize > minimumTextSize) {
            textSize = (textSize - maxOf(1f, textSize * 0.08f)).coerceAtLeast(minimumTextSize)
            paint.textSize = textSize
            layout = makeLayout(text, paint, textWidth)
        }
        val rotation = block.angle.takeIf { abs(it) in 12f..78f } ?: 0f
        val centerX = region.x + region.width / 2f
        val centerY = region.y + region.height / 2f
        canvas.save()
        if (rotation != 0f) canvas.rotate(rotation, centerX, centerY)
        canvas.clipRect(region.x, region.y, region.x + region.width, region.y + region.height)
        val left = region.x + (region.width - textWidth) / 2f
        val top = region.y + (region.height - layout.height) / 2f
        canvas.translate(left, top)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun makeLayout(text: String, paint: TextPaint, width: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .setLineSpacing(0f, 0.98f)
            .setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NORMAL)
            .build()

    private fun eu.kanade.translation.model.TranslationRegion.toRectF(): RectF =
        RectF(x, y, x + width, y + height)
}
