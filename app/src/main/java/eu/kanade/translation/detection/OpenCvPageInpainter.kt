package eu.kanade.translation.detection

import android.graphics.Bitmap
import android.util.Base64
import eu.kanade.translation.model.PageTranslation
import eu.kanade.translation.model.TranslationBlock
import eu.kanade.translation.model.TranslationRegion
import eu.kanade.translation.model.resolvedCleanupPatches
import eu.kanade.translation.model.sourceRegion
import org.opencv.android.Utils
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Point
import org.opencv.core.Rect as CvRect
import org.opencv.core.Scalar
import org.opencv.imgproc.Imgproc
import org.opencv.photo.Photo
import java.io.ByteArrayOutputStream
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** OpenCV-based local inpainting fallback which stores a small patch per translated block. */
internal object OpenCvPageInpainter {

    fun isEligibleForLocalInpaint(block: TranslationBlock): Boolean =
        AotPageInpainter.needsAotInpaint(block) && block.aotPatchBase64.isNullOrBlank()

    fun inpaintPage(bitmap: Bitmap, page: PageTranslation): Int {
        if (page.blocks.none(::isEligibleForLocalInpaint)) return 0

        val pageWidth = page.imgWidth.takeIf { it > 0f } ?: bitmap.width.toFloat()
        val pageHeight = page.imgHeight.takeIf { it > 0f } ?: bitmap.height.toFloat()
        val scaleX = bitmap.width / pageWidth
        val scaleY = bitmap.height / pageHeight
        val rgba = Mat()
        val rgb = Mat()
        Utils.bitmapToMat(bitmap, rgba)
        try {
            Imgproc.cvtColor(rgba, rgb, Imgproc.COLOR_RGBA2RGB)
            val untranslated = page.blocks.filter { it.translation.isBlank() }
            var count = 0

            page.blocks.filter(::isEligibleForLocalInpaint).forEach { block ->
                runCatching {
                    createInpaintPatch(rgb, bitmap, block, untranslated, pageWidth, pageHeight, scaleX, scaleY)
                }.getOrNull()?.let { patch ->
                    block.aotPatchBase64 = patch.base64
                    block.aotPatchRegion = patch.region
                    count++
                }
            }
            return count
        } finally {
            rgb.release()
            rgba.release()
        }
    }

    private fun createInpaintPatch(
        rgb: Mat,
        bitmap: Bitmap,
        block: TranslationBlock,
        untranslated: List<TranslationBlock>,
        pageWidth: Float,
        pageHeight: Float,
        scaleX: Float,
        scaleY: Float,
    ): InpaintPatch? {
        val cleanupRegions = block.resolvedCleanupPatches(pageWidth, pageHeight).map { it.region }
        if (cleanupRegions.isEmpty()) return null
        val pad = max(8, (block.symHeight * scaleY * 0.5f).toInt()).coerceAtMost(40)
        val left = (floor(cleanupRegions.minOf { it.x } * scaleX).toInt() - pad).coerceIn(0, bitmap.width - 1)
        val top = (floor(cleanupRegions.minOf { it.y } * scaleY).toInt() - pad).coerceIn(0, bitmap.height - 1)
        val right = (ceil(cleanupRegions.maxOf { it.x + it.width } * scaleX).toInt() + pad).coerceIn(left + 1, bitmap.width)
        val bottom = (ceil(cleanupRegions.maxOf { it.y + it.height } * scaleY).toInt() + pad).coerceIn(top + 1, bitmap.height)
        val width = right - left
        val height = bottom - top
        if (width < 3 || height < 3) return null

        val rect = CvRect(left, top, width, height)
        val sourceRoi = Mat(rgb, rect)
        val mask = Mat(height, width, CvType.CV_8UC1, Scalar(0.0))
        val inpainted = Mat()
        val outputRgba = Mat()
        try {
            cleanupRegions.forEach { region ->
                drawRegion(mask, region, left, top, scaleX, scaleY, Scalar(255.0))
            }
            untranslated.forEach { other ->
                other.sourceRegions.ifEmpty { listOf(other.sourceRegion()) }.forEach { region ->
                    drawRegion(mask, region, left, top, scaleX, scaleY, Scalar(0.0))
                }
            }
            if (org.opencv.core.Core.countNonZero(mask) == 0) return null

            Photo.inpaint(sourceRoi, mask, inpainted, INPAINT_RADIUS, Photo.INPAINT_TELEA)
            Imgproc.cvtColor(inpainted, outputRgba, Imgproc.COLOR_RGB2RGBA)
            val patchBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                Utils.matToBitmap(outputRgba, patchBitmap)
                val output = ByteArrayOutputStream()
                val format = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                if (!patchBitmap.compress(format, 92, output)) return null
                return InpaintPatch(
                    base64 = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP),
                    region = TranslationRegion(left / scaleX, top / scaleY, width / scaleX, height / scaleY),
                )
            } finally {
                patchBitmap.recycle()
            }
        } finally {
            outputRgba.release()
            inpainted.release()
            mask.release()
            sourceRoi.release()
        }
    }

    private fun drawRegion(
        mask: Mat,
        region: TranslationRegion,
        left: Int,
        top: Int,
        scaleX: Float,
        scaleY: Float,
        color: Scalar,
    ) {
        val x1 = (floor(region.x * scaleX).toInt() - left).coerceIn(0, mask.cols())
        val y1 = (floor(region.y * scaleY).toInt() - top).coerceIn(0, mask.rows())
        val x2 = (ceil((region.x + region.width) * scaleX).toInt() - left).coerceIn(x1, mask.cols())
        val y2 = (ceil((region.y + region.height) * scaleY).toInt() - top).coerceIn(y1, mask.rows())
        if (x2 > x1 && y2 > y1) {
            Imgproc.rectangle(mask, Point(x1.toDouble(), y1.toDouble()), Point((x2 - 1).toDouble(), (y2 - 1).toDouble()), color, -1)
        }
    }

    private data class InpaintPatch(val base64: String, val region: TranslationRegion)

    private const val INPAINT_RADIUS = 3.0
}
