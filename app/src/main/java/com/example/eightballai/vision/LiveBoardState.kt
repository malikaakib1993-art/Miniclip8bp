package com.example.eightballai.vision

import com.example.eightballai.aiming.Ball

object LiveBoardState {

    @Volatile
    private var currentBalls: List<Ball> = emptyList()

    @Volatile
    private var currentAimLine: WhiteAimLineDetector.AimLine? = null

    @Volatile
    var isLive: Boolean = false
        private set

    @Volatile
    var frameWidth: Int = 0
        private set

    @Volatile
    var frameHeight: Int = 0
        private set

    fun update(
        balls: List<Ball>,
        width: Int,
        height: Int,
        aimLine: WhiteAimLineDetector.AimLine? = null
    ) {
        currentBalls = balls.toList()
        currentAimLine = aimLine
        frameWidth = width
        frameHeight = height
        isLive = true
    }

    fun getBalls(): List<Ball> {
        return currentBalls
    }

    fun getAimLine(): WhiteAimLineDetector.AimLine? {
        return currentAimLine
    }

    fun clear() {
        currentBalls = emptyList()
        currentAimLine = null
        frameWidth = 0
        frameHeight = 0
        isLive = false
    }
}
