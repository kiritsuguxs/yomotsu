package eu.kanade.translation.recognizer

import android.graphics.Bitmap
import android.graphics.Color
import eu.kanade.translation.detection.DbnetCleanupMask
import eu.kanade.translation.model.TranslationBlock
import eu.kanade.translation.model.TranslationColors
import eu.kanade.translation.model.TranslationRegion
import eu.kanade.translation.model.clamped
import eu.kanade.translation.model.defaultCleanupRegion
import eu.kanade.translation.model.defaultLayoutRegion
import eu.kanade.translation.model.inset
import eu.kanade.translation.model.sourceRegion
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class SpeechBubbleAnalysis(
    val cleanupRegion: TranslationRegion,
    val layoutRegion: TranslationRegion,
    val backgroundColor: Int?,
    val foregroundColor: Int? = null,
    val balloonDetected: Boolean = false,
    val regionType: String? = null,
    val contourLeftFractions: List<Float> = emptyList(),
    val contourRightFractions: List<Float> = emptyList(),
    val cleanupMask: DbnetCleanupMask? = null,
    val balloonInstanceRegions: List<TranslationRegion> = emptyList(),
    val balloonInstanceKeys: List<String> = emptyList(),
)

class SpeechBubbleAnalyzer(
    private val bitmap: Bitmap,
    private val pageWidth: Int,
    private val pageHeight: Int,
    textRegions: List<TranslationRegion> = emptyList(),
    private val bubblePopMask: BubblePopMask? = null,
    private val useBubblePopCleanupMask: Boolean = true,
    private val bubblePopInstanceScope: String = "page",
) {
    private var yoloBubbleMap: YoloBubbleMap? = null

    internal fun setYoloBubbleMap(map: YoloBubbleMap?) {
        yoloBubbleMap = map
    }

    private val scaleX = bitmap.width / pageWidth.coerceAtLeast(1).toFloat()
    private val scaleY = bitmap.height / pageHeight.coerceAtLeast(1).toFloat()
    private val pixels = IntArray(bitmap.width * bitmap.height).apply { bitmap.getPixels(this, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height) }
    // Original OCR footprints, before grouping. A neighboring line of lettering
    // is not a balloon outline, but the space between the footprints still is
    // inspected normally so separate balloons cannot join through this mask.
    private val textBounds = textRegions.map {
        intArrayOf(toBitmapX(it.x), toBitmapY(it.y), toBitmapX(it.x + it.width), toBitmapY(it.y + it.height))
    }
    private val safeTextBoundsByColor = mutableMapOf<Int, List<IntArray>>()

    private data class BalloonLayoutDetection(
        val layoutRegion: TranslationRegion,
        val separatedLobeRegion: TranslationRegion? = null,
    )

    fun analyze(block: TranslationBlock): SpeechBubbleAnalysis {
        val cleanup = block.defaultCleanupRegion(pageWidth.toFloat(), pageHeight.toFloat())
        val fallbackLayout = block.defaultLayoutRegion(pageWidth.toFloat(), pageHeight.toFloat())
        val backgroundSample = sampleBackgroundColor(block)
        val detectedBalloon = backgroundSample?.takeIf { it.confidence >= MIN_DETECTION_CONFIDENCE }
            ?.let { detectBalloonInterior(block, it.color) }
        val overlayColor = backgroundSample?.takeIf { it.confidence >= MIN_OVERLAY_CONFIDENCE }?.color
        val originalSources = block.sourceRegions.ifEmpty { listOf(block.sourceRegion()) }
        val yoloMatches = originalSources.mapNotNull { source -> yoloBubbleMap?.match(source) }
        // YOLO's region is a detector box used to associate OCR fragments with
        // a balloon instance. It is not a safe text layout: a box can span the
        // pinched gap or both lobes of a connected balloon. Keep layout sizing
        // on the contour-aware detector and use the OCR fallback otherwise.
        val detectedLayout = detectedBalloon?.layoutRegion
        val balloonInstanceRegions = buildList<TranslationRegion> {
            detectedBalloon?.separatedLobeRegion?.let(::add)
            originalSources.forEach { source ->
                bubblePopMask?.instanceRegion(source, pageWidth, pageHeight)?.let(::add)
            }
            yoloMatches.forEach { match -> add(match.region) }
        }.distinct()
        val bubblePopInstanceKeys = originalSources.mapNotNull { source ->
            bubblePopMask?.instanceId(source, pageWidth, pageHeight)?.let { instanceId ->
                "$bubblePopInstanceScope|$instanceId"
            }
        }.distinct()
        val yoloInstanceKeys = yoloMatches.map { match ->
            "$bubblePopInstanceScope|yolo|${match.instanceId}"
        }.distinct()
        val balloonInstanceKeys = (bubblePopInstanceKeys + yoloInstanceKeys).distinct()
        val bubblePopConfirmed = originalSources.any { source ->
            bubblePopMask?.contains(source, pageWidth, pageHeight) == true
        }
        val yoloConfirmed = yoloMatches.isNotEmpty()
        val resolvedFallbackLayout = if (detectedLayout == null && overlayColor != null) {
            constrainToVisibleBoundary(fallbackLayout, block.sourceRegion(), overlayColor, originalSources)
        } else {
            fallbackLayout
        }
        return SpeechBubbleAnalysis(
            cleanupRegion = overlayColor?.let {
                constrainToVisibleBoundary(cleanup, block.sourceRegion(), it, containSource = true)
            } ?: cleanup,
            layoutRegion = (detectedLayout ?: resolvedFallbackLayout).clamped(pageWidth.toFloat(), pageHeight.toFloat()),
            backgroundColor = overlayColor,
            foregroundColor = overlayColor?.let(TranslationColors::contrastingForeground) ?: Color.BLACK,
            balloonDetected = detectedLayout != null || bubblePopConfirmed || yoloConfirmed || balloonInstanceRegions.isNotEmpty() || balloonInstanceKeys.isNotEmpty(),
            regionType = if (detectedLayout != null || bubblePopConfirmed || yoloConfirmed || balloonInstanceRegions.isNotEmpty() || balloonInstanceKeys.isNotEmpty()) "balloon" else "text",
            cleanupMask = if (useBubblePopCleanupMask && bubblePopConfirmed && overlayColor != null) {
                buildBubbleCleanupMask(originalSources, overlayColor)
            } else {
                null
            },
            balloonInstanceRegions = balloonInstanceRegions,
            balloonInstanceKeys = balloonInstanceKeys,
        )
    }

    private fun buildBubbleCleanupMask(
        sources: List<TranslationRegion>,
        backgroundColor: Int,
    ): DbnetCleanupMask? {
        if (pageWidth <= 0 || pageHeight <= 0 || bitmap.isRecycled) return null
        val rangesByRow = sortedMapOf<Int, MutableList<Pair<Int, Int>>>()
        var scannedPixels = 0L
        var textPixels = 0L

        for (source in sources) {
            val left = (source.x * scaleX).roundToInt().coerceIn(0, bitmap.width)
            val top = (source.y * scaleY).roundToInt().coerceIn(0, bitmap.height)
            val right = ((source.x + source.width) * scaleX).roundToInt().coerceIn(0, bitmap.width)
            val bottom = ((source.y + source.height) * scaleY).roundToInt().coerceIn(0, bitmap.height)
            if (right <= left || bottom <= top) continue
            scannedPixels += (right - left).toLong() * (bottom - top).toLong()
            if (scannedPixels > MAX_BUBBLE_MASK_SCAN_PIXELS) return null

            for (bitmapY in top until bottom) {
                var runStart = -1
                val rowOffset = bitmapY * bitmap.width
                for (bitmapX in left until right) {
                    val pixel = pixels[rowOffset + bitmapX]
                    val isTextPixel = Color.alpha(pixel) >= MIN_ALPHA &&
                        (colorDistanceSquared(pixel, backgroundColor) >= MIN_CLEANUP_COLOR_DISTANCE_SQUARED ||
                            abs(luminance(pixel) - luminance(backgroundColor)) >= MIN_CLEANUP_LUMINANCE_DELTA)
                    if (isTextPixel) {
                        if (runStart < 0) runStart = bitmapX
                        textPixels++
                    } else if (runStart >= 0) {
                        addPageMaskRun(rangesByRow, bitmapY, runStart, bitmapX)
                        runStart = -1
                    }
                }
                if (runStart >= 0) addPageMaskRun(rangesByRow, bitmapY, runStart, right)
            }
        }

        if (textPixels < MIN_BUBBLE_MASK_PIXELS || rangesByRow.isEmpty()) return null
        val encodedRuns = ArrayList<Int>()
        var erasedPixels = 0L
        for ((y, intervals) in rangesByRow) {
            intervals.sortBy { it.first }
            var start = -1
            var end = -1
            for ((nextStartRaw, nextEndRaw) in intervals) {
                val nextStart = nextStartRaw.coerceIn(0, pageWidth)
                val nextEnd = nextEndRaw.coerceIn(nextStart, pageWidth)
                if (nextEnd <= nextStart) continue
                if (start < 0) {
                    start = nextStart
                    end = nextEnd
                } else if (nextStart <= end) {
                    end = maxOf(end, nextEnd)
                } else {
                    val length = end - start
                    encodedRuns += y
                    encodedRuns += start
                    encodedRuns += length
                    erasedPixels += length
                    if (encodedRuns.size / 3 > DbnetCleanupMask.MAX_RUNS ||
                        erasedPixels > DbnetCleanupMask.MAX_ERASED_PIXELS
                    ) return null
                    start = nextStart
                    end = nextEnd
                }
            }
            if (start >= 0 && end > start) {
                val length = end - start
                encodedRuns += y
                encodedRuns += start
                encodedRuns += length
                erasedPixels += length
                if (encodedRuns.size / 3 > DbnetCleanupMask.MAX_RUNS ||
                    erasedPixels > DbnetCleanupMask.MAX_ERASED_PIXELS
                ) return null
            }
        }
        if (encodedRuns.isEmpty()) return null
        val mask = DbnetCleanupMask.fromRuns(pageWidth, pageHeight, encodedRuns.toIntArray())
        return mask.takeIf { it.forEachRun(pageWidth, pageHeight) { _, _, _ -> } }
    }

    private fun addPageMaskRun(
        rangesByRow: MutableMap<Int, MutableList<Pair<Int, Int>>>,
        bitmapY: Int,
        bitmapStartX: Int,
        bitmapEndX: Int,
    ) {
        val row = (bitmapY / scaleY.coerceAtLeast(0.0001f)).toInt().coerceIn(0, pageHeight - 1)
        val start = floor(bitmapStartX / scaleX.coerceAtLeast(0.0001f)).toInt().coerceIn(0, pageWidth)
        val end = ceil(bitmapEndX / scaleX.coerceAtLeast(0.0001f)).toInt().coerceIn(start, pageWidth)
        if (end > start) rangesByRow.getOrPut(row) { mutableListOf() }.add(start to end)
    }

    private fun sampleBackgroundColor(block: TranslationBlock): BackgroundSample? {
        val samples = mutableListOf<Int>()
        val horizontal = mutableListOf<Int>()
        val vertical = mutableListOf<Int>()
        sampleRing(
            samples, block.sourceRegion(),
            max(2, (block.symWidth * scaleX * 0.65f).roundToInt()),
            max(2, (block.symHeight * scaleY * 0.65f).roundToInt()),
            horizontal, vertical,
        )
        val outer = dominantBackground(samples)
        val nearby = mutableListOf<Int>()
        for (source in block.sourceRegions.ifEmpty { listOf(block.sourceRegion()) }) {
            for (margin in 1..2) sampleRing(nearby, source, margin, margin)
        }
        val dominantNearby = dominantBackground(nearby)

        // Preserve established samples supported on both axes. A nearby collar
        // alone can be a tight caption outline rather than its background.
        // However, on spiky shout balloons over dark panels, the outer 0.65*symHeight
        // ring can step past the jagged contour onto the black panel while the interior
        // between glyphs is bright white. Reject dark outer samples contradicted by
        // bright nearby/interior evidence without affecting real dark balloons.
        if (outer != null && hasColorSupport(horizontal, outer.color) && hasColorSupport(vertical, outer.color)) {
            if (luminance(outer.color) < DARK_OUTER_LUMINANCE_THRESHOLD) {
                if (dominantNearby != null &&
                    dominantNearby.confidence >= MIN_BACKGROUND_RATIO &&
                    luminance(dominantNearby.color) >= BRIGHT_INTERIOR_MIN_LUMINANCE &&
                    !colorsMatch(dominantNearby.color, outer.color)
                ) {
                    return dominantNearby
                }
                val brightInterior = sampleBrightInterior(block, nearby, outer.color)
                if (brightInterior != null) return brightInterior
            }
            return outer
        }

        // Peer OCR lines can mask the inner samples, leaving only lateral page
        // color outside the balloon. Recover evidence close to each ORIGINAL
        // source; the enclosing paragraph corners can also cross the contour.
        val sampledNearby = dominantNearby?.takeIf { it.confidence >= MIN_BACKGROUND_RATIO } ?: outer
        if (sampledNearby != null) {
            if (luminance(sampledNearby.color) < DARK_OUTER_LUMINANCE_THRESHOLD) {
                val brightInterior = sampleBrightInterior(block, nearby, sampledNearby.color)
                if (brightInterior != null) return brightInterior
            }
            return sampledNearby
        }

        // Fallback for shout/jagged balloons where outer ring hits dark contour spikes:
        // Sample non-text interior pixels between glyphs inside the bounding box.
        return sampleBrightInterior(block, nearby = emptyList(), darkCandidate = null, minRatio = 0.40f)
    }

    private fun sampleBrightInterior(
        block: TranslationBlock,
        nearby: List<Int>,
        darkCandidate: Int?,
        minRatio: Float = MIN_INTERIOR_BRIGHT_RATIO,
    ): BackgroundSample? {
        val bright = mutableListOf<Int>()
        var totalSamples = 0
        for (source in block.sourceRegions.ifEmpty { listOf(block.sourceRegion()) }) {
            val left = toBitmapX(source.x)
            val right = toBitmapX(source.x + source.width)
            val top = toBitmapY(source.y)
            val bottom = toBitmapY(source.y + source.height)
            if (right <= left || bottom <= top) continue
            val stepX = maxOf(1, (right - left) / 12)
            val stepY = maxOf(1, (bottom - top) / 12)
            for (y in top..bottom step stepY) {
                for (x in left..right step stepX) {
                    if (x in 0 until bitmap.width && y in 0 until bitmap.height) {
                        val pixel = pixels[y * bitmap.width + x]
                        if (Color.alpha(pixel) < MIN_ALPHA) continue
                        totalSamples++
                        if (luminance(pixel) >= BRIGHT_INTERIOR_MIN_LUMINANCE) {
                            bright.add(pixel)
                        }
                    }
                }
            }
        }
        if (totalSamples < MIN_COLOR_SAMPLES) return null
        val brightRatio = bright.size / totalSamples.toFloat()
        if (darkCandidate != null) {
            val nearbySupportsDark = nearby.size >= MIN_COLOR_SAMPLES &&
                nearby.count { colorsMatch(it, darkCandidate) } / nearby.size.toFloat() >= DARK_NEARBY_CONFIRM_RATIO
            if (nearbySupportsDark && brightRatio < STRONG_INTERIOR_BRIGHT_RATIO) return null
        }
        if (brightRatio < minRatio) return null
        val dominantBright = dominantBackground(bright) ?: return null
        if (darkCandidate != null && colorsMatch(dominantBright.color, darkCandidate)) return null
        return dominantBright.copy(confidence = maxOf(dominantBright.confidence, brightRatio))
    }

    private fun hasColorSupport(samples: List<Int>, color: Int): Boolean =
        samples.size >= MIN_COLOR_SAMPLES && samples.count { colorsMatch(it, color) } / samples.size.toFloat() >= MIN_BACKGROUND_RATIO

    private fun sampleRing(
        samples: MutableList<Int>, source: TranslationRegion, marginX: Int, marginY: Int,
        horizontal: MutableList<Int>? = null, vertical: MutableList<Int>? = null,
    ) {
        val left = toBitmapX(source.x); val right = toBitmapX(source.x + source.width)
        val top = toBitmapY(source.y); val bottom = toBitmapY(source.y + source.height)
        repeat(LINE_SAMPLE_COUNT) { index ->
            val fraction = index / (LINE_SAMPLE_COUNT - 1f); val x = lerp(left, right, fraction); val y = lerp(top, bottom, fraction)
            addPixel(samples, x, top - marginY)?.let { horizontal?.add(it) }
            addPixel(samples, x, bottom + marginY)?.let { horizontal?.add(it) }
            addPixel(samples, left - marginX, y)?.let { vertical?.add(it) }
            addPixel(samples, right + marginX, y)?.let { vertical?.add(it) }
        }
        // Corners still contribute to the original color cluster, but cannot
        // stand in for a missing axis after neighboring OCR samples are removed.
        addPixel(samples, left - marginX, top - marginY); addPixel(samples, right + marginX, top - marginY); addPixel(samples, left - marginX, bottom + marginY); addPixel(samples, right + marginX, bottom + marginY)
    }

    private fun dominantBackground(samples: List<Int>): BackgroundSample? {
        if (samples.size < MIN_COLOR_SAMPLES) return null
        val dominantBucket = samples.groupBy(::colorBucket).maxByOrNull { it.value.size }?.value.orEmpty()
        if (dominantBucket.size < MIN_DOMINANT_SAMPLES) return null
        val seed = Color.rgb(dominantBucket.map { Color.red(it) }.median(), dominantBucket.map { Color.green(it) }.median(), dominantBucket.map { Color.blue(it) }.median())
        val backgroundSamples = samples.filter { colorDistanceSquared(it, seed) <= MAX_CLUSTER_DISTANCE_SQUARED }
        if (backgroundSamples.size < MIN_DOMINANT_SAMPLES) return null
        val color = Color.rgb(backgroundSamples.map { Color.red(it) }.median(), backgroundSamples.map { Color.green(it) }.median(), backgroundSamples.map { Color.blue(it) }.median())
        return BackgroundSample(color, backgroundSamples.size / samples.size.toFloat())
    }

    private fun detectBalloonInterior(block: TranslationBlock, backgroundColor: Int): BalloonLayoutDetection? {
        val source = block.sourceRegion()
        val sourceLeft = toBitmapX(source.x); val sourceRight = toBitmapX(source.x + source.width); val sourceTop = toBitmapY(source.y); val sourceBottom = toBitmapY(source.y + source.height)
        val horizontalReach = maxOf(block.width * 1.6f, block.symWidth * 14f, pageWidth * 0.32f)
        val verticalReach = maxOf(block.height * 1.8f, block.symHeight * BALLOON_VERTICAL_REACH_IN_GLYPHS)
        val left = scanAxis(sourceLeft - 1, toBitmapX(source.x - horizontalReach), -1, bitmap.width - 1) { verticalMatchRatio(it, sourceTop, sourceBottom, backgroundColor) }
        val right = scanAxis(sourceRight + 1, toBitmapX(source.x + source.width + horizontalReach), 1, bitmap.width - 1) { verticalMatchRatio(it, sourceTop, sourceBottom, backgroundColor) }
        val top = scanAxis(sourceTop - 1, toBitmapY(source.y - verticalReach), -1, bitmap.height - 1) { horizontalMatchRatio(it, sourceLeft, sourceRight, backgroundColor) }
        val bottom = scanAxis(sourceBottom + 1, toBitmapY(source.y + source.height + verticalReach), 1, bitmap.height - 1) { horizontalMatchRatio(it, sourceLeft, sourceRight, backgroundColor) }
        if (listOf(left, right, top, bottom).count(ScanResult::foundBoundary) < MIN_REQUIRED_BOUNDARIES) return null
        val fallback = block.defaultLayoutRegion(pageWidth.toFloat(), pageHeight.toFloat())
        val fallbackLeft = toBitmapX(fallback.x); val fallbackRight = toBitmapX(fallback.x + fallback.width); val fallbackTop = toBitmapY(fallback.y); val fallbackBottom = toBitmapY(fallback.y + fallback.height)
        val mirroredLeft = (sourceLeft - (right.lastMatch - sourceRight).coerceAtLeast(0)).coerceIn(0, bitmap.width - 1)
        val mirroredRight = (sourceRight + (sourceLeft - left.lastMatch).coerceAtLeast(0)).coerceIn(0, bitmap.width - 1)
        val mirroredTop = (sourceTop - (bottom.lastMatch - sourceBottom).coerceAtLeast(0)).coerceIn(0, bitmap.height - 1)
        val mirroredBottom = (sourceBottom + (sourceTop - top.lastMatch).coerceAtLeast(0)).coerceIn(0, bitmap.height - 1)
        val detectedLeft = when { left.foundBoundary -> left.lastMatch; right.foundBoundary -> minOf(fallbackLeft, mirroredLeft); else -> fallbackLeft }
        val detectedRight = when { right.foundBoundary -> right.lastMatch; left.foundBoundary -> maxOf(fallbackRight, mirroredRight); else -> fallbackRight }
        val detectedTop = when { top.foundBoundary -> top.lastMatch; bottom.foundBoundary -> minOf(fallbackTop, mirroredTop); else -> fallbackTop }
        val detectedBottom = when { bottom.foundBoundary -> bottom.lastMatch; top.foundBoundary -> maxOf(fallbackBottom, mirroredBottom); else -> fallbackBottom }
        val detected = TranslationRegion(fromBitmapX(detectedLeft), fromBitmapY(detectedTop), fromBitmapX(detectedRight) - fromBitmapX(detectedLeft), fromBitmapY(detectedBottom) - fromBitmapY(detectedTop)).clamped(pageWidth.toFloat(), pageHeight.toFloat())
        if (detected.width < source.width || detected.height < source.height) return null
        if (!SpeechBubbleSizePolicy.accepts(source.width, source.height, detected.width, detected.height)) return null

        // A rectangle inset by ~(1 - 1/sqrt(2))/2 on EACH SIDE is the largest
        // centered rectangle whose corners stay inside an ellipse. Use that
        // only for rounded detected balloons; ordinary wide/tall balloons keep
        // the established conservative inset so existing paragraph fit is not
        // globally reduced.
        val aspect = detected.width / detected.height.coerceAtLeast(1f)
        val rounded = aspect in ROUNDED_SAFE_LAYOUT_MIN_ASPECT..ROUNDED_SAFE_LAYOUT_MAX_ASPECT ||
            hasCurvedOuterCorners(
                left = detectedLeft,
                right = detectedRight,
                top = detectedTop,
                bottom = detectedBottom,
                backgroundColor = backgroundColor,
            )
        val horizontalRatio = if (rounded) ROUNDED_SAFE_LAYOUT_INSET_RATIO else BALLOON_HORIZONTAL_INSET_RATIO
        val verticalRatio = if (rounded) ROUNDED_SAFE_LAYOUT_INSET_RATIO else BALLOON_VERTICAL_INSET_RATIO
        val safeLayout = detected.inset(
            horizontalInset = max(block.symWidth * 0.65f, detected.width * horizontalRatio),
            verticalInset = max(block.symHeight * 0.55f, detected.height * verticalRatio),
        )
        val minimumWidth = max(block.symWidth * 2.5f, source.width * MIN_SOURCE_DIMENSION_RATIO)
        val minimumHeight = max(block.symHeight * 2f, source.height * MIN_SOURCE_DIMENSION_RATIO)
        if (safeLayout.width < minimumWidth || safeLayout.height < minimumHeight) return null
        val originalSources = block.sourceRegions.ifEmpty { listOf(source) }
        // Once accepted, keep the measured contour even if pixel rounding makes
        // it fractionally smaller. Falling back would expand outside this balloon.
        val constrainedLayout = constrainToVisibleBoundary(safeLayout, source, backgroundColor, originalSources)
        if (!isUniformBalloonInterior(constrainedLayout, originalSources, backgroundColor)) return null
        val separatedLobe = splitConnectedBalloonAtPinch(block, constrainedLayout, backgroundColor)
        return BalloonLayoutDetection(
            layoutRegion = separatedLobe ?: constrainedLayout,
            separatedLobeRegion = separatedLobe,
        )
    }

    /**
     * Separates adjacent balloon interiors connected through a narrow waist.
     * The existing detector still decides whether a region is a balloon; this
     * only narrows its text layout after a strong geometric split.
     */
    private fun splitConnectedBalloonAtPinch(
        block: TranslationBlock,
        region: TranslationRegion,
        backgroundColor: Int,
    ): TranslationRegion? {
        val left = toBitmapX(region.x)
        val right = toBitmapX(region.x + region.width)
        val top = toBitmapY(region.y)
        val bottom = toBitmapY(region.y + region.height)
        val width = (right - left + 1).coerceAtLeast(1)
        val height = (bottom - top + 1).coerceAtLeast(1)
        val areaLong = width.toLong() * height
        if (width < 10 || height < 10 ||
            max(width, height) > MAX_BALLOON_PINCH_DIMENSION ||
            areaLong > MAX_BALLOON_PINCH_PIXELS
        ) return null
        val area = areaLong.toInt()

        val sources = block.sourceRegions.ifEmpty { listOf(block.sourceRegion()) }
        val sourceBounds = sources.map {
            intArrayOf(toBitmapX(it.x), toBitmapY(it.y), toBitmapX(it.x + it.width), toBitmapY(it.y + it.height))
        }
        val sourceLeft = sourceBounds.minOf { it[0] }
        val sourceRight = sourceBounds.maxOf { it[2] }
        val sourceTop = sourceBounds.minOf { it[1] }
        val sourceBottom = sourceBounds.maxOf { it[3] }
        if (sourceRight < left || sourceLeft > right || sourceBottom < top || sourceTop > bottom) return null

        val srcX0 = (sourceLeft - left).coerceIn(0, width - 1)
        val srcX1 = (sourceRight - left).coerceIn(srcX0, width - 1)
        val srcY0 = (sourceTop - top).coerceIn(0, height - 1)
        val srcY1 = (sourceBottom - top).coerceIn(srcY0, height - 1)
        val ownCenterX = (srcX0 + srcX1) * 0.5f
        val ownCenterY = (srcY0 + srcY1) * 0.5f

        data class PeerCandidate(val x: Float, val y: Float, val distance: Float)
        val peerMinDistance = max(8f, (srcY1 - srcY0) * 0.25f)
        val peerCandidates = textBounds.mapNotNull { peer ->
            val peerLeft = peer[0] - left
            val peerTop = peer[1] - top
            val peerRight = peer[2] - left
            val peerBottom = peer[3] - top
            if (peerRight < 0 || peerBottom < 0 || peerLeft >= width || peerTop >= height) return@mapNotNull null

            val overlapsOwnText = sourceBounds.any { own ->
                val ownLeft = own[0] - left - 4
                val ownTop = own[1] - top - 4
                val ownRight = own[2] - left + 4
                val ownBottom = own[3] - top + 4
                peerLeft <= ownRight && peerRight >= ownLeft && peerTop <= ownBottom && peerBottom >= ownTop
            }
            if (overlapsOwnText) return@mapNotNull null

            val centerX = (peerLeft + peerRight) * 0.5f
            val centerY = (peerTop + peerBottom) * 0.5f
            if (centerX < 0f || centerX > width - 1f || centerY < 0f || centerY > height - 1f) return@mapNotNull null
            val dx = centerX - ownCenterX
            val dy = centerY - ownCenterY
            val distance = sqrt(dx * dx + dy * dy)
            if (distance < peerMinDistance || distance <= 0f) return@mapNotNull null
            PeerCandidate(centerX, centerY, distance)
        }.sortedBy { it.distance }
        // Nearby OCR lines usually belong to the same dialogue. Keep the local
        // contour checks, but also inspect the farthest text in the detected
        // balloon: it may belong to a second lobe joined at a waist.
        val nearestPeers = peerCandidates.take(MAX_BALLOON_PINCH_PEERS)
        val farthestPeer = peerCandidates.lastOrNull()
        val peers = if (farthestPeer != null && farthestPeer !in nearestPeers) {
            nearestPeers + farthestPeer
        } else {
            nearestPeers
        }
        if (peers.isEmpty()) return null

        val clear = BooleanArray(area)
        for (y in 0 until height) {
            val bitmapRow = (top + y) * bitmap.width + left
            val rowOffset = y * width
            for (x in 0 until width) {
                clear[rowOffset + x] = colorsMatch(pixels[bitmapRow + x], backgroundColor)
            }
        }
        fun markBounds(bounds: IntArray) {
            if (bounds[2] < left || bounds[0] > right || bounds[3] < top || bounds[1] > bottom) return
            val x0 = (bounds[0] - left).coerceIn(0, width - 1)
            val x1 = (bounds[2] - left).coerceIn(x0, width - 1)
            val y0 = (bounds[1] - top).coerceIn(0, height - 1)
            val y1 = (bounds[3] - top).coerceIn(y0, height - 1)
            for (y in y0..y1) {
                val rowOffset = y * width
                for (x in x0..x1) clear[rowOffset + x] = true
            }
        }
        sourceBounds.forEach(::markBounds)
        safeTextBoundsForColor(backgroundColor).forEach(::markBounds)

        val connected = BooleanArray(area)
        val queue = IntArray(area)
        var head = 0
        var tail = 0
        fun enqueueConnected(x: Int, y: Int) {
            if (x !in 0 until width || y !in 0 until height) return
            val index = y * width + x
            if (clear[index] && !connected[index]) {
                connected[index] = true
                queue[tail++] = index
            }
        }
        for (bounds in sourceBounds) {
            val x0 = (bounds[0] - left).coerceIn(0, width - 1)
            val x1 = (bounds[2] - left).coerceIn(x0, width - 1)
            val y0 = (bounds[1] - top).coerceIn(0, height - 1)
            val y1 = (bounds[3] - top).coerceIn(y0, height - 1)
            enqueueConnected((x0 + x1) / 2, (y0 + y1) / 2)
            val stepX = max(1, (x1 - x0) / 4)
            val stepY = max(1, (y1 - y0) / 4)
            for (y in y0..y1 step stepY) {
                for (x in x0..x1 step stepX) enqueueConnected(x, y)
            }
        }
        if (tail == 0) return null
        while (head < tail) {
            val index = queue[head++]
            val x = index % width
            val y = index / width
            enqueueConnected(x - 1, y)
            enqueueConnected(x + 1, y)
            enqueueConnected(x, y - 1)
            enqueueConnected(x, y + 1)
        }

        val connectedPeers = peers.filter { peer ->
            connected[peer.y.roundToInt() * width + peer.x.roundToInt()]
        }
        if (connectedPeers.isEmpty()) return null

        data class PinchCut(val x: Float, val y: Float, val directionX: Float, val directionY: Float)
        val cuts = mutableListOf<PinchCut>()
        val cutPeers = mutableListOf<Pair<Float, Float>>()
        val maxReach = max(width, height)
        val steps = 24

        for (peer in connectedPeers) {
            val dx = peer.x - ownCenterX
            val dy = peer.y - ownCenterY
            val directionX = dx / peer.distance
            val directionY = dy / peer.distance
            val normalX = -directionY
            val normalY = directionX
            val chords = IntArray(steps + 1)
            for (step in 0..steps) {
                val fraction = step / steps.toFloat()
                val midX = ownCenterX + dx * fraction
                val midY = ownCenterY + dy * fraction
                var positiveSpan = 0
                for (offset in 1..maxReach) {
                    val x = (midX + normalX * offset).roundToInt()
                    val y = (midY + normalY * offset).roundToInt()
                    if (x !in 0 until width || y !in 0 until height || !connected[y * width + x]) break
                    positiveSpan++
                }
                var negativeSpan = 0
                for (offset in 1..maxReach) {
                    val x = (midX - normalX * offset).roundToInt()
                    val y = (midY - normalY * offset).roundToInt()
                    if (x !in 0 until width || y !in 0 until height || !connected[y * width + x]) break
                    negativeSpan++
                }
                val centerX = midX.roundToInt().coerceIn(0, width - 1)
                val centerY = midY.roundToInt().coerceIn(0, height - 1)
                chords[step] = if (connected[centerY * width + centerX]) positiveSpan + negativeSpan + 1 else 0
            }

            val ownLobeWidth = (0..5).maxOf { chords[it] }
            val peerLobeWidth = (19..24).maxOf { chords[it] }
            var narrowestIndex = -1
            var narrowestWidth = Int.MAX_VALUE
            for (step in 4..20) {
                if (chords[step] < narrowestWidth) {
                    narrowestWidth = chords[step]
                    narrowestIndex = step
                }
            }
            val smallerLobeWidth = minOf(ownLobeWidth, peerLobeWidth)
            if (narrowestIndex in 4..20 &&
                narrowestWidth > 0 &&
                smallerLobeWidth > 0 &&
                narrowestWidth <= smallerLobeWidth * 0.72f &&
                ownLobeWidth >= narrowestWidth * 1.28f &&
                peerLobeWidth >= narrowestWidth * 1.28f
            ) {
                val fraction = narrowestIndex / steps.toFloat()
                cuts += PinchCut(
                    x = ownCenterX + dx * fraction,
                    y = ownCenterY + dy * fraction,
                    directionX = directionX,
                    directionY = directionY,
                )
                cutPeers += peer.x to peer.y
            }
        }
        if (cuts.isEmpty()) return null

        val isolated = BooleanArray(area)
        head = 0
        tail = 0
        fun enqueueIsolated(x: Int, y: Int) {
            if (x !in 0 until width || y !in 0 until height) return
            val index = y * width + x
            if (!clear[index] || isolated[index]) return
            if (cuts.any { cut ->
                    (x - cut.x) * cut.directionX + (y - cut.y) * cut.directionY > 0f
                }
            ) return
            isolated[index] = true
            queue[tail++] = index
        }
        for (bounds in sourceBounds) {
            val x0 = (bounds[0] - left).coerceIn(0, width - 1)
            val x1 = (bounds[2] - left).coerceIn(x0, width - 1)
            val y0 = (bounds[1] - top).coerceIn(0, height - 1)
            val y1 = (bounds[3] - top).coerceIn(y0, height - 1)
            enqueueIsolated((x0 + x1) / 2, (y0 + y1) / 2)
            val stepX = max(1, (x1 - x0) / 4)
            val stepY = max(1, (y1 - y0) / 4)
            for (y in y0..y1 step stepY) {
                for (x in x0..x1 step stepX) enqueueIsolated(x, y)
            }
        }
        if (tail == 0) return null
        while (head < tail) {
            val index = queue[head++]
            val x = index % width
            val y = index / width
            enqueueIsolated(x - 1, y)
            enqueueIsolated(x + 1, y)
            enqueueIsolated(x, y - 1)
            enqueueIsolated(x, y + 1)
        }
        if (tail < 16) return null

        var minX = width
        var maxX = -1
        var minY = height
        var maxY = -1
        for (index in isolated.indices) {
            if (!isolated[index]) continue
            val x = index % width
            val y = index / width
            minX = minOf(minX, x)
            maxX = maxOf(maxX, x)
            minY = minOf(minY, y)
            maxY = maxOf(maxY, y)
        }
        if (maxX < minX || maxY < minY) return null

        val source = block.sourceRegion()
        val cropLeft = fromBitmapX(left + minX)
        val cropRight = fromBitmapX(left + maxX + 1)
        val cropTop = fromBitmapY(top + minY)
        val cropBottom = fromBitmapY(top + maxY + 1)
        val segmented = TranslationRegion(
            x = cropLeft,
            y = cropTop,
            width = (cropRight - cropLeft).coerceAtLeast(4f),
            height = (cropBottom - cropTop).coerceAtLeast(4f),
        ).clamped(pageWidth.toFloat(), pageHeight.toFloat())
        if (segmented.x > source.x + 1f ||
            segmented.y > source.y + 1f ||
            segmented.x + segmented.width < source.x + source.width - 1f ||
            segmented.y + segmented.height < source.y + source.height - 1f
        ) return null
        if (segmented.width < max(6f, source.width * 0.85f) ||
            segmented.height < max(6f, source.height * 0.85f)
        ) return null
        val originalArea = (region.width * region.height).coerceAtLeast(1f)
        if (segmented.width * segmented.height >= originalArea * 0.98f) return null
        if (cutPeers.any { (peerX, peerY) ->
                val x = fromBitmapX(left + peerX.roundToInt())
                val y = fromBitmapY(top + peerY.roundToInt())
                x in segmented.x..(segmented.x + segmented.width) &&
                    y in segmented.y..(segmented.y + segmented.height)
            }
        ) return null
        return segmented
    }

    private fun hasCurvedOuterCorners(
        left: Int,
        right: Int,
        top: Int,
        bottom: Int,
        backgroundColor: Int,
    ): Boolean {
        val w = right - left
        val h = bottom - top
        if (w < 10 || h < 10) return false
        val cornerSigns = arrayOf(
            intArrayOf(1, 1, left, top),
            intArrayOf(-1, 1, right, top),
            intArrayOf(1, -1, left, bottom),
            intArrayOf(-1, -1, right, bottom),
        )
        var curvedCorners = 0
        for (corner in cornerSigns) {
            val sx = corner[0]
            val sy = corner[1]
            val ox = corner[2]
            val oy = corner[3]
            var blocked = false
            for (step in 0..10) {
                val frac = 0.025f + step * 0.015f
                val cx = (ox + sx * (w * frac).roundToInt()).coerceIn(0, bitmap.width - 1)
                val cy = (oy + sy * (h * frac).roundToInt()).coerceIn(0, bitmap.height - 1)
                if (!isTextPixel(cx, cy, backgroundColor) && !colorsMatch(getPixel(cx, cy), backgroundColor)) {
                    blocked = true
                    break
                }
            }
            if (blocked) curvedCorners++
        }
        return curvedCorners >= 2
    }

    /**
     * Rejects gradient, speed-line, or glowing skill/aura bubbles from being treated as flat
     * solid-color speech balloons so opaque rectangular fills never destroy gradient effects.
     */
    private fun isUniformBalloonInterior(
        region: TranslationRegion,
        originalSources: List<TranslationRegion>,
        backgroundColor: Int,
    ): Boolean {
        val left = toBitmapX(region.x)
        val right = toBitmapX(region.x + region.width)
        val top = toBitmapY(region.y)
        val bottom = toBitmapY(region.y + region.height)
        if (right - left < 6 || bottom - top < 6) return true

        val expandedSources = originalSources.map {
            intArrayOf(
                (toBitmapX(it.x) - 2).coerceAtLeast(0),
                (toBitmapY(it.y) - 2).coerceAtLeast(0),
                (toBitmapX(it.x + it.width) + 2).coerceAtMost(bitmap.width - 1),
                (toBitmapY(it.y + it.height) + 2).coerceAtMost(bitmap.height - 1),
            )
        }
        val midX = (left + right) / 2
        val midY = (top + bottom) / 2
        var count = 0
        var sumLum = 0.0
        var sumLum2 = 0.0
        var topSum = 0.0; var topCount = 0
        var bottomSum = 0.0; var bottomCount = 0
        var leftSum = 0.0; var leftCount = 0
        var rightSum = 0.0; var rightCount = 0

        repeat(INTERIOR_GRID_SAMPLES) { gy ->
            val y = lerp(top, bottom, gy / (INTERIOR_GRID_SAMPLES - 1f))
            repeat(INTERIOR_GRID_SAMPLES) { gx ->
                val x = lerp(left, right, gx / (INTERIOR_GRID_SAMPLES - 1f))
                if (expandedSources.any { x in it[0]..it[2] && y in it[1]..it[3] }) return@repeat
                if (isTextPixel(x, y)) return@repeat
                val px = getPixel(x, y)
                if (!colorsMatch(px, backgroundColor)) return@repeat
                val lum = luminance(px).toDouble()
                count++
                sumLum += lum
                sumLum2 += lum * lum
                if (y <= midY) { topSum += lum; topCount++ } else { bottomSum += lum; bottomCount++ }
                if (x <= midX) { leftSum += lum; leftCount++ } else { rightSum += lum; rightCount++ }
            }
        }
        if (count < MIN_INTERIOR_UNIFORM_SAMPLES) return true
        val mean = sumLum / count
        val std = sqrt((sumLum2 / count - mean * mean).coerceAtLeast(0.0))
        if (std > MAX_INTERIOR_LUMINANCE_STD) return false
        if (topCount >= 4 && bottomCount >= 4 && abs(topSum / topCount - bottomSum / bottomCount) > MAX_INTERIOR_GRADIENT_DELTA) {
            return false
        }
        if (leftCount >= 4 && rightCount >= 4 && abs(leftSum / leftCount - rightSum / rightCount) > MAX_INTERIOR_GRADIENT_DELTA) {
            return false
        }
        return true
    }

    private fun constrainToVisibleBoundary(
        layout: TranslationRegion,
        source: TranslationRegion,
        color: Int,
        originalSources: List<TranslationRegion> = listOf(source),
        containSource: Boolean = false,
    ): TranslationRegion {
        val left = ceil(layout.x * scaleX).toInt().coerceIn(0, bitmap.width - 1)
        val top = ceil(layout.y * scaleY).toInt().coerceIn(0, bitmap.height - 1)
        val right = floor((layout.x + layout.width) * scaleX).toInt().coerceIn(left, bitmap.width - 1)
        val bottom = floor((layout.y + layout.height) * scaleY).toInt().coerceIn(top, bitmap.height - 1)
        val width = right - left + 1
        val height = bottom - top + 1
        val originalBounds = originalSources.map {
            intArrayOf(toBitmapX(it.x), toBitmapY(it.y), toBitmapX(it.x + it.width), toBitmapY(it.y + it.height))
        }
        val red = color ushr 16 and 0xff
        val green = color ushr 8 and 0xff
        val blue = color and 0xff
        val referenceLuminance = (red * 0.299f + green * 0.587f + blue * 0.114f).roundToInt()
        fun isBackground(x: Int, y: Int): Boolean {
            if (originalBounds.any { x in it[0]..it[2] && y in it[1]..it[3] }) return true
            if (!containSource && isTextPixel(x, y, color)) return true
            // The candidate bounds above already clamp every coordinate.
            val pixel = pixels[y * bitmap.width + x]
            val r = pixel ushr 16 and 0xff
            val g = pixel ushr 8 and 0xff
            val b = pixel and 0xff
            val distance = (r - red) * (r - red) + (g - green) * (g - green) + (b - blue) * (b - blue)
            return (pixel ushr 24 and 0xff) >= MIN_ALPHA && distance <= MAX_COLOR_DISTANCE_SQUARED &&
                abs((r * 0.299f + g * 0.587f + b * 0.114f).roundToInt() - referenceLuminance) <= MAX_LUMINANCE_DELTA
        }

        // Keep the existing Y17 layout exactly when its perimeter is already safe.
        // Axis probes alone miss a diagonal/curved border near a neighboring balloon.
        val perimeterIsClear = (left..right).all { isBackground(it, top) && isBackground(it, bottom) } &&
            (top..bottom).all { isBackground(left, it) && isBackground(right, it) }
        if (perimeterIsClear && !containSource) return layout

        val background = BooleanArray(width * height) { index -> isBackground(left + index % width, top + index / width) }
        // Cleanup may cover its source glyphs only. Every non-background pixel
        // outside that source is protected, including isolated art/other text.
        val boundary = BooleanArray(background.size) { containSource && !background[it] }
        val queue = IntArray(background.size)
        var head = 0
        var tail = 0
        fun enqueue(x: Int, y: Int) {
            val index = y * width + x
            if (!background[index] && !boundary[index]) {
                boundary[index] = true
                queue[tail++] = index
            }
        }
        for (x in 0 until width) { enqueue(x, 0); enqueue(x, height - 1) }
        for (y in 0 until height) { enqueue(0, y); enqueue(width - 1, y) }
        while (head < tail) {
            val index = queue[head++]
            val x = index % width
            val y = index / width
            for (ny in maxOf(0, y - 1)..minOf(height - 1, y + 1)) {
                for (nx in maxOf(0, x - 1)..minOf(width - 1, x + 1)) enqueue(nx, ny)
            }
        }

        // Text layout ignores isolated interior ink; cleanup protects it outside
        // its source. Find the largest clear rectangle containing the source
        // center (layout) or its whole box (cleanup), without shrinking every side.
        val anchorX = (toBitmapX(source.x + source.width / 2f) - left).coerceIn(0, width - 1)
        val anchorY = (toBitmapY(source.y + source.height / 2f) - top).coerceIn(0, height - 1)
        if (!containSource) {
            val visited = BooleanArray(background.size)
            var bfsHead = 0
            var bfsTail = 0
            fun visit(x: Int, y: Int) {
                val index = y * width + x
                if (!boundary[index] && !visited[index]) {
                    visited[index] = true
                    queue[bfsTail++] = index
                }
            }
            visit(anchorX, anchorY)
            if (bfsTail == 0) {
                for (bounds in originalBounds) {
                    val bx0 = (bounds[0] - left).coerceIn(0, width - 1)
                    val bx1 = (bounds[2] - left).coerceIn(0, width - 1)
                    val by0 = (bounds[1] - top).coerceIn(0, height - 1)
                    val by1 = (bounds[3] - top).coerceIn(0, height - 1)
                    for (by in by0..by1) {
                        for (bx in bx0..bx1) visit(bx, by)
                    }
                }
            }
            if (bfsTail > 0) {
                while (bfsHead < bfsTail) {
                    val index = queue[bfsHead++]
                    val x = index % width
                    val y = index / width
                    if (x > 0) visit(x - 1, y)
                    if (x + 1 < width) visit(x + 1, y)
                    if (y > 0) visit(x, y - 1)
                    if (y + 1 < height) visit(x, y + 1)
                }
                for (index in boundary.indices) {
                    if (!visited[index]) boundary[index] = true
                }
            }
        }
        val heights = IntArray(width)
        val stack = IntArray(width)
        var bestArea = 0
        var best = if (containSource) source.clamped(pageWidth.toFloat(), pageHeight.toFloat()) else layout
        for (y in 0 until height) {
            for (x in 0 until width) heights[x] = if (boundary[y * width + x]) 0 else heights[x] + 1
            var size = 0
            for (x in 0..width) {
                val currentHeight = if (x == width) 0 else heights[x]
                while (size > 0 && heights[stack[size - 1]] > currentHeight) {
                    val rectangleHeight = heights[stack[--size]]
                    val rectangleLeft = if (size == 0) 0 else stack[size - 1] + 1
                    val rectangleTop = y - rectangleHeight + 1
                    val area = (x - rectangleLeft - 1) * (rectangleHeight - 1)
                    val containsRequiredSource = if (containSource) {
                        left + rectangleLeft <= source.x * scaleX && left + x - 1 >= (source.x + source.width) * scaleX &&
                            top + rectangleTop <= source.y * scaleY && top + y >= (source.y + source.height) * scaleY
                    } else {
                        anchorX in rectangleLeft until x && anchorY in rectangleTop..y
                    }
                    if (area > bestArea && containsRequiredSource) {
                        bestArea = area
                        best = TranslationRegion(
                            fromBitmapX(left + rectangleLeft), fromBitmapY(top + rectangleTop),
                            (x - rectangleLeft - 1) / scaleX, (rectangleHeight - 1) / scaleY,
                        )
                    }
                }
                if (x < width) stack[size++] = x
            }
        }
        return best
    }

    private fun scanAxis(start: Int, limit: Int, step: Int, maximum: Int, matchRatio: (Int) -> Float): ScanResult {
        var coordinate = start.coerceIn(0, maximum); val safeLimit = limit.coerceIn(0, maximum); var lastMatch = coordinate; var consecutiveMisses = 0
        while (if (step < 0) coordinate >= safeLimit else coordinate <= safeLimit) {
            if (matchRatio(coordinate) >= MIN_BACKGROUND_RATIO) { lastMatch = coordinate; consecutiveMisses = 0 } else if (++consecutiveMisses >= REQUIRED_BOUNDARY_LINES) return ScanResult(lastMatch, true)
            coordinate += step
        }
        return ScanResult(lastMatch, false)
    }
    private fun verticalMatchRatio(x: Int, top: Int, bottom: Int, color: Int) = lineMatchRatio(top, bottom) { y -> isTextPixel(x, y, color) || colorsMatch(getPixel(x, y), color) }
    private fun horizontalMatchRatio(y: Int, left: Int, right: Int, color: Int) = lineMatchRatio(left, right) { x -> isTextPixel(x, y, color) || colorsMatch(getPixel(x, y), color) }
    private inline fun lineMatchRatio(start: Int, end: Int, matches: (Int) -> Boolean): Float { var matching = 0; repeat(LINE_SAMPLE_COUNT) { if (matches(lerp(start, end, it / (LINE_SAMPLE_COUNT - 1f)))) matching++ }; return matching / LINE_SAMPLE_COUNT.toFloat() }
    private fun safeTextBoundsForColor(color: Int): List<IntArray> =
        safeTextBoundsByColor.getOrPut(color) {
            var candidates = textBounds
            while (true) {
                val safe = candidates.filter { hasBackgroundCollar(it, color, candidates) }
                if (safe.size == candidates.size) break
                candidates = safe
            }
            candidates
        }

    private fun isTextPixel(x: Int, y: Int, color: Int? = null): Boolean {
        val bounds = if (color == null) textBounds else safeTextBoundsForColor(color)
        return bounds.any { x in it[0]..it[2] && y in it[1]..it[3] }
    }

    private fun hasBackgroundCollar(bounds: IntArray, color: Int, candidates: List<IntArray>): Boolean {
        // A rectangular OCR box may include an empty corner outside its balloon.
        // Only mask it when the surrounding pixels confirm an interior island;
        // otherwise its pixels remain visible to the contour detector.
        // Adjacent OCR lines can share that collar. Validate them together, and
        // recheck dependencies after rejecting a box which crosses a contour.
        fun clear(x: Int, y: Int) = candidates.any { x in it[0]..it[2] && y in it[1]..it[3] } ||
            colorsMatch(pixels[y * bitmap.width + x], color)
        for (margin in 1..2) {
            val left = bounds[0] - margin
            val top = bounds[1] - margin
            val right = bounds[2] + margin
            val bottom = bounds[3] + margin
            if (left < 0 || top < 0 || right >= bitmap.width || bottom >= bitmap.height) return false
            if (!(left..right).all { clear(it, top) && clear(it, bottom) } ||
                !(top..bottom).all { clear(left, it) && clear(right, it) }) return false
        }
        return true
    }
    private fun colorsMatch(pixel: Int, reference: Int): Boolean { if (Color.alpha(pixel) < MIN_ALPHA) return false; val r=Color.red(pixel)-Color.red(reference); val g=Color.green(pixel)-Color.green(reference); val b=Color.blue(pixel)-Color.blue(reference); return r*r+g*g+b*b <= MAX_COLOR_DISTANCE_SQUARED && abs(luminance(pixel)-luminance(reference)) <= MAX_LUMINANCE_DELTA }
    private fun colorBucket(color: Int) = ((Color.red(color)/COLOR_BUCKET_SIZE) shl 8) or ((Color.green(color)/COLOR_BUCKET_SIZE) shl 4) or (Color.blue(color)/COLOR_BUCKET_SIZE)
    private fun colorDistanceSquared(first:Int, second:Int):Int { val r=Color.red(first)-Color.red(second); val g=Color.green(first)-Color.green(second); val b=Color.blue(first)-Color.blue(second); return r*r+g*g+b*b }
    private fun addPixel(target: MutableList<Int>, x: Int, y: Int): Int? {
        if (x !in 0 until bitmap.width || y !in 0 until bitmap.height || isTextPixel(x, y)) return null
        val pixel = pixels[y * bitmap.width + x]
        if (Color.alpha(pixel) < MIN_ALPHA) return null
        target += pixel
        return pixel
    }
    private fun getPixel(x:Int,y:Int)=pixels[y.coerceIn(0,bitmap.height-1) * bitmap.width + x.coerceIn(0,bitmap.width-1)]
    private fun toBitmapX(value:Float)=(value*scaleX).roundToInt().coerceIn(0,bitmap.width-1); private fun toBitmapY(value:Float)=(value*scaleY).roundToInt().coerceIn(0,bitmap.height-1)
    private fun fromBitmapX(value:Int)=value/scaleX.coerceAtLeast(0.0001f); private fun fromBitmapY(value:Int)=value/scaleY.coerceAtLeast(0.0001f)
    private fun luminance(color:Int)=(Color.red(color)*0.299f+Color.green(color)*0.587f+Color.blue(color)*0.114f).roundToInt()
    private fun List<Int>.median()=sorted()[size/2]; private fun lerp(start:Int,end:Int,fraction:Float)=(start+(end-start)*fraction).roundToInt()
    private data class ScanResult(val lastMatch:Int,val foundBoundary:Boolean); private data class BackgroundSample(val color:Int,val confidence:Float)
    private companion object {
        const val LINE_SAMPLE_COUNT=13; const val MIN_COLOR_SAMPLES=8; const val MIN_DOMINANT_SAMPLES=4; const val MIN_ALPHA=180; const val REQUIRED_BOUNDARY_LINES=2; const val MIN_REQUIRED_BOUNDARIES=3
        const val MIN_BACKGROUND_RATIO=0.62f; const val MIN_DETECTION_CONFIDENCE=0.42f; const val MIN_OVERLAY_CONFIDENCE=0.42f
        const val BALLOON_HORIZONTAL_INSET_RATIO=0.08f; const val BALLOON_VERTICAL_INSET_RATIO=0.08f
        const val ROUNDED_SAFE_LAYOUT_INSET_RATIO=0.1465f; const val ROUNDED_SAFE_LAYOUT_MIN_ASPECT=0.75f; const val ROUNDED_SAFE_LAYOUT_MAX_ASPECT=1.8f
        const val BALLOON_VERTICAL_REACH_IN_GLYPHS=18f; const val MIN_SOURCE_DIMENSION_RATIO=0.55f; const val MAX_COLOR_DISTANCE_SQUARED=6400; const val MAX_CLUSTER_DISTANCE_SQUARED=4900; const val MAX_LUMINANCE_DELTA=58; const val COLOR_BUCKET_SIZE=32
        const val INTERIOR_GRID_SAMPLES=10; const val MIN_INTERIOR_UNIFORM_SAMPLES=12; const val MAX_INTERIOR_LUMINANCE_STD=9.5; const val MAX_INTERIOR_GRADIENT_DELTA=15.0
        const val MAX_BALLOON_PINCH_PIXELS = 350_000L
        const val MAX_BALLOON_PINCH_DIMENSION = 1_800
        const val MAX_BALLOON_PINCH_PEERS = 6
        const val MAX_BUBBLE_MASK_SCAN_PIXELS = 3_000_000L
        const val MIN_BUBBLE_MASK_PIXELS = 12L
        const val MIN_CLEANUP_COLOR_DISTANCE_SQUARED = 3_600
        const val MIN_CLEANUP_LUMINANCE_DELTA = 38
        const val DARK_OUTER_LUMINANCE_THRESHOLD=100; const val BRIGHT_INTERIOR_MIN_LUMINANCE=150; const val MIN_INTERIOR_BRIGHT_RATIO=0.56f; const val STRONG_INTERIOR_BRIGHT_RATIO=0.65f; const val DARK_NEARBY_CONFIRM_RATIO=0.78f
    }
}

internal object SpeechBubbleSizePolicy {
    fun accepts(sourceWidth:Float,sourceHeight:Float,detectedWidth:Float,detectedHeight:Float):Boolean { val sourceArea=(sourceWidth*sourceHeight).coerceAtLeast(1f); val detectedArea=detectedWidth*detectedHeight; if(detectedArea<=sourceArea*STANDARD_MAX_AREA_RATIO)return true; val aspectRatio=detectedWidth/detectedHeight.coerceAtLeast(1f); val resemblesRoundBalloon=aspectRatio in ROUND_BALLOON_MIN_ASPECT_RATIO..ROUND_BALLOON_MAX_ASPECT_RATIO; return resemblesRoundBalloon && detectedArea<=sourceArea*LARGE_ROUND_BALLOON_MAX_AREA_RATIO }
    private const val STANDARD_MAX_AREA_RATIO=14f; private const val LARGE_ROUND_BALLOON_MAX_AREA_RATIO=180f; private const val ROUND_BALLOON_MIN_ASPECT_RATIO=0.45f; private const val ROUND_BALLOON_MAX_ASPECT_RATIO=2.2f
}
