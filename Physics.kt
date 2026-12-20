package com.poolpro.training

import kotlin.math.*

data class Ball(val id: Int, val x: Float, val y: Float, val vx: Float = 0f, val vy: Float = 0f, val type: String = "object")
data class Vec(val x: Float, val y: Float) {
    operator fun plus(v: Vec) = Vec(x + v.x, y + v.y)
    operator fun minus(v: Vec) = Vec(x - v.x, y - v.y)
    operator fun times(s: Float) = Vec(x * s, y * s)
    fun length() = hypot(x, y)
    fun unit(): Vec { val l = length().coerceAtLeast(0.0001f); return this * (1f / l) }
    fun dot(v: Vec) = x * v.x + y * v.y
}
data class Prediction(val cuePath: List<Vec>, val objectPath: List<Vec>, val finalBalls: List<Ball>, val note: String)

object Physics {
    const val R = 0.018f
    const val LEFT = 0.06f
    const val RIGHT = 0.94f
    const val TOP = 0.09f
    const val BOTTOM = 0.91f

    fun predict(balls: List<Ball>, angle: Float, power: Float, steps: Int = 180): Prediction {
        val rad = Math.toRadians(angle.toDouble())
        val dir = Vec(cos(rad).toFloat(), sin(rad).toFloat())
        val cue = balls.firstOrNull { it.type == "cue" } ?: Ball(0, .25f, .5f, type = "cue")
        val moving = balls.map { it.copy(vx = if (it.type == "cue") dir.x * power * .012f else 0f,
            vy = if (it.type == "cue") dir.y * power * .012f else 0f) }.toMutableList()
        val cuePath = mutableListOf(Vec(cue.x, cue.y))
        val objPath = mutableListOf<Vec>()
        repeat(steps) {
            for (i in moving.indices) {
                var b = moving[i]
                var x = b.x + b.vx
                var y = b.y + b.vy
                var vx = b.vx
                var vy = b.vy
                if (x < LEFT + R || x > RIGHT - R) vx = -vx * .88f
                if (y < TOP + R || y > BOTTOM - R) vy = -vy * .88f
                x = x.coerceIn(LEFT + R, RIGHT - R); y = y.coerceIn(TOP + R, BOTTOM - R)
                moving[i] = b.copy(x=x, y=y, vx=vx*.986f, vy=vy*.986f)
            }
            val ci = moving.indexOfFirst { it.type == "cue" }
            if (ci >= 0) {
                for (j in moving.indices) if (j != ci) {
                    val c = moving[ci]; val o = moving[j]
                    val delta = Vec(o.x-c.x, o.y-c.y); val dist = delta.length()
                    if (dist in 0.0001f..(R*2.1f)) {
                        val n = delta.unit()
                        val rel = Vec(c.vx-o.vx, c.vy-o.vy).dot(n)
                        if (rel > 0f) {
                            val impulse = rel
                            moving[ci] = c.copy(vx=c.vx-impulse*n.x, vy=c.vy-impulse*n.y)
                            moving[j] = o.copy(vx=o.vx+impulse*n.x, vy=o.vy+impulse*n.y)
                            objPath.add(Vec(o.x, o.y))
                        }
                    }
                }
            }
            if (it % 3 == 0) {
                moving.firstOrNull { b -> b.type == "cue" }?.let { b -> cuePath.add(Vec(b.x,b.y)) }
                moving.firstOrNull { b -> b.type != "cue" && (abs(b.vx)+abs(b.vy) > .0002f) }?.let { b -> objPath.add(Vec(b.x,b.y)) }
            }
        }
        val settled = moving.map { it.copy(vx=0f,vy=0f) }
        return Prediction(cuePath, objPath.distinct(), settled, if (objPath.isEmpty()) "No collision predicted — adjust your aim." else "Collision predicted. Review cue-ball position for your next shot.")
    }
}
