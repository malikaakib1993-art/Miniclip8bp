package com.example.eightballai.overlay

import android.app.Service
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.View
import android.view.WindowManager
import com.example.eightballai.vision.LiveBoardState

class AimOverlayService : Service() {

    private lateinit var wm: WindowManager
    private var guide: GuideView? = null

    override fun onCreate() {
        super.onCreate()

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        guide = GuideView(this)

        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            params.fitInsetsTypes = 0
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        wm.addView(guide, params)
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int = START_STICKY

    override fun onDestroy() {
        guide?.let { wm.removeView(it) }
        guide = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    class GuideView(context: android.content.Context) : View(context) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val screenLoc = IntArray(2)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            getLocationOnScreen(screenLoc)

            val balls = LiveBoardState.getBalls()
            val aimLine = LiveBoardState.getAimLine()
            val frameW = LiveBoardState.frameWidth
            val frameH = LiveBoardState.frameHeight

            paint.style = Paint.Style.FILL
            paint.textSize = 27f
            paint.color = Color.YELLOW

            val statusX = (220f - screenLoc[0]).coerceAtLeast(25f)
            val statusY = (50f - screenLoc[1]).coerceAtLeast(36f)

            if (!LiveBoardState.isLive || frameW <= 0 || frameH <= 0) {
                canvas.drawText(
                    "Waiting for screen detection...",
                    statusX, statusY, paint
                )
                postInvalidateDelayed(200)
                return
            }

            // Avoid drawing stale coordinates while orientation is transitioning.
            val viewLandscape = width >= height
            val frameLandscape = frameW >= frameH
            if (viewLandscape != frameLandscape) {
                canvas.drawText(
                    "Rotate to landscape to align overlay",
                    statusX, statusY, paint
                )
                postInvalidateDelayed(120)
                return
            }

            fun mapX(nx: Float): Float = nx * frameW - screenLoc[0]
            fun mapY(ny: Float): Float = ny * frameH - screenLoc[1]

            val radius = (frameW / 120f).coerceIn(10f, 20f)

            for (ball in balls) {
                val x = mapX(ball.x)
                val y = mapY(ball.y)

                paint.style = Paint.Style.FILL
                paint.color =
                    if (ball.kind == "cue") Color.WHITE
                    else Color.YELLOW

                canvas.drawCircle(x, y, radius, paint)

                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2f
                paint.color = Color.BLACK
                canvas.drawCircle(x, y, radius, paint)
            }

            if (aimLine != null) {
                paint.color = Color.CYAN
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 5f
                paint.strokeCap = Paint.Cap.ROUND

                canvas.drawLine(
                    mapX(aimLine.startX),
                    mapY(aimLine.startY),
                    mapX(aimLine.endX),
                    mapY(aimLine.endY),
                    paint
                )

                paint.style = Paint.Style.FILL
                paint.color = Color.GREEN
                canvas.drawText(
                    "White guideline detected",
                    statusX, statusY, paint
                )
            } else {
                paint.style = Paint.Style.FILL
                paint.color = Color.YELLOW
                canvas.drawText(
                    "Aim line not detected",
                    statusX, statusY, paint
                )
            }

            paint.color = Color.WHITE
            paint.textSize = 24f
            canvas.drawText(
                "Detected balls: ${balls.size}",
                statusX, statusY + 34f, paint
            )

            postInvalidateDelayed(100)
        }
    }
}
