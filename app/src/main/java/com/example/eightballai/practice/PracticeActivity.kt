package com.example.eightballai

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.*
import com.example.eightballai.aiming.Ball
import com.example.eightballai.aiming.ShotSolver

class PracticeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; gravity=Gravity.CENTER; setPadding(20,20,20,20); setBackgroundColor(Color.rgb(16,24,32)) }
        val title=TextView(this).apply { text="Offline shot practice"; textSize=24f; setTextColor(Color.WHITE) }
        val result=TextView(this).apply { text="Choose a shot to calculate a guide."; textSize=18f; setTextColor(Color.WHITE); setPadding(8,24,8,24) }
        root.addView(title); root.addView(result)
        fun action(name:String, fn:()->String) { root.addView(Button(this).apply { text=name; setOnClickListener { result.text=fn() } }) }
        val cue=Ball(.28f,.52f,"cue"); val obj=Ball(.63f,.43f,"object")
        action("Straight shot") { "Straight angle: %.1f°".format(ShotSolver.straight(cue,obj).angleDegrees) }
        action("One-rail bank") { "One-rail bank angle: %.1f°".format(ShotSolver.bank(cue,obj,1).angleDegrees) }
        action("Two-rail bank") { "Two-rail bank angle: %.1f°".format(ShotSolver.bank(cue,obj,2).angleDegrees) }
        action("Kick from top rail") { "Kick angle: %.1f°".format(ShotSolver.kick(cue,obj,"top").angleDegrees) }
        action("Spin demo") { val s=ShotSolver.spinOffset(.7f,.5f,.8f); "Spin offset: x=%.3f, y=%.3f".format(s.first,s.second) }
        setContentView(root)
    }
}
