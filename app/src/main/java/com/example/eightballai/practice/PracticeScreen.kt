package com.example.eightballai.practice

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlinx.coroutines.launch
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
        BoxWithConstraints(Modifier.fillMaxSize().background(Background).safeDrawingPadding()) {
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                        Table(game, Modifier.fillMaxWidth())
                        Text(
                            statusText(game),
                            color = Accent,
                            minLines = 2, // fixed height, so the table does not move when the text changes
                            maxLines = 2,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 4.dp).testTag("status"),
                        )
                    }
                    Controls(game, Modifier.width(260.dp).fillMaxHeight().verticalScroll(rememberScrollState()))
                }
            } else {
                Column(
                    Modifier.fillMaxSize().padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Table(game, Modifier.fillMaxWidth())
                    Text(statusText(game), color = Accent, minLines = 2, maxLines = 2, modifier = Modifier.testTag("status"))
                    Controls(game, Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()))
                }
            }
        }
    }
}

@Composable
private fun Controls(game: PracticeGame, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        game.match?.let { MatchBar(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = game::shoot, enabled = game.canShoot && !game.searching) { Text("Shoot") }
            OutlinedButton(onClick = game::reset, enabled = !game.searching) { Text("Reset table") }
        }
        if (game.mode != PracticeGame.Mode.MATCH) {
            ScrollingRow {
                SavedPosition.entries.forEach { position ->
                    OutlinedButton(
                        onClick = { game.loadSavedPosition(position) },
                        enabled = !game.moving && !game.searching,
                    ) { Text(position.label) }
                }
            }
        }
        PracticeGame.Mode.entries.chunked(2).forEach { pair ->
            ChipRow(pair, game.mode, { it.label }) { if (!game.searching) game.changeMode(it) }
        }
        when (game.mode) {
            PracticeGame.Mode.BOT -> {
                Text("Bot difficulty", color = Color.White)
                ChipRow(Difficulty.entries, game.difficulty, { it.label }) { game.difficulty = it }
                Button(onClick = game::letBotAim, enabled = !game.moving) { Text("Bot chooses a shot") }
            }
            PracticeGame.Mode.PRESETS -> ShotButtons(game)
            PracticeGame.Mode.AIM, PracticeGame.Mode.MATCH -> Unit
        }
        Text("Power: ${(game.power * 100).roundToInt()}%", color = Color.White)
        Slider(
            value = game.power.toFloat(),
            onValueChange = { game.changePower(it.toDouble()) },
            valueRange = PracticeGame.MIN_POWER.toFloat()..1f,
            enabled = !game.moving,
        )
        Text("Aim angle: ${String.format(Locale.US, "%.1f", game.angle)}°", color = Color.White)
        ScrollingRow {
            listOf(-1.0, -0.1, 0.1, 1.0).forEach { change ->
                OutlinedButton(onClick = { game.aim(game.angle + change) }, enabled = !game.moving) {
                    Text(String.format(Locale.US, "%+.1f°", change))
                }
            }
        }
        SpinControl(game)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = game.showPaths, onCheckedChange = { game.showPaths = it })
            Text("Show aim and ball paths", color = Color.White)
        }
        Text(
            if (game.canMoveCue) "Drag on the table to aim. Tap an empty spot to move the cue ball."
            else "Drag on the table to aim.",
            color = Color.LightGray,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun ShotButtons(game: PracticeGame) {
    val scope = rememberCoroutineScope()
    val enabled = !game.moving && !game.searching
    ShotType.entries.forEach { type ->
        Text(type.label, color = Color.White)
        Text(type.help, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { scope.launch { game.findShot(type) } }, enabled = enabled) { Text("Find") }
            OutlinedButton(onClick = { scope.launch { game.showExample(type) } }, enabled = enabled) { Text("Example") }
        }
    }
}

