
package com.example.eightballai

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Color
import com.example.eightballai.capture.ScreenCaptureManager
import com.example.eightballai.overlay.AimOverlayService

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 36, 28, 36)
            setBackgroundColor(Color.rgb(16, 24, 32))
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
            text = "Stop Floating Aim Guide"
            setOnClickListener {
                stopService(Intent(this@MainActivity, AimOverlayService::class.java))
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

        setContentView(root)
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
