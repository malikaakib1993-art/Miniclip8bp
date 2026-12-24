package com.example.eightballai.overlay

import android.app.Service
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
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
            if (android.os.Build.VERSION.SDK_INT >= 26)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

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

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val balls = LiveBoardState.getBalls()
            val aimLine = LiveBoardState.getAimLine()

            paint.style = Paint.Style.FILL
            paint.textSize = 27f
            paint.color = Color.YELLOW

            if (!LiveBoardState.isLive) {
                canvas.drawText(
                    "Waiting for screen detection...",
                    25f, 55f, paint
                )
                postInvalidateDelayed(200)
                return
            }

            val radius = (width / 75f).coerceIn(9f, 17f)

            for (ball in balls) {
                val x = ball.x * width
                val y = ball.y * height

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
                paint.strokeWidth = 4f
                paint.strokeCap = Paint.Cap.ROUND

                canvas.drawLine(
                    aimLine.startX * width,
                    aimLine.startY * height,
                    aimLine.endX * width,
                    aimLine.endY * height,
                    paint
                )

                paint.style = Paint.Style.FILL
                paint.color = Color.GREEN
                canvas.drawText(
                    "White guideline detected",
                    25f, 55f, paint
                )
            } else {
                paint.style = Paint.Style.FILL
                paint.color = Color.YELLOW
                canvas.drawText(
                    "Aim line not detected",
                    25f, 55f, paint
                )
            }

            paint.color = Color.WHITE
            paint.textSize = 24f
            canvas.drawText(
                "Detected balls: ${balls.size}",
                25f, 90f, paint
            )

            postInvalidateDelayed(150)
        }
    }
}
