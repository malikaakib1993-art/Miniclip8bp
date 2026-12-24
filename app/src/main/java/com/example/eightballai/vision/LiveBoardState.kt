package com.example.eightballai.vision

import com.example.eightballai.aiming.Ball

object LiveBoardState {

    @Volatile
    private var currentBalls: List<Ball> = emptyList()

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
        height: Int
    ) {
        currentBalls = balls.toList()
        frameWidth = width
        frameHeight = height
        isLive = true
    }

    fun getBalls(): List<Ball> {
        return currentBalls
    }

    fun clear() {
        currentBalls = emptyList()
        frameWidth = 0
        frameHeight = 0
        isLive = false
    }
}
