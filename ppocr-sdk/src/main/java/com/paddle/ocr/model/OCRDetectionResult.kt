package com.paddle.ocr.model

data class OCRDetectionResult(
    val boxes: List<OCRBox>,
    val imageWidth: Int,
    val imageHeight: Int,
    val detectionTimeMs: Long,
    val detInputShape: List<Int>,
)
