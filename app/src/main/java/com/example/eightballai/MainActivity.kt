
package com.example.eightballai

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.graphics.Color
import com.example.eightballai.capture.ScreenCaptureManager
import com.example.eightballai.overlay.AimOverlayService

class MainActivity : Activity() {

    private var pendingOnlineStart = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 36, 28, 36)
        }

        fun label(s: String, size: Float = 16f) =
            TextView(this).apply {
                text = s
                textSize = size
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(8, 16, 8, 16)
            }

        root.addView(label("8 BALL POOL AI", 26f))
        root.addView(label("Visual screen capture • Aim guide • Offline practice"))

        root.addView(Button(this).apply {
            text = "Grant Floating Overlay Permission"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                    )
                } else {
                    startOverlay()
                }
            }
        })

        root.addView(Button(this).apply {
            text = "Start Online Match Assistant"
            setOnClickListener {
                startOnlineAssistant()
            }
        })

        root.addView(Button(this).apply {
            text = "Start Screen Capture"
            setOnClickListener {
                ScreenCaptureManager.requestPermission(this@MainActivity)
            }
        })

        root.addView(Button(this).apply {
            text = "Stop Screen Capture"
            setOnClickListener {
                ScreenCaptureManager.stopCapture(this@MainActivity)
            }
        })

        root.addView(Button(this).apply {
            text = "Start Floating Aim Guide"
            setOnClickListener {
                startOverlay()
            }
        })

        root.addView(Button(this).apply {
            text = "Open Offline Practice"
            setOnClickListener {
                startActivity(
                    Intent(this@MainActivity, PracticeActivity::class.java)
                )
            }
        })


        val groupTitle = TextView(this).apply {
            text = "MY BALL GROUP"
            setTextColor(Color.WHITE)
            textSize = 17f
            setPadding(0, 22, 0, 8)
        }
        root.addView(groupTitle)

        val groupChoices = android.widget.RadioGroup(this).apply {
            orientation = android.widget.RadioGroup.VERTICAL
        }
        val choices = listOf(
            "Solids (1–7)" to com.example.eightballai.aiming.GroupSelection.SOLIDS,
            "Stripes (9–15)" to com.example.eightballai.aiming.GroupSelection.STRIPES,
            "Unknown (both groups)" to com.example.eightballai.aiming.GroupSelection.UNKNOWN
        )
        val saved = com.example.eightballai.aiming.GroupSelection.get(this)
        choices.forEach { (label, value) ->
            val radio = android.widget.RadioButton(this).apply {
                text = label
                tag = value
                setTextColor(Color.WHITE)
                isChecked = saved == value
            }
            groupChoices.addView(radio)
        }
        var clearedCheck: android.widget.CheckBox? = null
        groupChoices.setOnCheckedChangeListener { rg, id ->
            rg.findViewById<android.widget.RadioButton>(id)?.tag?.toString()?.let {
                com.example.eightballai.aiming.GroupSelection.set(this, it)
                com.example.eightballai.aiming.GroupSelection.setCleared(this, false)
                clearedCheck?.isChecked = false
            }
        }
        root.addView(groupChoices)

        clearedCheck = android.widget.CheckBox(this).apply {
            text = "My group cleared — 8-ball is now legal"
            setTextColor(Color.WHITE)
            isChecked = com.example.eightballai.aiming.GroupSelection.isCleared(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                com.example.eightballai.aiming.GroupSelection.setCleared(this@MainActivity, checked)
            }
        }
        root.addView(clearedCheck)


        // Scrolls when the buttons do not fit, for example in landscape, and stays clear of the system bars.
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.rgb(16, 24, 32))
            isFillViewport = true
            fitsSystemWindows = true
            addView(root)
        })
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == ScreenCaptureManager.REQUEST_CAPTURE) {
            if (resultCode == Activity.RESULT_OK && data != null) {
                ScreenCaptureManager.startCapture(
                    this,
                    resultCode,
                    data
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()

        if (pendingOnlineStart) {
            pendingOnlineStart = false
            if (Settings.canDrawOverlays(this)) {
                startOverlay()
                ScreenCaptureManager.requestPermission(this)
            }
        }
    }

    private fun startOnlineAssistant() {
        if (!Settings.canDrawOverlays(this)) {
            pendingOnlineStart = true
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
            return
        }

        startOverlay()
        ScreenCaptureManager.requestPermission(this)
    }

    private fun startOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
            return
        }

        startService(Intent(this, AimOverlayService::class.java))
    }
}
