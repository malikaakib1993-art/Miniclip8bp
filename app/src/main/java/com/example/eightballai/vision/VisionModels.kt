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

    /** Map captured-screen coordinates into a unit, perspective-correct table. */
    fun toTablePoint(screenX: Float, screenY: Float): Point2D? {
        if (corners.size != 4) return null
        val unit = listOf(Point2D(0f, 0f), Point2D(1f, 0f), Point2D(1f, 1f), Point2D(0f, 1f))
        return projectiveMap(corners, unit, screenX, screenY)
    }

    /** Map unit table coordinates back onto the captured screen. */
    fun toScreenPoint(tableX: Float, tableY: Float): Point2D? {
        if (corners.size != 4) return null
        val unit = listOf(Point2D(0f, 0f), Point2D(1f, 0f), Point2D(1f, 1f), Point2D(0f, 1f))
        return projectiveMap(unit, corners, tableX, tableY)
    }
}

/** Four-point homography solved with pivoted Gaussian elimination. */
private fun projectiveMap(
    source: List<Point2D>,
    destination: List<Point2D>,
    x: Float,
    y: Float
): Point2D? {
    if (source.size != 4 || destination.size != 4) return null
    val matrix = Array(8) { DoubleArray(9) }
    for (i in 0 until 4) {
        val sx = source[i].x.toDouble()
        val sy = source[i].y.toDouble()
        val dx = destination[i].x.toDouble()
        val dy = destination[i].y.toDouble()
        val r = i * 2
        matrix[r][0] = sx; matrix[r][1] = sy; matrix[r][2] = 1.0
        matrix[r][6] = -dx * sx; matrix[r][7] = -dx * sy; matrix[r][8] = dx
        matrix[r + 1][3] = sx; matrix[r + 1][4] = sy; matrix[r + 1][5] = 1.0
        matrix[r + 1][6] = -dy * sx; matrix[r + 1][7] = -dy * sy; matrix[r + 1][8] = dy
    }

    for (column in 0 until 8) {
        var pivot = column
        for (row in column + 1 until 8) {
            if (kotlin.math.abs(matrix[row][column]) > kotlin.math.abs(matrix[pivot][column])) {
                pivot = row
            }
        }
        if (kotlin.math.abs(matrix[pivot][column]) < 1e-10) return null
        val swap = matrix[column]
        matrix[column] = matrix[pivot]
        matrix[pivot] = swap

        val divisor = matrix[column][column]
        for (j in column until 9) matrix[column][j] /= divisor
        for (row in 0 until 8) {
            if (row == column) continue
            val factor = matrix[row][column]
            for (j in column until 9) matrix[row][j] -= factor * matrix[column][j]
        }
    }

    val h = DoubleArray(8) { matrix[it][8] }
    val px = x.toDouble()
    val py = y.toDouble()
    val denominator = h[6] * px + h[7] * py + 1.0
    if (kotlin.math.abs(denominator) < 1e-9) return null
    val mappedX = (h[0] * px + h[1] * py + h[2]) / denominator
    val mappedY = (h[3] * px + h[4] * py + h[5]) / denominator
    if (!mappedX.isFinite() || !mappedY.isFinite()) return null
    return Point2D(mappedX.toFloat(), mappedY.toFloat())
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
