package com.poolpro.training

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlin.math.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { PoolApp() } }
}

private fun rack(): List<Ball> {
    val out = mutableListOf(Ball(0,.25f,.5f,type="cue"))
    val coords = listOf(
        .67f to .50f, .70f to .48f, .70f to .52f, .73f to .46f, .73f to .50f, .73f to .54f,
        .76f to .44f, .76f to .48f, .76f to .52f, .76f to .56f, .79f to .42f, .79f to .46f,
        .79f to .50f, .79f to .54f, .79f to .58f)
    coords.forEachIndexed { i,p -> out.add(Ball(i+1,p.first,p.second,type=if(i==7) "8" else "object")) }
    return out
}

@Composable fun PoolApp() {
    var balls by remember { mutableStateOf(rack()) }
    var angle by remember { mutableFloatStateOf(0f) }
    var power by remember { mutableFloatStateOf(65f) }
    var mode by remember { mutableStateOf("Aim Guide") }
    var difficulty by remember { mutableStateOf("Medium") }
    var showPaths by remember { mutableStateOf(true) }
    var prediction by remember { mutableStateOf(Physics.predict(balls,angle,power/100f)) }
    MaterialTheme(colorScheme = darkColorScheme(primary=Color(0xFF57D6A0), background=Color(0xFF101820), surface=Color(0xFF18252E))) {
        Column(Modifier.fillMaxSize().background(Color(0xFF101820)).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("8 BALL POOL PRO", style=MaterialTheme.typography.headlineSmall, color=Color.White)
            Text("Offline training simulator", color=Color.LightGray)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                listOf("Aim Guide","Practice Bot","Shot Types").forEach { s ->
                    FilterChip(selected=mode==s,onClick={mode=s},label={Text(s)})
                }
            }
            Spacer(Modifier.height(10.dp))
            PoolTable(balls,prediction,showPaths,Modifier.fillMaxWidth().height(300.dp)) { x,y ->
                balls = balls.map { if(it.type=="cue") it.copy(x=x.coerceIn(.10f,.88f),y=y.coerceIn(.12f,.88f)) else it }
                prediction=Physics.predict(balls,angle,power/100f)
            }
            Spacer(Modifier.height(10.dp))
            Text("Aim angle: ${angle.toInt()}°",color=Color.White)
            Slider(value=angle,onValueChange={angle=it;prediction=Physics.predict(balls,angle,power/100f)},valueRange=0f..359f)
            Text("Power: ${power.toInt()}%",color=Color.White)
            Slider(value=power,onValueChange={power=it;prediction=Physics.predict(balls,angle,power/100f)},valueRange=5f..100f)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Button(onClick={prediction=Physics.predict(balls,angle,power/100f);showPaths=true}) { Text("Predict shot") }
                OutlinedButton(onClick={balls=rack();prediction=Physics.predict(balls,angle,power/100f)}) { Text("Reset table") }
            }
            Row(verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(checked=showPaths,onCheckedChange={showPaths=it})
                Text("Show aim and ball paths",color=Color.White)
            }
            Text(prediction.note,color=Color(0xFF57D6A0))
            if(mode=="Practice Bot") {
                Text("Bot difficulty",color=Color.White)
                Row { listOf("Easy","Medium","Hard").forEach { FilterChip(selected=difficulty==it,onClick={difficulty=it},label={Text(it)}) } }
                Button(onClick={
                    // Deterministic local practice opponent: chooses a difficulty-dependent aim adjustment.
                    val offset=when(difficulty){"Easy"->-18f;"Hard"->4f;else->-7f}
                    angle=(angle+offset+360f)%360f
                    prediction=Physics.predict(balls,angle,power/100f)
                }) { Text("Bot chooses a practice shot") }
                Text("The bot is a training opponent that recommends a shot; it does not connect to the commercial game.",color=Color.LightGray)
            }
            if(mode=="Shot Types") {
                Text("Shot presets",color=Color.White)
                listOf("Straight shot","Bank shot","Double bank","Combination").forEachIndexed { i,s ->
                    OutlinedButton(onClick={angle=when(i){0->0f;1->35f;2->55f;else->8f};prediction=Physics.predict(balls,angle,power/100f)}) { Text(s) }
                }
                Text("Preset angles are starting points. Adjust the guide to match the layout.",color=Color.LightGray)
            }
            Spacer(Modifier.height(16.dp))
            Text("Tip: Tap inside the table to reposition the cue ball. All calculations run locally; no internet is required.",color=Color.LightGray)
        }
    }
}

@Composable private fun PoolTable(balls:List<Ball>,pred:Prediction,paths:Boolean,modifier:Modifier,onTap:(Float,Float)->Unit) {
    Canvas(modifier.pointerInput(Unit){detectTapGestures { p -> onTap((p.x/size.width).coerceIn(0f,1f),(p.y/size.height).coerceIn(0f,1f)) }}.then(modifier)) {
        val w=size.width; val h=size.height
        drawRoundRect(Color(0xFF6B3F25),cornerRadius=androidx.compose.ui.geometry.CornerRadius(22f))
        drawRoundRect(Color(0xFF0A513D),topLeft=Offset(w*.045f,h*.045f),size=androidx.compose.ui.geometry.Size(w*.91f,h*.91f),cornerRadius=androidx.compose.ui.geometry.CornerRadius(18f))
        drawRect(Color(0xFF147653),topLeft=Offset(w*.08f,h*.09f),size=androidx.compose.ui.geometry.Size(w*.84f,h*.82f))
        for(x in listOf(.08f,.5f,.92f)) for(y in listOf(.09f,.91f)) drawCircle(Color.Black, w*.035f,Offset(w*x,h*y))
        for(y in listOf(.5f)) for(x in listOf(.08f,.92f)) drawCircle(Color.Black,w*.035f,Offset(w*x,h*y))
        if(paths && pred.cuePath.size>1) {
            val pts=pred.cuePath.map{Offset(w*it.x,h*it.y)}
            for(i in 0 until pts.size-1) drawLine(Color(0xFFFFD54F),pts[i],pts[i+1],strokeWidth=3f)
        }
        if(paths && pred.objectPath.size>1) {
            val pts=pred.objectPath.map{Offset(w*it.x,h*it.y)}
            for(i in 0 until pts.size-1) drawLine(Color(0xFF64B5F6),pts[i],pts[i+1],strokeWidth=2f,pathEffect=PathEffect.dashPathEffect(floatArrayOf(8f,7f)))
        }
        balls.forEach { b ->
            val c=when(b.type){"cue"->Color.White;"8"->Color.Black;else->listOf(Color.Red,Color.Yellow,Color.Blue,Color.Magenta,Color(0xFFFF9800))[b.id%5]}
            drawCircle(Color.Black.copy(alpha=.35f),w*.021f,Offset(w*b.x+2,h*b.y+2))
            drawCircle(c,w*.020f,Offset(w*b.x,h*b.y))
            if(b.type=="8") drawCircle(Color.White,w*.006f,Offset(w*b.x,h*b.y))
        }
    }
}
