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
import com.example.eightballai.aiming.Ball
import kotlin.math.hypot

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
        guide?.let {
            wm.removeView(it)
        }
        guide = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    class GuideView(context: android.content.Context) : View(context) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val balls = LiveBoardState.getBalls()

            paint.color = Color.YELLOW
            paint.textSize = 30f
            paint.style = Paint.Style.FILL

            if (!LiveBoardState.isLive || balls.isEmpty()) {
                canvas.drawText(
                    "8 Ball Pool AI: Waiting for live detection",
                    25f,
                    55f,
                    paint
                )
                postInvalidateDelayed(150)
                return
            }

            val radius = (width / 75f).coerceIn(9f, 17f)

            for (ball in balls) {
                val x = ball.x * width
                val y = ball.y * height

                paint.color =
                    if (ball.kind == "cue") Color.WHITE
                    else Color.YELLOW

                paint.style = Paint.Style.FILL
                canvas.drawCircle(x, y, radius, paint)

                paint.color = Color.BLACK
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2f
                canvas.drawCircle(x, y, radius, paint)
            }

            val cue = balls.firstOrNull { it.kind == "cue" }
            val target = balls
                .filter { it.kind == "object" }
                .minByOrNull {
                    if (cue == null) Float.MAX_VALUE
                    else hypot(it.x - cue.x, it.y - cue.y)
                }

            if (cue != null && target != null) {
                paint.color = Color.CYAN
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 4f

                canvas.drawLine(
                    cue.x * width,
                    cue.y * height,
                    target.x * width,
                    target.y * height,
                    paint
                )
            }

            paint.color = Color.GREEN
            paint.style = Paint.Style.FILL
            paint.textSize = 27f

            canvas.drawText(
                "LIVE • Detected balls: ${balls.size}",
                25f,
                55f,
                paint
            )

            postInvalidateDelayed(150)
        }
    }
}
