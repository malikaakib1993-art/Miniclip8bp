package com.example.eightballai.vision

import com.example.eightballai.aiming.Ball

enum class BallKind(val label: String, val shortLabel: String) {
    CUE("cue", "C"),
    EIGHT("eight", "8"),
    SOLID("solid", "S"),
    STRIPE("stripe", "ST")
}

data class Point2D(
    val x: Float,
    val y: Float
)

data class PocketInfo(
    val name: String,
    val x: Float,
    val y: Float,
    val radius: Float
)

/**
 * Detected pool table geometry in normalized [0, 1] screen coordinates.
 */
data class TableGeometry(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val corners: List<Point2D>,
    val pockets: List<PocketInfo>,
    val orientationDeg: Float,
    val aspectRatio: Float,
    val confidence: Float,
    val isDynamic: Boolean,
    val feltHue: Float,
    val feltSat: Float,
    val feltVal: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

/**
 * Rich ball detection output containing normalized geometry, classification,
 * confidence score, and temporal tracking ID.
 */
data class DetectedBall(
    val x: Float,
    val y: Float,
    val radius: Float,
    val kind: BallKind,
    val colorName: String,
    val confidence: Float,
    val trackId: Int = -1
) {
    fun toLegacyBall(): Ball = Ball(x, y, kind.label, radius, confidence)
}

/**
 * Immutable snapshot published atomically from CaptureService to AimOverlayService.
 */
data class BoardSnapshot(
    val table: TableGeometry?,
    val balls: List<DetectedBall>,
    val frameWidth: Int,
    val frameHeight: Int,
    val aimLine: WhiteAimLineDetector.AimLine?,
    val processingMs: Long,
    val timestampMs: Long
)
