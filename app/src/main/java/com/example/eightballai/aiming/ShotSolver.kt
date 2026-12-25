package com.example.eightballai.aiming

import kotlin.math.*

data class Ball(
    val x: Float,
    val y: Float,
    val kind: String = "object",
    val radius: Float = 0.0092f,
    val confidence: Float = 1f
)
data class ShotGuide(val angleDegrees: Double, val contactX: Double, val contactY: Double, val path: List<Pair<Double,Double>>)

object ShotSolver {
    fun straight(cue: Ball, target: Ball, ballRadius: Double = 0.012): ShotGuide {
        val dx=(target.x-cue.x).toDouble(); val dy=(target.y-cue.y).toDouble()
        val len=hypot(dx,dy).coerceAtLeast(1e-6)
        val ux=dx/len; val uy=dy/len
        return ShotGuide(Math.toDegrees(atan2(dy,dx)), target.x-ux*ballRadius.toFloat(),
            target.y-uy*ballRadius.toFloat(), listOf(cue.x.toDouble() to cue.y.toDouble(), target.x.toDouble() to target.y.toDouble()))
    }
    /** Mirror-method bank guide against normalized rectangular table cushions. */
    fun bank(cue: Ball, target: Ball, rails: Int, left: Double=.08, right: Double=.92, top: Double=.18, bottom: Double=.82): ShotGuide {
        val n=rails.coerceIn(1,3)
        var tx=target.x.toDouble(); var ty=target.y.toDouble()
        // Reflect destination over alternating rails; the unfolded straight line folds back at rails.
        for (i in 0 until n) {
            when(i%4) { 0 -> tx=2*right-tx; 1 -> ty=2*top-ty; 2 -> tx=2*left-tx; else -> ty=2*bottom-ty }
        }
        val angle=Math.toDegrees(atan2(ty-cue.y,tx-cue.x))
        return ShotGuide(angle,target.x.toDouble(),target.y.toDouble(), listOf(cue.x.toDouble() to cue.y.toDouble(),tx to ty))
    }
    fun kick(cue: Ball, target: Ball, rail: String): ShotGuide {
        val (x,y)=when(rail.lowercase()) {
            "top" -> target.x.toDouble() to (2*.18-target.y)
            "bottom" -> target.x.toDouble() to (2*.82-target.y)
            "left" -> (2*.08-target.x) to target.y.toDouble()
            else -> (2*.92-target.x) to target.y.toDouble()
        }
        return ShotGuide(Math.toDegrees(atan2(y-cue.y,x-cue.x)),x,y,listOf(cue.x.toDouble() to cue.y.toDouble(),x to y))
    }
    fun spinOffset(spinX: Float, spinY: Float, power: Float): Pair<Float,Float> =
        (spinX.coerceIn(-1f,1f)*power.coerceIn(0f,1f)*.08f) to (spinY.coerceIn(-1f,1f)*power.coerceIn(0f,1f)*.08f)
}
