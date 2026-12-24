package com.example.eightballai.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.example.eightballai.aiming.Ball

/**
 * Lightweight HSV-like color detector. It is a starter heuristic, not a guaranteed
 * detector for every theme, resolution, animation frame or table skin.
 * Call detect(bitmap) on frames obtained through Android MediaProjection after consent.
 */
object BoardDetector {
    fun detect(bitmap: Bitmap): List<Ball> {
        val w=bitmap.width; val h=bitmap.height
        val step=maxOf(2, minOf(w,h)/360)
        val found= mutableListOf<Ball>()
        for (y in h/5 until h*4/5 step step) for (x in w/10 until w*9/10 step step) {
            val color=bitmap.getPixel(x,y)
            val r=Color.red(color); val g=Color.green(color); val b=Color.blue(color)
            val bright=(r+g+b)/3
            val nearWhite = bright>205 && maxOf(r,g,b)-minOf(r,g,b)<55
            val saturated = maxOf(r,g,b)-minOf(r,g,b)>75 && bright>65 && bright<235
            if (nearWhite || saturated) {
                val nx=x.toFloat()/w; val ny=y.toFloat()/h
                if (found.none { kotlin.math.hypot((it.x-nx).toDouble(),(it.y-ny).toDouble()) < 0.035 }) {
                    found += Ball(nx,ny, if (nearWhite) "cue/stripe" else "object")
                }
            }
        }
        return found.take(16)
    }
    fun demoBalls() = listOf(Ball(.30f,.50f,"cue"),Ball(.52f,.46f,"object"),Ball(.68f,.40f,"object"))
}
