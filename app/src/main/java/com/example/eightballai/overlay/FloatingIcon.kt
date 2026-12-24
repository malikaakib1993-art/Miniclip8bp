package com.example.eightballai.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import kotlin.math.abs

/** A small 8-ball that floats over other apps. Drag it to move it, tap it to open or close its menu. */
class FloatingIcon(
    private val context: Context,
    private val wm: WindowManager,
    private val windowType: Int,
    private val onToggleGuide: () -> Boolean,
    private val onPractice: () -> Unit,
    private val onStop: () -> Unit,
) {
    private fun dp(value: Int) = (value * context.resources.displayMetrics.density).toInt()

    private val root = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    internal val icon = IconView(context)

    internal val guideButton = menuButton("Hide guide") { showGuideState(onToggleGuide()) }

    internal val menu = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
        background = GradientDrawable().apply {
            setColor(Color.rgb(16, 24, 32))
            setStroke(dp(1), Color.rgb(87, 214, 160))
            cornerRadius = dp(12).toFloat()
        }
        setPadding(dp(6), dp(6), dp(6), dp(6))
        addView(guideButton)
        addView(menuButton("Practice shots") { closeMenu(); onPractice() })
        addView(menuButton("Stop") { onStop() })
    }

    internal val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        windowType,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = 0
        y = context.resources.displayMetrics.heightPixels / 6
    }

    internal val view: View get() = root

    fun show() {
        root.addView(icon, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(menu, LinearLayout.LayoutParams(dp(170), LinearLayout.LayoutParams.WRAP_CONTENT))
        icon.setOnClickListener {
            menu.visibility = if (menu.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
        listenForDrag()
        wm.addView(root, params)
    }

    fun remove() = wm.removeView(root)

    fun showGuideState(visible: Boolean) {
        guideButton.text = if (visible) "Hide guide" else "Show guide"
    }

    private fun closeMenu() {
        menu.visibility = View.GONE
    }

    private fun menuButton(label: String, action: () -> Unit) = Button(context).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action() }
    }

    @SuppressLint("ClickableViewAccessibility") // A tap still goes through performClick.
    private fun listenForDrag() {
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        icon.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (abs(dx) > slop || abs(dy) > slop) dragging = true
                    if (dragging) {
                        val screen = screenSize()
                        params.x = (startX + dx.toInt()).coerceIn(0, (screen.first - v.width).coerceAtLeast(0))
                        params.y = (startY + dy.toInt()).coerceIn(0, (screen.second - v.height).coerceAtLeast(0))
                        wm.updateViewLayout(root, params)
                    }
                }
                MotionEvent.ACTION_UP -> if (!dragging) v.performClick()
            }
            true
        }
    }

    private fun screenSize(): Pair<Int, Int> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val m = context.resources.displayMetrics
            m.widthPixels to m.heightPixels
        }

    class IconView(context: Context) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }

        init {
            contentDescription = "8 Ball Pool AI menu"
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = minOf(cx, cy) * 0.94f
            paint.color = Color.rgb(87, 214, 160)
            canvas.drawCircle(cx, cy, r, paint)
            paint.color = Color.BLACK
            canvas.drawCircle(cx, cy, r * 0.9f, paint)
            paint.color = Color.WHITE
            canvas.drawCircle(cx, cy, r * 0.48f, paint)
            paint.color = Color.BLACK
            paint.textSize = r * 0.75f
            canvas.drawText("8", cx, cy + r * 0.27f, paint)
        }
    }
}
