package com.example.eightballai.practice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.abs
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Background)
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Offline practice", style = MaterialTheme.typography.headlineSmall, color = Color.White)
            ChipRow(PracticeGame.Mode.entries, game.mode, { it.label }) { game.changeMode(it) }
            game.match?.let { MatchBar(it) }
            Table(game, Modifier.align(Alignment.CenterHorizontally))
            Text(statusText(game), color = Accent, modifier = Modifier.testTag("status"))

            Text("Aim angle: ${String.format(Locale.US, "%.1f", game.angle)}°", color = Color.White)
            Slider(
                value = game.angle.toFloat(),
                onValueChange = { game.aim(it.toDouble()) },
                valueRange = 0f..360f,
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
            SpinControl(game)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = game::shoot, enabled = game.canShoot) { Text("Shoot") }
                OutlinedButton(onClick = game::reset) { Text("Reset table") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = game.showPaths, onCheckedChange = { game.showPaths = it })
                Text("Show aim and ball paths", color = Color.White)
            }

            when (game.mode) {
                PracticeGame.Mode.AIM, PracticeGame.Mode.MATCH -> Unit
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
                if (game.canMoveCue) "Drag on the table to aim. Tap an empty spot to move the cue ball."
                else "Drag on the table to aim.",
                color = Color.LightGray,
            )
        }
    }
}

@Composable
private fun MatchBar(match: MatchState) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        for (player in 1..2) {
            val active = match.winner == null && match.player == player
            Text(
                "${if (active) "▶ " else ""}Player $player: ${match.groupOf(player)?.label ?: "open"}",
                color = if (active) Accent else Color.LightGray,
            )
        }
    }
}

@Composable
private fun SpinControl(game: PracticeGame) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(
            Modifier
                .size(88.dp)
                .testTag("spin")
                .pointerInput(game) {
                    detectTapGestures { p -> game.changeSpin(p.x * 2.0 / size.width - 1, 1 - p.y * 2.0 / size.height) }
                }
                .pointerInput(game) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val p = change.position
                        game.changeSpin(p.x * 2.0 / size.width - 1, 1 - p.y * 2.0 / size.height)
                    }
                },
        ) {
            val r = size.minDimension / 2
            drawCircle(Color.White, r)
            drawLine(Color.LightGray, Offset(center.x - r, center.y), Offset(center.x + r, center.y))
            drawLine(Color.LightGray, Offset(center.x, center.y - r), Offset(center.x, center.y + r))
            val dot = r * 0.14f
            drawCircle(
                Color(0xFFD9433E),
                dot,
                Offset(
                    center.x + game.spin.side.toFloat() * (r - dot),
                    center.y - game.spin.top.toFloat() * (r - dot),
                ),
            )
        }
        Column {
            Text("Spin: ${spinText(game.spin)}", color = Color.White)
            OutlinedButton(onClick = { game.changeSpin(0.0, 0.0) }, enabled = !game.moving) { Text("No spin") }
        }
    }
}

private fun spinText(spin: Spin): String {
    val parts = mutableListOf<String>()
    if (abs(spin.top) >= 0.05) parts += "${if (spin.top > 0) "follow" else "draw"} ${(abs(spin.top) * 100).roundToInt()}%"
    if (abs(spin.side) >= 0.05) parts += "${if (spin.side > 0) "right" else "left"} ${(abs(spin.side) * 100).roundToInt()}%"
    return parts.joinToString(", ").ifEmpty { "none" }
}

private fun statusText(game: PracticeGame): String {
    if (game.moving) return "Balls are rolling..."
    if (game.match?.winner != null) return game.message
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
private fun Table(game: PracticeGame, modifier: Modifier) {
    val ratio = (FULL_WIDTH / FULL_HEIGHT).toFloat()
    // In landscape, leave room beside the table to scroll: dragging on the table itself aims.
    val maxWidth = (LocalConfiguration.current.screenHeightDp * 0.6f * ratio).dp
    Canvas(
        modifier = modifier
            .widthIn(max = maxWidth)
            .fillMaxWidth()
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
