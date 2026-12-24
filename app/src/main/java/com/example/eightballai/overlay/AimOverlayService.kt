package com.example.eightballai.overlay

import android.app.Service
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.View
import android.view.WindowManager
import com.example.eightballai.PracticeActivity
import com.example.eightballai.capture.CaptureService
import com.example.eightballai.vision.BallKind
import com.example.eightballai.vision.LiveBoardState

class AimOverlayService : Service() {

    private lateinit var wm: WindowManager
    internal var guide: GuideView? = null
        private set
    internal var icon: FloatingIcon? = null
        private set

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
        icon = FloatingIcon(this, wm, type, ::toggleGuide, ::openPractice, ::stopEverything).also { it.show() }
    }

    /** Returns whether the guide is visible afterwards. */
    private fun toggleGuide(): Boolean {
        val view = guide ?: return false
        view.visibility = if (view.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        return view.visibility == View.VISIBLE
    }

    private fun openPractice() {
        guide?.visibility = View.GONE
        icon?.showGuideState(false)
        startActivity(
            Intent(this, PracticeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(PracticeActivity.EXTRA_SHOT_TYPES, true)
        )
    }

    private fun stopEverything() {
        stopService(Intent(this, CaptureService::class.java))
        stopSelf()
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int = START_NOT_STICKY

    override fun onDestroy() {
        icon?.remove()
        icon = null
        guide?.let { wm.removeView(it) }
        guide = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    class GuideView(context: android.content.Context) : View(context) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tablePath = Path()
        private val screenLoc = IntArray(2)

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)

            getLocationOnScreen(screenLoc)

            val snapshot = LiveBoardState.getSnapshot()
            val statusX = (220f - screenLoc[0]).coerceAtLeast(25f)
            val statusY = (44f - screenLoc[1]).coerceAtLeast(32f)

            paint.style = Paint.Style.FILL
            paint.textSize = 24f

            if (snapshot == null || snapshot.frameWidth <= 0 || snapshot.frameHeight <= 0) {
                paint.color = Color.YELLOW
                canvas.drawText("Waiting for screen detection...", statusX, statusY, paint)
                postInvalidateDelayed(200)
                return
            }

            val frameW = snapshot.frameWidth
            val frameH = snapshot.frameHeight
            val viewLandscape = width >= height
            val frameLandscape = frameW >= frameH
            if (viewLandscape != frameLandscape) {
                paint.color = Color.YELLOW
                canvas.drawText("Rotate to landscape to align overlay", statusX, statusY, paint)
                postInvalidateDelayed(120)
                return
            }

            fun mapX(nx: Float): Float = nx * frameW - screenLoc[0]
            fun mapY(ny: Float): Float = ny * frameH - screenLoc[1]

            val table = snapshot.table
            if (table != null && table.corners.size == 4) {
                // Draw detected table playing-surface quad.
                tablePath.reset()
                tablePath.moveTo(mapX(table.corners[0].x), mapY(table.corners[0].y))
                for (i in 1 until 4) {
                    tablePath.lineTo(mapX(table.corners[i].x), mapY(table.corners[i].y))
                }
                tablePath.close()

                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3f
                paint.color = Color.argb(170, 87, 214, 160)
                canvas.drawPath(tablePath, paint)

                // Draw detected 6 pocket centers.
                for (pocket in table.pockets) {
                    val px = mapX(pocket.x)
                    val py = mapY(pocket.y)
                    val pr = (pocket.radius * frameW).coerceIn(14f, 34f)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 2.5f
                    paint.color = Color.argb(185, 0, 230, 118)
                    canvas.drawCircle(px, py, pr, paint)
                }
            }

            val balls = snapshot.balls
            var cueCount = 0
            var solidCount = 0
            var stripeCount = 0
            var eightCount = 0

            labelPaint.textSize = (frameW / 145f).coerceIn(14f, 20f)
            labelPaint.textAlign = Paint.Align.CENTER

            for (ball in balls) {
                val x = mapX(ball.x)
                val y = mapY(ball.y)
                val r = (ball.radius * frameW).coerceIn(12f, 26f)

                val strokeColor = when (ball.kind) {
                    BallKind.CUE -> { cueCount++; Color.CYAN }
                    BallKind.EIGHT -> { eightCount++; Color.WHITE }
                    BallKind.SOLID -> { solidCount++; Color.YELLOW }
                    BallKind.STRIPE -> { stripeCount++; Color.rgb(255, 145, 0) }
                }

                // Draw outer classification ring instead of opaque fill so actual ball remains visible.
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = if (ball.kind == BallKind.CUE) 4.5f else 3.5f
                paint.color = strokeColor
                canvas.drawCircle(x, y, r, paint)

                // Draw second inner ring for striped balls to distinguish from solids instantly.
                if (ball.kind == BallKind.STRIPE) {
                    paint.strokeWidth = 2f
                    paint.color = Color.WHITE
                    canvas.drawCircle(x, y, (r - 4f).coerceAtLeast(4f), paint)
                }

                // Small tracking ID + type label just above the ball.
                val tag = "${ball.kind.shortLabel}${if (ball.trackId > 0) ball.trackId else ""}"
                labelPaint.color = Color.BLACK
                canvas.drawText(tag, x + 1f, y - r - 4f, labelPaint)
                labelPaint.color = strokeColor
                canvas.drawText(tag, x, y - r - 5f, labelPaint)
            }

            // Draw the currently visible native white guideline trace if detected.
            val aimLine = snapshot.aimLine
            if (aimLine != null) {
                paint.color = Color.CYAN
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 4.5f
                paint.strokeCap = Paint.Cap.ROUND
                canvas.drawLine(
                    mapX(aimLine.startX),
                    mapY(aimLine.startY),
                    mapX(aimLine.endX),
                    mapY(aimLine.endY),
                    paint
                )
            }

            // Compact diagnostic status readout.
            paint.style = Paint.Style.FILL
            paint.textSize = 22f
            val tableStatus = if (table != null) {
                "Table: ${(table.confidence * 100).toInt()}% (${"%.1f".format(table.orientationDeg)}°)"
            } else {
                "Searching for table..."
            }
            paint.color = if (table != null) Color.GREEN else Color.YELLOW
            canvas.drawText(tableStatus, statusX, statusY, paint)

            paint.color = Color.WHITE
            canvas.drawText(
                "Balls: ${balls.size} (C:$cueCount S:$solidCount ST:$stripeCount 8:$eightCount) | ${snapshot.processingMs}ms",
                statusX, statusY + 28f, paint
            )

            paint.color = if (aimLine != null) Color.CYAN else Color.LTGRAY
            canvas.drawText(
                if (aimLine != null) "White guideline detected" else "Aim line not detected",
                statusX, statusY + 56f, paint
            )

            postInvalidateDelayed(80)
        }
    }
}
