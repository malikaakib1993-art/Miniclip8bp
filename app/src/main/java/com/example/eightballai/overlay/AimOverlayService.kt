package com.example.eightballai.overlay

import com.example.eightballai.aiming.GroupSelection

import android.app.Service
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.View
import android.view.MotionEvent
import android.view.WindowManager
import android.view.Gravity
import android.widget.Button
import android.widget.PopupMenu
import com.example.eightballai.aiming.AutoShotAssistant
import com.example.eightballai.aiming.ShotSolver
import com.example.eightballai.aiming.TableBounds
import com.example.eightballai.vision.BallKind
import com.example.eightballai.vision.LiveBoardState

class AimOverlayService : Service() {

    private lateinit var wm: WindowManager
    private var guide: GuideView? = null
    private var modeButton: Button? = null

    override fun onCreate() {
        super.onCreate()

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        guide = GuideView(this)

        val type =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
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

        // A separate, touchable control sits above the non-touchable drawing layer.
        val buttonType = type
        val buttonParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            buttonType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            val prefs = getSharedPreferences("overlay_controls", MODE_PRIVATE)
            x = prefs.getInt("button_x", 18).coerceAtLeast(0)
            y = prefs.getInt("button_y", 90).coerceAtLeast(0)
        }
        modeButton = Button(this).apply {
            textSize = 11f
            text = controlLabel()
            var downRawX = 0f
            var downRawY = 0f
            var startX = 0
            var startY = 0
            var dragged = false
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downRawX = event.rawX
                        downRawY = event.rawY
                        startX = buttonParams.x
                        startY = buttonParams.y
                        dragged = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - downRawX).toInt()
                        val dy = (event.rawY - downRawY).toInt()
                        if (kotlin.math.abs(dx) > 6 || kotlin.math.abs(dy) > 6) dragged = true
                        if (dragged) {
                            buttonParams.x = (startX - dx).coerceAtLeast(0)
                            buttonParams.y = (startY + dy).coerceAtLeast(0)
                            try { wm.updateViewLayout(view, buttonParams) } catch (_: Exception) { }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (dragged) {
                            getSharedPreferences("overlay_controls", MODE_PRIVATE).edit()
                                .putInt("button_x", buttonParams.x)
                                .putInt("button_y", buttonParams.y)
                                .apply()
                        } else {
                            view.performClick()
                        }
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> true
                    else -> false
                }
            }
            setOnClickListener { view ->
                val menu = PopupMenu(this@AimOverlayService, view)
                val modes = listOf(
                    "Direct shot", "Bank shot", "Kick shot", "Cushion shot",
                    "Trick shot", "Kiss shot", "Combination shot",
                    "Double bank shot", "Carom shot"
                )
                modes.forEachIndexed { index, title ->
                    menu.menu.add(0, index, index, title)
                }
                menu.menu.add(1, 100, 100, "— PLAYER BALL GROUP —")
                menu.menu.add(1, 101, 101, "Auto detect group")
                menu.menu.add(1, 102, 102, "Solids (1–7)")
                menu.menu.add(1, 103, 103, "Stripes (9–15)")
                menu.menu.add(1, 104, 104, "Mark my group cleared")
                menu.menu.add(1, 105, 105, "Reset group cleared")
                menu.setOnMenuItemClickListener { item ->
                    when (item.itemId) {
                        in 0..8 -> {
                            val selected = modes[item.itemId]
                            ShotModeSelection.current = selected
                            updateControlLabel()
                        }
                        100 -> return@setOnMenuItemClickListener true
                        101 -> {
                            GroupSelection.set(this@AimOverlayService, GroupSelection.UNKNOWN)
                            updateControlLabel()
                        }
                        102 -> {
                            GroupSelection.set(this@AimOverlayService, GroupSelection.SOLIDS)
                            updateControlLabel()
                        }
                        103 -> {
                            GroupSelection.set(this@AimOverlayService, GroupSelection.STRIPES)
                            updateControlLabel()
                        }
                        104 -> {
                            GroupSelection.setCleared(this@AimOverlayService, true)
                            updateControlLabel()
                        }
                        105 -> {
                            GroupSelection.setCleared(this@AimOverlayService, false)
                            updateControlLabel()
                        }
                    }
                    guide?.invalidate()
                    true
                }
                menu.show()
            }
        }
        wm.addView(modeButton, buttonParams)
    }

    private fun controlLabel(): String {
        val groupLabel = when (GroupSelection.get(this)) {
            GroupSelection.SOLIDS -> "SOLIDS"
            GroupSelection.STRIPES -> "STRIPES"
            else -> "AUTO"
        }
        return "SHOT: ${ShotModeSelection.current.uppercase()} • $groupLabel"
    }

    private fun updateControlLabel() {
        modeButton?.text = controlLabel()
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
        modeButton?.let { if (it.isAttachedToWindow) wm.removeView(it) }
        modeButton = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    class GuideView(context: android.content.Context) : View(context) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tablePath = Path()
        private val screenLoc = IntArray(2)
        private var cachedRecommendation: com.example.eightballai.aiming.ShotRecommendation? = null
        private var cachedSnapshotTimestamp = Long.MIN_VALUE
        private var cachedMode = ""
        private var cachedGroup = ""
        private var cachedGroupCleared = false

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

            getLocationOnScreen(screenLoc)

            val snapshot = LiveBoardState.getSnapshot()
            val statusX = (220f - screenLoc[0]).coerceAtLeast(25f)
            val statusY = (44f - screenLoc[1]).coerceAtLeast(32f)

            if (
                snapshot == null ||
                snapshot.frameWidth <= 0 ||
                snapshot.frameHeight <= 0
            ) {
                text(
                    canvas,
                    LiveBoardState.captureStatus,
                    statusX,
                    statusY,
                    Color.YELLOW
                )
                postInvalidateDelayed(200)
                return
            }

            val frameW = snapshot.frameWidth
            val frameH = snapshot.frameHeight

            if ((width >= height) != (frameW >= frameH)) {
                text(
                    canvas,
                    "Rotate to landscape to align overlay",
                    statusX,
                    statusY,
                    Color.YELLOW
                )
                postInvalidateDelayed(120)
                return
            }

            // Map normalized capture coordinates to this overlay view's actual
            // laid-out size. Android may settle the full-screen overlay bounds a
            // moment after MediaProjection starts; using frame pixels directly
            // caused the outline to appear oversized and then shrink.
            val viewScaleX = width.toFloat() / frameW.toFloat()
            val viewScaleY = height.toFloat() / frameH.toFloat()
            fun mapX(nx: Float): Float = nx * frameW * viewScaleX - screenLoc[0]
            fun mapY(ny: Float): Float = ny * frameH * viewScaleY - screenLoc[1]


            val table = snapshot.table

            if (table != null && table.corners.size == 4) {
                val tl = table.pockets.firstOrNull { it.name == "top_left" }
                val tc = table.pockets.firstOrNull { it.name == "top_center" }
                val tr = table.pockets.firstOrNull { it.name == "top_right" }
                val bl = table.pockets.firstOrNull { it.name == "bottom_left" }
                val bc = table.pockets.firstOrNull { it.name == "bottom_center" }
                val br = table.pockets.firstOrNull { it.name == "bottom_right" }

                tablePath.reset()
                // Draw only the six real cushion runs. Leaving the mouths open
                // prevents a rectangular outline from crossing through pocket cuts.
                if (tl != null && tc != null && tr != null &&
                    bl != null && bc != null && br != null
                ) {
                    tablePath.moveTo(mapX(tl.x + tl.radius), mapY(table.top))
                    tablePath.lineTo(mapX(tc.x - tc.radius), mapY(table.top))
                    tablePath.moveTo(mapX(tc.x + tc.radius), mapY(table.top))
                    tablePath.lineTo(mapX(tr.x - tr.radius), mapY(table.top))

                    tablePath.moveTo(mapX(tl.x), mapY(tl.y + tl.radius))
                    tablePath.lineTo(mapX(bl.x), mapY(bl.y - bl.radius))
                    tablePath.moveTo(mapX(tr.x), mapY(tr.y + tr.radius))
                    tablePath.lineTo(mapX(br.x), mapY(br.y - br.radius))

                    tablePath.moveTo(mapX(bl.x + bl.radius), mapY(table.bottom))
                    tablePath.lineTo(mapX(bc.x - bc.radius), mapY(table.bottom))
                    tablePath.moveTo(mapX(bc.x + bc.radius), mapY(table.bottom))
                    tablePath.lineTo(mapX(br.x - br.radius), mapY(table.bottom))
                } else {
                    tablePath.moveTo(mapX(table.corners[0].x), mapY(table.corners[0].y))
                    for (i in 1 until 4) {
                        tablePath.lineTo(mapX(table.corners[i].x), mapY(table.corners[i].y))
                    }
                    tablePath.close()
                }

                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3f
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeJoin = Paint.Join.ROUND
                paint.color = Color.argb(220, 87, 214, 160)
                canvas.drawPath(tablePath, paint)

                for (pocket in table.pockets) {
                    val cx = mapX(pocket.x)
                    val cy = mapY(pocket.y)
                    val radius = (pocket.radius * frameW * viewScaleX).coerceIn(14f, 36f)
                    val bounds = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
                    val isTop = pocket.name.startsWith("top")
                    val isCenter = pocket.name.endsWith("center")
                    val isLeft = pocket.name.endsWith("left")
                    val startAngle = when {
                        isCenter && isTop -> 0f
                        isCenter -> 180f
                        isTop && isLeft -> 0f
                        isTop -> 90f
                        isLeft -> 270f
                        else -> 180f
                    }
                    val sweepAngle = if (isCenter) 180f else 90f

                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 2.5f
                    paint.strokeCap = Paint.Cap.ROUND
                    paint.color = Color.argb(195, 0, 230, 118)
                    canvas.drawArc(bounds, startAngle, sweepAngle, false, paint)
                }
            }

            val detectedBalls = snapshot.balls
            val balls = detectedBalls.map { it.toLegacyBall() }

            var cueCount = 0
            var solidCount = 0
            var stripeCount = 0
            var eightCount = 0

            labelPaint.textSize = (frameW / 145f).coerceIn(14f, 20f)
            labelPaint.textAlign = Paint.Align.CENTER

            for (ball in detectedBalls) {
                val x = mapX(ball.x)
                val y = mapY(ball.y)
                val radius = (ball.radius * frameW * viewScaleX).coerceIn(12f, 26f)

                val strokeColor = when (ball.kind) {
                    BallKind.CUE -> {
                        cueCount++
                        Color.CYAN
                    }
                    BallKind.EIGHT -> {
                        eightCount++
                        Color.WHITE
                    }
                    BallKind.SOLID -> {
                        solidCount++
                        Color.YELLOW
                    }
                    BallKind.STRIPE -> {
                        stripeCount++
                        Color.rgb(255, 145, 0)
                    }
                }

                paint.style = Paint.Style.STROKE
                paint.strokeWidth =
                    if (ball.kind == BallKind.CUE) 4.5f else 3.5f
                paint.color = strokeColor
                canvas.drawCircle(x, y, radius, paint)

                if (ball.kind == BallKind.STRIPE) {
                    paint.strokeWidth = 2f
                    paint.color = Color.WHITE
                    canvas.drawCircle(
                        x,
                        y,
                        (radius - 4f).coerceAtLeast(4f),
                        paint
                    )
                }

            }

            val aimLine = snapshot.aimLine

            if (aimLine != null) {
                line(
                    canvas,
                    mapX(aimLine.startX),
                    mapY(aimLine.startY),
                    mapX(aimLine.endX),
                    mapY(aimLine.endY),
                    Color.CYAN,
                    5.5f
                )
            }

            // Predict where moving balls settle after the current visible aim ray.
            // Coordinates are rectified to the detected table before simulating collisions.
            val restingPredictions = if (aimLine != null && table != null && table.corners.size == 4) {
                val localBallsOrNull = balls.map { ball ->
                    table.toTablePoint(ball.x, ball.y)?.let { point ->
                        ball.copy(x = point.x, y = point.y)
                    }
                }
                val cueIndex = balls.indexOfFirst { it.kind == "cue" }
                val aimPoint = table.toTablePoint(aimLine.endX, aimLine.endY)
                if (localBallsOrNull.all { it != null } && cueIndex >= 0 && aimPoint != null) {
                    val localBalls = localBallsOrNull.filterNotNull()
                    val cueLocal = localBalls[cueIndex]
                    val aimDistance = kotlin.math.hypot(
                        (aimPoint.x - cueLocal.x).toDouble(),
                        (aimPoint.y - cueLocal.y).toDouble()
                    )
                    val powerEstimate = ShotSolver.estimatePower(aimDistance, 0.0)
                    val autoSpin = ShotSolver.suggestSpin(0.0, aimDistance)
                    ShotSolver.predictRestingPositions(
                        localBalls, cueIndex, aimPoint.x.toDouble(), aimPoint.y.toDouble(),
                        TableBounds(0.0, 1.0, 0.0, 1.0),
                        ballRadius = 1.0 / 69.0,
                        powerPercent = powerEstimate,
                        spinX = autoSpin.first.toDouble(),
                        spinY = autoSpin.second.toDouble()
                    ).mapIndexedNotNull { index, stop ->
                        val start = localBalls[index]
                        val moved = kotlin.math.hypot(stop.x - start.x, stop.y - start.y) > 0.012
                        if (!moved) null else stop
                    }
                } else emptyList()
            } else emptyList()

            for (stop in restingPredictions) {
                val stopPoint = table?.toScreenPoint(stop.x.toFloat(), stop.y.toFloat()) ?: continue
                val isCueStop = stop.kind == "cue"
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 3f
                paint.color = if (isCueStop) Color.CYAN else Color.YELLOW
                canvas.drawCircle(mapX(stopPoint.x), mapY(stopPoint.y), 10f, paint)
                paint.style = Paint.Style.FILL
                paint.color = if (isCueStop) Color.CYAN else Color.YELLOW
                canvas.drawCircle(mapX(stopPoint.x), mapY(stopPoint.y), 3.5f, paint)
                labelPaint.color = paint.color
                labelPaint.textSize = 15f
                labelPaint.textAlign = Paint.Align.CENTER
                canvas.drawText(
                    if (isCueStop) "C STOP" else "BALL STOP",
                    mapX(stopPoint.x), mapY(stopPoint.y) - 13f, labelPaint
                )
            }

            val aimHitBall = aimLine?.let { ray ->
                AutoShotAssistant.findTargetAlongAimLine(
                    balls, ray.startX, ray.startY, ray.endX, ray.endY, frameW, frameH
                )
            }
            if (aimLine != null) {
                val hitLabel = aimHitBall?.let { "BALL HIT: " + it.kind.uppercase() } ?: "CLEAR: NO BALL IN LINE"
                text(canvas, hitLabel, statusX, height - 125f,
                    if (aimHitBall != null) Color.YELLOW else Color.GREEN, 20f)
            } else {
                text(canvas, "AIM CHECK: WAITING FOR GUIDELINE", statusX, height - 125f, Color.LTGRAY, 18f)
            }

            // Multi-route preview: show a small set of clear direct-shot options
            // at once, similar to the reference video. This remains visual guidance;
            // it never sends input to the game.
            val previewGroup = GroupSelection.get(context)
            val previewCleared = GroupSelection.isCleared(context)
            if (table != null && table.corners.size == 4 && balls.any { it.kind == "cue" }) {
                val cueBall = balls.first { it.kind == "cue" }
                val cueLocal = table.toTablePoint(cueBall.x, cueBall.y)
                val localByBall = balls.mapNotNull { ball ->
                    table.toTablePoint(ball.x, ball.y)?.let { local -> ball to local }
                }
                val cueRadiusLocal = 1.0 / 69.0
                val objectBalls = localByBall.filter { it.first.kind != "cue" }
                val legalTargets = objectBalls.filter { (ball, _) ->
                    when (previewGroup) {
                        GroupSelection.SOLIDS -> ball.kind == "solid" || (previewCleared && ball.kind == "eight")
                        GroupSelection.STRIPES -> ball.kind == "stripe" || (previewCleared && ball.kind == "eight")
                        else -> ball.kind != "eight"
                    }
                }
                val localPockets = table.pockets.mapNotNull { pocket ->
                    table.toTablePoint(pocket.x, pocket.y)?.let { pocket to it }
                }
                fun segmentDistance(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
                    val dx = bx - ax
                    val dy = by - ay
                    val len2 = dx * dx + dy * dy
                    val t = if (len2 <= 1e-9) 0.0 else
                        (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
                    return kotlin.math.hypot(px - (ax + t * dx), py - (ay + t * dy))
                }
                data class PreviewPath(
                    val cueStart: com.example.eightballai.vision.Point2D,
                    val ghost: com.example.eightballai.vision.Point2D,
                    val target: com.example.eightballai.vision.Point2D,
                    val pocket: com.example.eightballai.vision.Point2D,
                    val score: Double
                )
                val previews = mutableListOf<PreviewPath>()
                if (cueLocal != null) {
                    for ((targetBall, targetLocal) in legalTargets) {
                        for ((_, pocketLocal) in localPockets) {
                            val dx = pocketLocal.x - targetLocal.x
                            val dy = pocketLocal.y - targetLocal.y
                            val len = kotlin.math.hypot(dx.toDouble(), dy.toDouble())
                            if (len < 1e-4) continue
                            val ux = dx / len
                            val uy = dy / len
                            val ghostX = targetLocal.x - ux * cueRadiusLocal * 2.0
                            val ghostY = targetLocal.y - uy * cueRadiusLocal * 2.0
                            if (ghostX !in 0.02..0.98 || ghostY !in 0.02..0.98) continue
                            val cueBlocked = objectBalls.any { (other, point) ->
                                other !== targetBall &&
                                    segmentDistance(point.x.toDouble(), point.y.toDouble(),
                                        cueLocal.x.toDouble(), cueLocal.y.toDouble(), ghostX, ghostY) <
                                        cueRadiusLocal * 2.0
                            }
                            val objectBlocked = objectBalls.any { (other, point) ->
                                other !== targetBall &&
                                    segmentDistance(point.x.toDouble(), point.y.toDouble(),
                                        targetLocal.x.toDouble(), targetLocal.y.toDouble(),
                                        pocketLocal.x.toDouble(), pocketLocal.y.toDouble()) <
                                        cueRadiusLocal * 2.0
                            }
                            if (cueBlocked || objectBlocked) continue
                            val cueDistance = kotlin.math.hypot(ghostX - cueLocal.x, ghostY - cueLocal.y)
                            val objectDistance = kotlin.math.hypot(pocketLocal.x - targetLocal.x, pocketLocal.y - targetLocal.y)
                            previews.add(
                                PreviewPath(cueLocal, com.example.eightballai.vision.Point2D(ghostX.toFloat(), ghostY.toFloat()),
                                    targetLocal, pocketLocal, cueDistance + objectDistance)
                            )
                        }
                    }
                }
                previews.sortedBy { it.score }.take(3).forEachIndexed { index, route ->
                    val ghostScreen = table.toScreenPoint(route.ghost.x, route.ghost.y) ?: return@forEachIndexed
                    val targetScreen = table.toScreenPoint(route.target.x, route.target.y) ?: return@forEachIndexed
                    val pocketScreen = table.toScreenPoint(route.pocket.x, route.pocket.y) ?: return@forEachIndexed
                    val cueScreen = table.toScreenPoint(route.cueStart.x, route.cueStart.y) ?: return@forEachIndexed
                    val alpha = 95 + (2 - index) * 35
                    line(canvas, mapX(cueScreen.x), mapY(cueScreen.y),
                        mapX(ghostScreen.x), mapY(ghostScreen.y),
                        Color.argb(alpha, 0, 220, 255), 2.8f)
                    line(canvas, mapX(targetScreen.x), mapY(targetScreen.y),
                        mapX(pocketScreen.x), mapY(pocketScreen.y),
                        Color.argb(alpha, 80, 255, 125), 2.8f)
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = 1.5f
                    paint.color = Color.argb(alpha, 255, 80, 220)
                    canvas.drawCircle(mapX(ghostScreen.x), mapY(ghostScreen.y), 5f, paint)
                }
            }

            val selectedMode = ShotModeSelection.current
            val selectedGroup = GroupSelection.get(context)
            val selectedGroupCleared = GroupSelection.isCleared(context)
            if (cachedSnapshotTimestamp != snapshot.timestampMs ||
                cachedMode != selectedMode ||
                cachedGroup != selectedGroup ||
                cachedGroupCleared != selectedGroupCleared
            ) {
                // Keep the player's visible aim target as first priority. If the
                // white guide is temporarily not detected, still calculate a legal
                // visual route from the available board rather than disabling all modes.
                cachedRecommendation = AutoShotAssistant.recommend(
                    balls, selectedGroup, selectedGroupCleared, snapshot.table, selectedMode,
                    preferredTarget = aimHitBall
                )
                cachedSnapshotTimestamp = snapshot.timestampMs
                cachedMode = selectedMode
                cachedGroup = selectedGroup
                cachedGroupCleared = selectedGroupCleared
            }
            val recommendation = cachedRecommendation

            if (recommendation != null) {
                val cue = balls.firstOrNull { it.kind == "cue" }
                val target = recommendation.target

                val mode = ShotModeSelection.current
                // Draw shot paths as a ball-width corridor so nearby object balls
                // visibly intersect the path when a collision is likely.
                val cueRadiusPx = (
                    detectedBalls.firstOrNull { it.kind == BallKind.CUE }?.radius
                        ?: 0.0092f
                    ) * frameW
                val corridorWidthPx = 6f
                val rail = table?.let { tb ->
                    val l = tb.corners.minOf { it.x }
                    val r = tb.corners.maxOf { it.x }
                    val top = tb.corners.minOf { it.y }
                    val bottom = tb.corners.maxOf { it.y }
                    listOf(
                        "left" to kotlin.math.abs(target.x - l),
                        "right" to kotlin.math.abs(r - target.x),
                        "top" to kotlin.math.abs(target.y - top),
                        "bottom" to kotlin.math.abs(bottom - target.y)
                    ).minByOrNull { it.second }?.first ?: "right"
                } ?: "right"

                fun drawRailPath(sx: Float, sy: Float, ex: Float, ey: Float, railName: String, color: Int, widthPx: Float) {
                    val tb = table
                    if (tb == null || tb.corners.size != 4) {
                        line(canvas, mapX(sx), mapY(sy), mapX(ex), mapY(ey), color, widthPx)
                        return
                    }
                    val start = tb.toTablePoint(sx, sy)
                    val end = tb.toTablePoint(ex, ey)
                    if (start == null || end == null) {
                        line(canvas, mapX(sx), mapY(sy), mapX(ex), mapY(ey), color, widthPx)
                        return
                    }
                    // Solve the cushion reflection in perspective-correct table coordinates.
                    val route = ShotSolver.oneRailPath(
                        start.x.toDouble(), start.y.toDouble(),
                        end.x.toDouble(), end.y.toDouble(),
                        railName,
                        TableBounds(0.0, 1.0, 0.0, 1.0)
                    )
                    val points = route?.points?.mapNotNull { point ->
                        tb.toScreenPoint(point.first.toFloat(), point.second.toFloat())
                    }
                    if (points == null || points.size < 3) {
                        line(canvas, mapX(sx), mapY(sy), mapX(ex), mapY(ey), color, widthPx)
                        return
                    }
                    for (i in 0 until points.lastIndex) {
                        line(
                            canvas, mapX(points[i].x), mapY(points[i].y),
                            mapX(points[i + 1].x), mapY(points[i + 1].y),
                            color, widthPx
                        )
                    }
                    paint.style = Paint.Style.FILL
                    paint.color = color
                    canvas.drawCircle(mapX(points[1].x), mapY(points[1].y), 5f, paint)
                }

                fun drawMultiRailPath(sx: Float, sy: Float, ex: Float, ey: Float, color: Int, widthPx: Float) {
                    val tb = table ?: run {
                        line(canvas, mapX(sx), mapY(sy), mapX(ex), mapY(ey), color, widthPx)
                        return
                    }
                    val start = tb.toTablePoint(sx, sy)
                    val end = tb.toTablePoint(ex, ey)
                    if (start == null || end == null) return
                    val route = ShotSolver.multiRailPath(
                        start.x.toDouble(), start.y.toDouble(),
                        end.x.toDouble(), end.y.toDouble(),
                        TableBounds(0.0, 1.0, 0.0, 1.0), 3
                    ) ?: ShotSolver.bestOneRailPath(
                        start.x.toDouble(), start.y.toDouble(),
                        end.x.toDouble(), end.y.toDouble(),
                        TableBounds(0.0, 1.0, 0.0, 1.0), 0.48f
                    ) ?: return
                    val points = route.points.mapNotNull { p ->
                        tb.toScreenPoint(p.first.toFloat(), p.second.toFloat())
                    }
                    if (points.size < 3) return
                    for (i in 0 until points.lastIndex) {
                        line(canvas, mapX(points[i].x), mapY(points[i].y),
                            mapX(points[i + 1].x), mapY(points[i + 1].y), color, widthPx)
                    }
                    paint.style = Paint.Style.FILL
                    paint.color = color
                    points.drop(1).dropLast(1).forEach {
                        canvas.drawCircle(mapX(it.x), mapY(it.y), 5f, paint)
                    }
                }

                fun bestRailForPath(sx: Float, sy: Float, ex: Float, ey: Float, fallback: String): String {
                    val tb = table ?: return fallback
                    val start = tb.toTablePoint(sx, sy) ?: return fallback
                    val end = tb.toTablePoint(ex, ey) ?: return fallback
                    return ShotSolver.bestOneRailPath(
                        start.x.toDouble(), start.y.toDouble(),
                        end.x.toDouble(), end.y.toDouble(),
                        TableBounds(0.0, 1.0, 0.0, 1.0)
                    )?.rail ?: fallback
                }

                if (cue != null) {
                    when (mode) {
                        "Bank shot" -> {
                            line(canvas,mapX(cue.x),mapY(cue.y),mapX(recommendation.ghostX),mapY(recommendation.ghostY),Color.CYAN,corridorWidthPx)
                            val bankRail = bestRailForPath(target.x,target.y,recommendation.pocketX,recommendation.pocketY,rail)
                            drawRailPath(target.x,target.y,recommendation.pocketX,recommendation.pocketY,bankRail,Color.GREEN,corridorWidthPx)
                        }
                        "Kick shot", "Cushion shot" -> {
                            val kickRail = bestRailForPath(cue.x,cue.y,recommendation.ghostX,recommendation.ghostY,rail)
                            drawRailPath(cue.x,cue.y,recommendation.ghostX,recommendation.ghostY,kickRail,Color.CYAN,corridorWidthPx)
                            line(canvas,mapX(target.x),mapY(target.y),mapX(recommendation.pocketX),mapY(recommendation.pocketY),Color.GREEN,corridorWidthPx)
                        }
                        "Trick shot" -> {
                            drawMultiRailPath(cue.x,cue.y,recommendation.ghostX,recommendation.ghostY,Color.CYAN,corridorWidthPx)
                            drawMultiRailPath(target.x,target.y,recommendation.pocketX,recommendation.pocketY,Color.GREEN,corridorWidthPx)
                        }
                        "Double bank shot" -> {
                            line(canvas,mapX(cue.x),mapY(cue.y),mapX(recommendation.ghostX),mapY(recommendation.ghostY),Color.CYAN,corridorWidthPx)
                            drawMultiRailPath(target.x,target.y,recommendation.pocketX,recommendation.pocketY,Color.GREEN,corridorWidthPx)
                        }
                        "Kiss shot", "Combination shot", "Carom shot" -> {
                            line(canvas,mapX(cue.x),mapY(cue.y),mapX(recommendation.ghostX),mapY(recommendation.ghostY),Color.CYAN,corridorWidthPx)
                            val secondary = recommendation.secondaryTarget
                            if (secondary != null) {
                                line(canvas,mapX(target.x),mapY(target.y),mapX(secondary.x),mapY(secondary.y),Color.YELLOW,corridorWidthPx)
                                val sx = recommendation.secondaryX ?: secondary.x
                                val sy = recommendation.secondaryY ?: secondary.y
                                line(canvas,mapX(sx),mapY(sy),mapX(recommendation.pocketX),mapY(recommendation.pocketY),Color.GREEN,corridorWidthPx)
                            }
                        }
                        else -> {
                            line(canvas,mapX(cue.x),mapY(cue.y),mapX(recommendation.ghostX),mapY(recommendation.ghostY),Color.CYAN,corridorWidthPx)
                            line(canvas,mapX(target.x),mapY(target.y),mapX(recommendation.pocketX),mapY(recommendation.pocketY),Color.GREEN,corridorWidthPx)
                        }
                    }
                }

                val ghostRadius = (
                    detectedBalls.firstOrNull { it.kind == BallKind.CUE }?.radius
                        ?: 0.0092f
                    ) * frameW

                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 4f
                paint.color = Color.MAGENTA

                canvas.drawCircle(
                    mapX(recommendation.ghostX),
                    mapY(recommendation.ghostY),
                    ghostRadius.coerceIn(12f, 26f),
                    paint
                )

                paint.style = Paint.Style.FILL
                paint.color = Color.GREEN

                canvas.drawCircle(
                    mapX(recommendation.pocketX),
                    mapY(recommendation.pocketY),
                    8f,
                    paint
                )

                // Estimate the cue-ball tangent direction after an idealized ball collision in rectified table space.
                // This ignores spin, speed loss, and MiniClip-specific physics.
                if (cue != null && table != null && table.corners.size == 4) {
                    val cueLocal = table.toTablePoint(cue.x, cue.y)
                    val ghostLocal = table.toTablePoint(recommendation.ghostX, recommendation.ghostY)
                    val targetLocal = table.toTablePoint(target.x, target.y)
                    val pocketLocal = table.toTablePoint(recommendation.pocketX, recommendation.pocketY)
                    if (cueLocal != null && ghostLocal != null && targetLocal != null && pocketLocal != null) {
                        val inX = ghostLocal.x - cueLocal.x
                        val inY = ghostLocal.y - cueLocal.y
                        val inLen = kotlin.math.hypot(inX.toDouble(), inY.toDouble()).toFloat().coerceAtLeast(1e-5f)
                        val outX = targetLocal.x - ghostLocal.x
                        val outY = targetLocal.y - ghostLocal.y
                        val outLen = kotlin.math.hypot(outX.toDouble(), outY.toDouble()).toFloat().coerceAtLeast(1e-5f)
                        val ix = inX / inLen
                        val iy = inY / inLen
                        val ox = outX / outLen
                        val oy = outY / outLen
                        val projection = (ix * ox + iy * oy).coerceAtLeast(0f)
                        val leaveX = ix - ox * projection
                        val leaveY = iy - oy * projection
                        val leaveLen = kotlin.math.hypot(leaveX.toDouble(), leaveY.toDouble()).toFloat()
                        if (leaveLen > 0.08f) {
                            val endLocalX = (ghostLocal.x + leaveX / leaveLen * 0.22f).coerceIn(0.02f, 0.98f)
                            val endLocalY = (ghostLocal.y + leaveY / leaveLen * 0.22f).coerceIn(0.02f, 0.98f)
                            val leaveEnd = table.toScreenPoint(endLocalX, endLocalY)
                            if (leaveEnd != null) {
                                line(
                                    canvas, mapX(recommendation.ghostX), mapY(recommendation.ghostY),
                                    mapX(leaveEnd.x), mapY(leaveEnd.y), Color.MAGENTA, 5f
                                )
                            }
                        }
                    }
                }

                text(
                    canvas,
                    "${ShotModeSelection.current} (estimated): ${recommendation.pocketName}",
                    statusX,
                    statusY + 88f,
                    Color.GREEN,
                    22f
                )

                text(
                    canvas,
                    "Angle: %.1f deg".format(recommendation.angleDegrees),
                    statusX,
                    statusY + 116f,
                    Color.WHITE,
                    21f
                )

                text(
                    canvas,
                    "Estimated power: ${recommendation.powerPercent}%",
                    statusX,
                    statusY + 144f,
                    Color.WHITE,
                    21f
                )

                text(
                    canvas,
                    "Spin estimate: X ${"%+.2f".format(recommendation.spinX)} / Y ${"%+.2f".format(recommendation.spinY)}",
                    statusX,
                    statusY + 200f,
                    Color.CYAN,
                    18f
                )
                text(
                    canvas,
                    "Geometry confidence: ${(recommendation.confidence * 100).toInt()}% (estimate)",
                    statusX,
                    statusY + 224f,
                    Color.LTGRAY,
                    17f
                )

                text(
                    canvas,
                    "Ghost ball: magenta circle",
                    statusX,
                    statusY + 172f,
                    Color.MAGENTA,
                    19f
                )
            } else {
                val message = if (aimHitBall == null) {
                    "Aim the in-game cue at a ball"
                } else {
                    "No clear " + ShotModeSelection.current.lowercase() + " route"
                }
                text(
                    canvas,
                    message,
                    statusX,
                    statusY + 88f,
                    Color.YELLOW,
                    21f
                )
            }

            paint.style = Paint.Style.FILL
            paint.textSize = 22f

            val tableStatus = if (table != null) {
                "Table: ${(table.confidence * 100).toInt()}% (${"%.1f".format(table.orientationDeg)} deg)"
            } else {
                "Searching for table..."
            }

            paint.color = if (table != null) Color.GREEN else Color.YELLOW
            canvas.drawText(tableStatus, statusX, height - 95f, paint)

            paint.color = Color.WHITE
            canvas.drawText(
                "Balls: ${detectedBalls.size} (C:$cueCount S:$solidCount ST:$stripeCount 8:$eightCount)",
                statusX,
                height - 65f,
                paint
            )

            paint.color = if (aimLine != null) Color.CYAN else Color.LTGRAY
            canvas.drawText(
                if (aimLine != null) "White guideline detected"
                else "Aim line not detected",
                statusX,
                height - 35f,
                paint
            )

            postInvalidateDelayed(100)
        }
    }
}


/** Current user-selected visual shot mode for the floating overlay. */
object ShotModeSelection {
    @Volatile
    var current: String = "Direct shot"
}
