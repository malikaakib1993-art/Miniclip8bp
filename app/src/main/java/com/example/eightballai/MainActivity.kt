package com.example.eightballai

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import com.example.eightballai.aiming.GroupSelection
import com.example.eightballai.capture.ScreenCaptureManager
import com.example.eightballai.overlay.AimOverlayService
import com.example.eightballai.vision.LiveBoardState

class MainActivity : Activity() {

    private var pendingOnlineStart = false
    private var statusText: TextView? = null
    private var groupClearedCheck: CheckBox? = null

    private val bg = Color.rgb(10, 16, 29)
    private val cardBg = Color.rgb(20, 30, 48)
    private val accent = Color.rgb(43, 214, 169)
    private val muted = Color.rgb(157, 174, 196)
    private val white = Color.rgb(242, 247, 255)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun panel(): GradientDrawable = GradientDrawable().apply {
        setColor(cardBg)
        cornerRadius = dp(20).toFloat()
        setStroke(dp(1), Color.rgb(42, 58, 82))
    }

    private fun label(
        value: String,
        size: Float,
        color: Int = white,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setPadding(dp(2), dp(3), dp(2), dp(3))
    }

    private fun card(title: String, subtitle: String? = null): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(15), dp(18), dp(17))
            background = panel()
            addView(label(title, 16f, white, true))
            if (subtitle != null) {
                addView(label(subtitle, 12f, muted))
            }
        }
    }

    private fun actionButton(
        title: String,
        primary: Boolean = false,
        onClick: () -> Unit
    ): Button = Button(this).apply {
        text = title
        textSize = 13f
        isAllCaps = false
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(if (primary) Color.rgb(8, 25, 29) else white)
        background = GradientDrawable().apply {
            cornerRadius = dp(13).toFloat()
            setColor(if (primary) accent else Color.rgb(37, 52, 74))
            if (!primary) setStroke(dp(1), Color.rgb(65, 83, 109))
        }
        setPadding(dp(12), dp(5), dp(12), dp(5))
        minHeight = dp(48)
        setOnClickListener { onClick() }
    }

    private fun addAction(parent: LinearLayout, title: String, primary: Boolean = false, onClick: () -> Unit) {
        val button = actionButton(title, primary, onClick)
        parent.addView(button, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(50)
        ).apply { topMargin = dp(10) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(24))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(bg, Color.rgb(13, 29, 43), Color.rgb(10, 16, 29))
            )
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(8), dp(4), dp(18))
        }
        header.addView(label("8 BALL POOL", 13f, accent, true))
        header.addView(label("AI SHOT ASSISTANT", 27f, white, true))
        header.addView(label("Live visual guidance  •  Offline practice", 13f, muted))
        root.addView(header)

        val statusCard = card("SYSTEM STATUS", "Screen analysis and overlay connection")
        val currentStatus = label(LiveBoardState.captureStatus, 12f, muted)
        statusText = currentStatus
        statusCard.addView(currentStatus)
        root.addView(statusCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14) })

        val liveCard = card("LIVE MATCH", "Use the floating guide alongside your game")
        addAction(liveCard, "Start Online Match Assistant", true) {
            startOnlineAssistant()
        }
        val captureRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val startCapture = actionButton("Start Capture") {
            ScreenCaptureManager.requestPermission(this@MainActivity)
        }
        val stopCapture = actionButton("Stop Capture") {
            ScreenCaptureManager.stopCapture(this@MainActivity)
            updateStatus()
        }
        captureRow.addView(startCapture, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            topMargin = dp(9); rightMargin = dp(5)
        })
        captureRow.addView(stopCapture, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
            topMargin = dp(9); leftMargin = dp(5)
        })
        liveCard.addView(captureRow)
        addAction(liveCard, "Start Floating Aim Guide") { startOverlay() }
        root.addView(liveCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14) })

        val groupCard = card("MY BALL GROUP", "Choose your legal object-ball set")
        val choices = RadioGroup(this).apply { orientation = RadioGroup.VERTICAL }
        val options = listOf(
            "Solids  ·  1–7" to GroupSelection.SOLIDS,
            "Stripes  ·  9–15" to GroupSelection.STRIPES,
            "Auto / not decided" to GroupSelection.UNKNOWN
        )
        val saved = GroupSelection.get(this)
        var selectedId = View.NO_ID
        options.forEach { (title, value) ->
            val radio = RadioButton(this).apply {
                id = View.generateViewId()
                text = title
                tag = value
                textSize = 13f
                setTextColor(white)
                buttonTintList = android.content.res.ColorStateList.valueOf(accent)
                setPadding(dp(4), dp(5), dp(4), dp(5))
                if (saved == value) selectedId = id
            }
            choices.addView(radio)
        }
        if (selectedId != View.NO_ID) choices.check(selectedId)
        choices.setOnCheckedChangeListener { group, checkedId ->
            group.findViewById<RadioButton>(checkedId)?.tag?.toString()?.let { value ->
                GroupSelection.set(this, value)
                GroupSelection.setCleared(this, false)
                groupClearedCheck?.isChecked = false
            }
        }
        groupCard.addView(choices)

        val clearedCheck = CheckBox(this).apply {
            text = "My group cleared — 8-ball is legal"
            textSize = 12f
            setTextColor(white)
            buttonTintList = android.content.res.ColorStateList.valueOf(accent)
            isChecked = GroupSelection.isCleared(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                GroupSelection.setCleared(this@MainActivity, checked)
            }
        }
        groupClearedCheck = clearedCheck
        groupCard.addView(clearedCheck)
        root.addView(groupCard, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(14) })

        val practiceCard = card("PRACTICE & SETUP", "Train offline or adjust overlay access")
        addAction(practiceCard, "Open Offline Practice") {
            startActivity(Intent(this@MainActivity, PracticeActivity::class.java))
        }
        addAction(practiceCard, "Floating Overlay Permission") {
            if (!Settings.canDrawOverlays(this@MainActivity)) {
                startActivity(Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                ))
            } else {
                startOverlay()
            }
        }
        root.addView(practiceCard)

        val footer = label("VISUAL ASSISTANCE ONLY  •  YOU CONTROL EVERY SHOT", 10f, muted, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, dp(2))
        }
        root.addView(footer)

        setContentView(ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
            addView(root)
        })
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
        if (pendingOnlineStart) {
            pendingOnlineStart = false
            if (Settings.canDrawOverlays(this)) {
                startOverlay()
                ScreenCaptureManager.requestPermission(this)
            }
        }
    }

    private fun updateStatus() {
        statusText?.text = if (LiveBoardState.isLive) {
            "LIVE  •  ${LiveBoardState.frameWidth}×${LiveBoardState.frameHeight}\n${LiveBoardState.captureStatus}"
        } else {
            LiveBoardState.captureStatus
        }
    }

    private fun startOnlineAssistant() {
        if (!Settings.canDrawOverlays(this)) {
            pendingOnlineStart = true
            startActivity(Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            ))
            return
        }
        startOverlay()
        ScreenCaptureManager.requestPermission(this)
    }

    private fun startOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            ))
            return
        }
        startService(Intent(this, AimOverlayService::class.java))
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == ScreenCaptureManager.REQUEST_CAPTURE) {
            if (resultCode == Activity.RESULT_OK && data != null) {
                ScreenCaptureManager.startCapture(this, resultCode, data)
            }
        }
    }
}
