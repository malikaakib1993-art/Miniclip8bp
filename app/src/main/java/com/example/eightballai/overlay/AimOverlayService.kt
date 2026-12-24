package com.example.eightballai.overlay

import android.app.Service
import android.content.Intent
import android.graphics.*
import android.os.IBinder
import android.view.*
import android.widget.TextView
import android.graphics.PixelFormat
import com.example.eightballai.vision.BoardDetector
import com.example.eightballai.aiming.ShotSolver

class AimOverlayService : Service() {
    private lateinit var wm: WindowManager
    private var guide: GuideView? = null
    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        guide = GuideView(this)
        val type = if (android.os.Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT)
        wm.addView(guide, params)
    }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY
    override fun onDestroy() { guide?.let { wm.removeView(it) }; guide=null; super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null

    class GuideView(context: android.content.Context) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private var balls = BoardDetector.demoBalls()
        override fun onDraw(c: Canvas) {
            super.onDraw(c)
            // Demo visualization until the user grants a MediaProjection capture session.
            val sx = width / 1000f; val sy = height / 1000f
            val table = RectF(width*.08f, height*.18f, width*.92f, height*.82f)
            p.color = Color.argb(175, 8, 65, 48); p.style=Paint.Style.STROKE; p.strokeWidth=5f
            c.drawRoundRect(table, 24f,24f,p)
            p.color=Color.WHITE; p.style=Paint.Style.FILL
            balls.forEach { b -> c.drawCircle(b.x*width, b.y*height, 13f, p) }
            val cue=balls.first(); val target=balls.getOrNull(1) ?: cue
            val result=ShotSolver.straight(cue, target)
            p.color=Color.CYAN; p.strokeWidth=4f; p.style=Paint.Style.STROKE
            c.drawLine(cue.x*width,cue.y*height,target.x*width,target.y*height,p)
            p.color=Color.YELLOW; p.style=Paint.Style.FILL; p.textSize=30f
            c.drawText("8 Ball Pool AI • sample guide", 30f, 55f,p)
            c.drawText("Grant screen capture in the next version to analyze live board",30f,height-45f,p)
        }
    }
}
