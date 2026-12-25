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
import com.example.eightballai.aiming.AutoShotAssistant
import com.example.eightballai.vision.LiveBoardState

class AimOverlayService : Service() {

    private lateinit var wm: WindowManager
    private var guide: GuideView? = null

    override fun onCreate() {
        super.onCreate()

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        guide = GuideView(this)

        val type =
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_PHONE
            }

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
            if (it.isAttachedToWindow) {
                wm.removeView(it)
            }
        }
        guide = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    class GuideView(context: android.content.Context) : View(context) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        private fun line(
            canvas: Canvas,
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
            color: Int,
            thickness: Float
        ) {
            paint.color = color
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = thickness
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(x1, y1, x2, y2, paint)
        }

        private fun text(
            canvas: Canvas,
            value: String,
            x: Float,
            y: Float,
            color: Int = Color.WHITE,
            size: Float = 25f
        ) {
            paint.color = color
            paint.style = Paint.Style.FILL
            paint.textSize = size
            canvas.drawText(value, x, y, paint)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            val balls = LiveBoardState.getBalls()
            val aimLine = LiveBoardState.getAimLine()

            if (!LiveBoardState.isLive) {
                text(
                    canvas,
                    "Waiting for screen detection...",
                    25f, 55f, Color.YELLOW
                )
                postInvalidateDelayed(250)
                return
            }

            val radius = (width * 0.0092f).coerceIn(9f, 22f)

            for (ball in balls) {
                val x = ball.x * width
                val y = ball.y * height

                paint.style = Paint.Style.FILL
                paint.color =
                    if (ball.kind == "cue") Color.WHITE else Color.YELLOW

                canvas.drawCircle(x, y, radius, paint)

                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2f
                paint.color = Color.BLACK
                canvas.drawCircle(x, y, radius, paint)
            }

            if (aimLine != null) {
                line(
                    canvas,
                    aimLine.startX * width,
                    aimLine.startY * height,
                    aimLine.endX * width,
                    aimLine.endY * height,
                    Color.CYAN,
                    2.5f
                )
            }

            val recommendation = AutoShotAssistant.recommend(balls)

            if (recommendation == null) {
                text(
                    canvas,
                    "No clear direct pot candidate",
                    25f, 55f, Color.YELLOW
                )
            } else {
                val cue = balls.firstOrNull { it.kind == "cue" }

                if (cue != null) {
                    line(
                        canvas,
                        cue.x * width,
                        cue.y * height,
                        recommendation.ghostX * width,
                        recommendation.ghostY * height,
                        Color.CYAN,
                        5f
                    )
                }

                val target = recommendation.target

                line(
                    canvas,
                    target.x * width,
                    target.y * height,
                    recommendation.pocketX * width,
                    recommendation.pocketY * height,
                    Color.GREEN,
                    4f
                )

                val gx = recommendation.ghostX * width
                val gy = recommendation.ghostY * height

                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 4f
                paint.color = Color.MAGENTA
                canvas.drawCircle(gx, gy, radius, paint)

                paint.style = Paint.Style.FILL
                paint.color = Color.GREEN
                canvas.drawCircle(
                    recommendation.pocketX * width,
                    recommendation.pocketY * height,
                    8f,
                    paint
                )

                text(
                    canvas,
                    "Candidate: ${recommendation.pocketName}",
                    25f, 55f, Color.GREEN
                )

                text(
                    canvas,
                    "Angle: %.1f deg".format(recommendation.angleDegrees),
                    25f, 88f
                )

                text(
                    canvas,
                    "Estimated power: ${recommendation.powerPercent}%",
                    25f, 120f
                )

                text(
                    canvas,
                    "Ghost ball: magenta circle",
                    25f, 152f, Color.MAGENTA, 21f
                )

                text(
                    canvas,
                    "Visual estimate only - group not identified",
                    25f, 184f, Color.YELLOW, 19f
                )
            }

            text(
                canvas,
                "Detected balls: ${balls.size}",
                25f, height - 35f, Color.WHITE, 22f
            )

            postInvalidateDelayed(250)
        }
    }
}
