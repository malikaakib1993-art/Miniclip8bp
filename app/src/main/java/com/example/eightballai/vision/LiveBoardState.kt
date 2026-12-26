package com.example.eightballai.vision

import com.example.eightballai.aiming.Ball

/**
 * Thread-safe holder storing the latest atomic computer-vision frame snapshot.
 */
object LiveBoardState {

    @Volatile
    private var currentSnapshot: BoardSnapshot? = null

    @Volatile
    var captureStatus: String = "Waiting for screen capture permission"
        private set

    fun setCaptureStatus(value: String) {
        captureStatus = value
    }

    val isLive: Boolean
        get() = currentSnapshot != null

    val frameWidth: Int
        get() = currentSnapshot?.frameWidth ?: 0

    val frameHeight: Int
        get() = currentSnapshot?.frameHeight ?: 0

    fun getSnapshot(): BoardSnapshot? = currentSnapshot

    fun getTable(): TableGeometry? = currentSnapshot?.table

    fun getBalls(): List<DetectedBall> = currentSnapshot?.balls ?: emptyList()

    fun getLegacyBalls(): List<Ball> = getBalls().map { it.toLegacyBall() }

    fun getAimLine(): WhiteAimLineDetector.AimLine? = currentSnapshot?.aimLine

    fun update(
        table: TableGeometry?,
        balls: List<DetectedBall>,
        width: Int,
        height: Int,
        aimLine: WhiteAimLineDetector.AimLine? = null,
        processingMs: Long = 0L
    ) {
        currentSnapshot = BoardSnapshot(
            table = table,
            balls = balls.toList(),
            frameWidth = width,
            frameHeight = height,
            aimLine = aimLine,
            processingMs = processingMs,
            timestampMs = System.currentTimeMillis()
        )
    }

    fun clear() {
        currentSnapshot = null
    }
}
