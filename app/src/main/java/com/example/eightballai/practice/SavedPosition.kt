package com.example.eightballai.practice

/** Mid-game tables to practise from. [target] is the ball the table opens aimed at. */
enum class SavedPosition(val label: String, val target: Int, val balls: List<PoolBall>) {
    /** The 10 is already potted. */
    FIRST(
        "Position 1", 5,
        listOf(
            PoolBall(CUE_ID, 1.041, 0.402),
            PoolBall(1, 0.090, 0.960),
            PoolBall(2, 1.953, 0.647),
            PoolBall(3, 0.752, 0.535),
            PoolBall(4, 1.757, 0.802),
            PoolBall(5, 1.033, 0.178),
            PoolBall(6, 0.048, 0.793),
            PoolBall(7, 0.867, 0.811),
            PoolBall(EIGHT_ID, 1.394, 0.627),
            PoolBall(9, 1.409, 0.569),
            PoolBall(11, 1.694, 0.748),
            PoolBall(12, 1.460, 0.481),
            PoolBall(13, 1.336, 0.340),
            PoolBall(14, 1.857, 0.180),
            PoolBall(15, 1.257, 0.945),
        ),
    ),

    /** The 15 is already potted. */
    SECOND(
        "Position 2", 4,
        listOf(
            PoolBall(CUE_ID, 1.008, 0.497),
            PoolBall(1, 1.492, 0.628),
            PoolBall(2, 1.407, 0.227),
            PoolBall(3, 1.440, 0.536),
            PoolBall(4, 0.326, 0.815),
            PoolBall(5, 0.985, 0.226),
            PoolBall(6, 0.731, 0.400),
            PoolBall(7, 1.614, 0.627),
            PoolBall(EIGHT_ID, 1.790, 0.393),
            PoolBall(9, 1.026, 0.428),
            PoolBall(10, 0.675, 0.386),
            PoolBall(11, 1.454, 0.159),
            PoolBall(12, 0.602, 0.441),
            PoolBall(13, 1.318, 0.206),
            PoolBall(14, 1.343, 0.564),
        ),
    ),
}
