package com.example.eightballai

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.view.Gravity
import android.graphics.Color
import com.example.eightballai.overlay.AimOverlayService

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(28, 36, 28, 36); setBackgroundColor(Color.rgb(16,24,32))
        }
        fun label(s: String, size: Float = 16f) = TextView(this).apply {
            text=s; textSize=size; setTextColor(Color.WHITE); gravity=Gravity.CENTER
            setPadding(8,16,8,16)
        }
        root.addView(label("8 BALL POOL AI", 26f))
        root.addView(label("Automatic board analysis • Advanced shot guides • Offline practice"))
        root.addView(label("This companion uses screen capture and visual analysis. It does not read or modify game memory."))
        val permission = Button(this).apply { text="Grant floating overlay permission"; setOnClickListener {
            if (!Settings.canDrawOverlays(this@MainActivity)) startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            else startOverlay()
        }}
        root.addView(permission)
        root.addView(Button(this).apply { text="Start floating aim guide"; setOnClickListener { startOverlay() } })
        root.addView(Button(this).apply { text="Open offline practice"; setOnClickListener { startActivity(Intent(this@MainActivity, PracticeActivity::class.java)) } })
        setContentView(root)
    }
    private fun startOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))); return
        }
        startService(Intent(this, AimOverlayService::class.java))
    }
}