private fun statusText(game: PracticeGame): String {
    if (game.moving) return "Balls are rolling..."
    if (game.match?.winner != null) return game.message
    val p = game.prediction
    val preview = when {
        !game.showPaths || game.searching -> ""
        p.hitBall == null -> "Aim: no ball will be hit."
        CUE_ID in p.potted -> "Aim: careful, the cue ball will be potted."
        p.potted.isNotEmpty() -> "Aim: will pot ${p.potted.joinToString()}."
        p.extension.isNotEmpty() -> "Aim: ball ${p.hitBall} is heading for a pocket but needs more power."
        else -> "Aim: hits ball ${p.hitBall}, no pot."
    }
    return listOf(game.message, preview).filter { it.isNotEmpty() }.joinToString("\n")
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
    Canvas(
        modifier = modifier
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

        // Frame, cushions, cloth.
        drawRoundRect(Color(0xFF7A1E18), cornerRadius = CornerRadius(px(0.07)))
        val cushion = 0.03
        drawRect(
            Color(0xFF14608A),
            topLeft = at(-cushion, -cushion),
            size = Size(px(PoolTable.WIDTH + cushion * 2), px(PoolTable.HEIGHT + cushion * 2)),
        )
        drawRect(Color(0xFF2585B0), at(0.0, 0.0), Size(px(PoolTable.WIDTH), px(PoolTable.HEIGHT)))
        drawLine(Color(0x55FFFFFF), at(PoolTable.cueSpot.x, 0.0), at(PoolTable.cueSpot.x, PoolTable.HEIGHT))
        drawCircle(Color(0x88FFFFFF), px(0.008), at(PoolTable.rackSpot.x, PoolTable.rackSpot.y))

        // Sights on the frame, for measuring bank and kick shots.
        val mark = Color(0xFFE8D9B5)
        for (i in 1..7) if (i != 4) for (y in listOf(-0.06, PoolTable.HEIGHT + 0.06)) drawCircle(mark, px(0.009), at(i * 0.25, y))
        for (i in 1..3) for (x in listOf(-0.06, PoolTable.WIDTH + 0.06)) drawCircle(mark, px(0.009), at(x, i * 0.25))

        PoolTable.pockets.forEach {
            drawCircle(Color(0xFF2B2B2B), px(PoolTable.pocketRadius(it) + 0.01), at(it.x, it.y))
            drawCircle(Color.Black, px(PoolTable.pocketRadius(it)), at(it.x, it.y))
        }

        if (game.showPaths && !game.moving) {
            val p = game.prediction
            fun trail(points: List<Pt>) = points.map { at(it.x, it.y) }
            val solid = Stroke(2.dp.toPx())
            drawTrail(trail(p.cuePath), Color(0xFFFFD54F), solid)
            drawTrail(trail(p.hitPath), Color.White, solid)
            p.otherPaths.values.forEach { drawTrail(trail(it), Color(0xFFFF8A65), solid) }
            drawTrail(
                trail(p.extension),
                Color.White,
                Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))),
            )
        }

        val r = px(PoolTable.BALL_RADIUS)
        val number = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            textAlign = android.graphics.Paint.Align.CENTER
            textSize = r * 0.95f
            isFakeBoldText = true
        }
        game.balls.forEach { b ->
            val centre = at(b.x, b.y)
            drawCircle(Color(0x55000000), r, centre + Offset(r * 0.15f, r * 0.2f))
            if (b.id > EIGHT_ID) {
                drawCircle(Color.White, r, centre)
                val outline = Path().apply { addOval(Rect(centre, r)) }
                clipPath(outline) {
                    drawRect(ballColor(b.id), Offset(centre.x - r, centre.y - r * 0.6f), Size(r * 2, r * 1.2f))
                }
            } else {
                drawCircle(ballColor(b.id), r, centre)
            }
            if (b.id != CUE_ID) {
                drawCircle(Color.White, r * 0.55f, centre)
                drawContext.canvas.nativeCanvas.drawText("${b.id}", centre.x, centre.y + r * 0.34f, number)
            }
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
