package com.example.eightballai.practice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

private val Background = Color(0xFF101820)
private val Accent = Color(0xFF57D6A0)

/** Wooden rail around the cloth, in table units. */
private const val RAIL = 0.09
private const val FULL_WIDTH = PoolTable.WIDTH + RAIL * 2
private const val FULL_HEIGHT = PoolTable.HEIGHT + RAIL * 2

@Composable
fun PracticeScreen(game: PracticeGame) {
    LaunchedEffect(game.moving) {
        var last = 0L
        while (game.moving) {
            withFrameNanos { now ->
                if (last != 0L) game.advance(((now - last) / 1e9).coerceAtMost(0.05))
                last = now
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Background, surface = Color(0xFF18252E))) {
        // The table stays put. Only the controls scroll.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Background)
                .safeDrawingPadding()
                .padding(16.dp),
        ) {
            if (maxWidth > maxHeight) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.weight(1.4f).fillMaxHeight(), contentAlignment = Alignment.Center) { Table(game) }
                    Controls(game, Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Table(game)
                    Controls(game, Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun Controls(game: PracticeGame, modifier: Modifier) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Room for two lines, so the sliders do not move while the text changes.
        Text(statusText(game), color = Accent, minLines = 2, modifier = Modifier.testTag("status"))
        ChipRow(PracticeGame.Mode.entries, game.mode, { it.label }) { game.mode = it }

        Text("Aim angle: ${String.format(Locale.US, "%.1f", game.angle)}°", color = Color.White)
        Slider(
            value = game.angle.toFloat(),
            onValueChange = { game.aim(it.toDouble()) },
            valueRange = 0f..359.9f, // 360 is the same as 0 and would throw the thumb back to the start
            enabled = !game.moving,
        )
        ScrollingRow {
            listOf(-1.0, -0.1, 0.1, 1.0).forEach { change ->
                OutlinedButton(onClick = { game.aim(game.angle + change) }, enabled = !game.moving) {
                    Text(String.format(Locale.US, "%+.1f°", change))
                }
            }
        }
        Text("Power: ${(game.power * 100).roundToInt()}%", color = Color.White)
        Slider(
            value = game.power.toFloat(),
            onValueChange = { game.changePower(it.toDouble()) },
            valueRange = PracticeGame.MIN_POWER.toFloat()..1f,
            enabled = !game.moving,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = game::shoot, enabled = !game.moving) { Text("Shoot") }
            OutlinedButton(onClick = game::reset) { Text("Reset table") }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = game.showPaths, onCheckedChange = { game.showPaths = it })
            Text("Show aim and ball paths", color = Color.White)
        }

        when (game.mode) {
            PracticeGame.Mode.AIM -> Unit
            PracticeGame.Mode.BOT -> {
                Text("Bot difficulty", color = Color.White)
                ChipRow(Difficulty.entries, game.difficulty, { it.label }) { game.difficulty = it }
                Button(onClick = game::letBotAim, enabled = !game.moving) { Text("Bot chooses a shot") }
            }
            PracticeGame.Mode.PRESETS -> {
                Text("Each preset sets up its own table.", color = Color.LightGray)
                ShotPreset.entries.forEach { preset ->
                    OutlinedButton(onClick = { game.usePreset(preset) }, enabled = !game.moving) {
                        Text(preset.label)
                    }
                }
            }
        }

        Text(
            "Drag on the table to aim. Tap an empty spot to move the cue ball.",
            color = Color.LightGray,
        )
    }
}

private fun statusText(game: PracticeGame): String {
    if (game.moving) return "Balls are rolling..."
    val p = game.prediction
    val preview = when {
        !game.showPaths -> ""
        p.hitBall == null -> "Aim: no ball will be hit."
        CUE_ID in p.potted -> "Aim: careful, the cue ball will be potted."
        p.potted.isNotEmpty() -> "Aim: will pot ${p.potted.joinToString()}."
        else -> "Aim: hits ball ${p.hitBall}, no pot."
    }
    return listOf(game.message, preview).filter { it.isNotEmpty() }.joinToString("\n")
}

@Composable
private fun <T> ChipRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    ScrollingRow {
        options.forEach { option ->
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label(option)) })
        }
    }
}

@Composable
private fun ScrollingRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
private fun Table(game: PracticeGame) {
    val ratio = (FULL_WIDTH / FULL_HEIGHT).toFloat()
    Canvas(
        modifier = Modifier
            .aspectRatio(ratio)
            .testTag("table")
            .pointerInput(game) {
                detectTapGestures { p ->
                    val scale = size.width / FULL_WIDTH
                    game.moveCue(p.x / scale - RAIL, p.y / scale - RAIL)
                }
            }
            .pointerInput(game) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val scale = size.width / FULL_WIDTH
                    game.aimAt(change.position.x / scale - RAIL, change.position.y / scale - RAIL)
                }
            },
    ) {
        val scale = size.width / FULL_WIDTH
        fun px(units: Double) = (units * scale).toFloat()
        fun at(x: Double, y: Double) = Offset(px(x + RAIL), px(y + RAIL))

        drawRoundRect(Color(0xFF6B3F25), cornerRadius = CornerRadius(px(0.06)))
        drawRect(
            Color(0xFF147653),
            topLeft = at(0.0, 0.0),
            size = Size(px(PoolTable.WIDTH), px(PoolTable.HEIGHT)),
        )
        PoolTable.pockets.forEach { drawCircle(Color.Black, px(PoolTable.pocketRadius(it)), at(it.x, it.y)) }

        if (game.showPaths && !game.moving) {
            drawTrail(game.prediction.cuePath.map { at(it.x, it.y) }, Color(0xFFFFD54F), Stroke(1.5.dp.toPx()))
            drawTrail(
                game.prediction.hitPath.map { at(it.x, it.y) },
                Color(0xFF64B5F6),
                Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 7f))),
            )
        }

        game.balls.forEach { b ->
            val centre = at(b.x, b.y)
            val r = px(PoolTable.BALL_RADIUS)
            val striped = b.id > EIGHT_ID
            drawCircle(if (striped) Color.White else ballColor(b.id), r, centre)
            if (striped) drawCircle(ballColor(b.id), r * 0.65f, centre)
            if (b.id == EIGHT_ID) drawCircle(Color.White, r * 0.35f, centre)
        }
    }
}

private fun DrawScope.drawTrail(points: List<Offset>, color: Color, stroke: Stroke) {
    if (points.size < 2) return
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
    }
    drawPath(path, color, style = stroke)
}

private fun ballColor(id: Int): Color = when (id) {
    CUE_ID -> Color.White
    EIGHT_ID -> Color.Black
    1, 9 -> Color(0xFFF4B93B)
    2, 10 -> Color(0xFF2F7AE5)
    3, 11 -> Color(0xFFD9433E)
    4, 12 -> Color(0xFF7B4CC9)
    5, 13 -> Color(0xFFEB7D2A)
    6, 14 -> Color(0xFF1E8F5C)
    else -> Color(0xFF8E2B3A)
}
