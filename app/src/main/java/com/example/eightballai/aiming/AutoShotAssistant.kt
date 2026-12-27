package com.example.eightballai.aiming

import kotlin.math.*
import com.example.eightballai.vision.TableGeometry

data class ShotRecommendation(
    val target: Ball,
    val pocketName: String,
    val pocketX: Float,
    val pocketY: Float,
    val ghostX: Float,
    val ghostY: Float,
    val angleDegrees: Double,
    val powerPercent: Int,
    val score: Double,
    val secondaryTarget: Ball? = null,
    val secondaryX: Float? = null,
    val secondaryY: Float? = null,
    val spinX: Float = 0f,
    val spinY: Float = 0f,
    val confidence: Float = 0.5f
)

object AutoShotAssistant {

    private const val BALL_RADIUS = 0.0092
    private const val LEFT = 0.196
    private const val RIGHT = 0.804
    private const val TOP = 0.237
    private const val BOTTOM = 0.912

    private data class Pocket(
        val name: String,
        val x: Double,
        val y: Double
    )

    private val pockets = listOf(
        Pocket("Top-left", LEFT + 0.006, TOP + 0.006),
        Pocket("Top-middle", 0.5, TOP + 0.006),
        Pocket("Top-right", RIGHT - 0.006, TOP + 0.006),
        Pocket("Bottom-left", LEFT + 0.006, BOTTOM - 0.006),
        Pocket("Bottom-middle", 0.5, BOTTOM - 0.006),
        Pocket("Bottom-right", RIGHT - 0.006, BOTTOM - 0.006)
    )

    fun recommend(
        balls: List<Ball>,
        playerGroup: String = GroupSelection.UNKNOWN,
        groupCleared: Boolean = false,
        table: TableGeometry? = null,
        shotMode: String = "Direct shot",
        preferredTarget: Ball? = null
    ): ShotRecommendation? {
        val perspectiveTable = table?.takeIf {
            // A calibrated/fixed table still has valid corner geometry. Requiring
            // isDynamic here made fixed-table pockets stay in screen coordinates
            // while ball routes were solved in table-local coordinates.
            it.confidence >= 0.45f && it.corners.size == 4
        }
        val left = if (perspectiveTable != null) 0.0 else
            table?.takeIf { it.isDynamic && it.confidence >= 0.45f && it.width > 0f && it.height > 0f }?.left?.toDouble() ?: LEFT
        val right = if (perspectiveTable != null) 1.0 else
            table?.takeIf { it.isDynamic && it.confidence >= 0.45f && it.width > 0f && it.height > 0f }?.right?.toDouble() ?: RIGHT
        val top = if (perspectiveTable != null) 0.0 else
            table?.takeIf { it.isDynamic && it.confidence >= 0.45f && it.width > 0f && it.height > 0f }?.top?.toDouble() ?: TOP
        val bottom = if (perspectiveTable != null) 1.0 else
            table?.takeIf { it.isDynamic && it.confidence >= 0.45f && it.width > 0f && it.height > 0f }?.bottom?.toDouble() ?: BOTTOM

        val detectedPockets = perspectiveTable?.let { perspective ->
            perspective.pockets.mapNotNull { pocket ->
                val point = perspective.toTablePoint(pocket.x, pocket.y) ?: return@mapNotNull null
                Pocket(pocket.name, point.x.toDouble(), point.y.toDouble())
            }.takeIf { it.size >= 4 }
        } ?: table?.takeIf {
            it.isDynamic && it.confidence >= 0.45f && it.pockets.size >= 4
        }?.pockets?.map {
            Pocket(it.name, it.x.toDouble(), it.y.toDouble())
        }?.takeIf { list ->
            list.all { it.x in left..right && it.y in top..bottom }
        }
        val activePockets = detectedPockets ?: pockets
        val workingBallRadius = if (perspectiveTable != null) 1.0 / 69.0 else BALL_RADIUS

        val originalByAnalysisBall = mutableMapOf<Ball, Ball>()
        val analysisBalls = balls.map { original ->
            val mapped = perspectiveTable?.toTablePoint(original.x, original.y)
            val analysis = if (mapped != null) {
                original.copy(
                    x = mapped.x,
                    y = mapped.y,
                    radius = (1.0 / 69.0).toFloat()
                )
            } else original
            originalByAnalysisBall[analysis] = original
            analysis
        }
        val cue = analysisBalls.firstOrNull { it.kind == "cue" } ?: return null
        val objects = analysisBalls.filter { it.kind != "cue" }
        val targetBalls = when (playerGroup) {
            GroupSelection.SOLIDS -> {
                val own = objects.filter { it.kind == "solid" }
                if (own.isNotEmpty()) own else if (groupCleared) objects.filter { it.kind == "eight" } else emptyList()
            }
            GroupSelection.STRIPES -> {
                val own = objects.filter { it.kind == "stripe" }
                if (own.isNotEmpty()) own else if (groupCleared) objects.filter { it.kind == "eight" } else emptyList()
            }
            else -> objects.filter { it.kind != "eight" }
        }

        if (objects.isEmpty()) return null

        // A reliable target intersected by the game's own aiming ray takes
        // priority over automatic scoring, but only when it is a legal ball
        // for the currently selected group.
        val preferred = preferredTarget?.let { requested ->
            targetBalls.minByOrNull { candidate ->
                hypot((candidate.x - requested.x).toDouble(), (candidate.y - requested.y).toDouble())
            }?.takeIf { candidate ->
                hypot((candidate.x - requested.x).toDouble(), (candidate.y - requested.y).toDouble()) < 0.012
            }
        }
        // When the player has aimed at a specific ball, never silently replace it
        // with an unrelated auto-selected target (including an illegal group ball).
        if (preferredTarget != null && preferred == null) return null
        val targetsToEvaluate = if (preferredTarget != null) listOfNotNull(preferred) else targetBalls

        val candidates = mutableListOf<ShotRecommendation>()

        for (target in targetsToEvaluate) {
            for (pocket in activePockets) {
                val tx = target.x.toDouble()
                val ty = target.y.toDouble()

                val bounds = TableBounds(left, right, top, bottom)
                val cueX = cue.x.toDouble()
                val cueY = cue.y.toDouble()
                val blockers = objects.filter { it !== target }
                val normalizedMode = shotMode.lowercase()

                // Kiss/Combination: first object ball contacts a second legal object ball,
                // which is aligned toward the selected pocket.
                if (normalizedMode.contains("kiss") || normalizedMode.contains("combination") || normalizedMode.contains("carom")) {
                    val secondCandidates = blockers.filter { second ->
                        when (playerGroup) {
                            GroupSelection.SOLIDS -> second.kind == "solid" || (groupCleared && second.kind == "eight")
                            GroupSelection.STRIPES -> second.kind == "stripe" || (groupCleared && second.kind == "eight")
                            else -> second.kind != "eight" || groupCleared
                        }
                    }
                    for (second in secondCandidates) {
                        val chain = ShotSolver.combinationPath(
                            tx, ty, second.x.toDouble(), second.y.toDouble(),
                            pocket.x, pocket.y, workingBallRadius
                        ) ?: continue
                        if (chain.confidence < 0.35f) continue
                        val firstDx = chain.firstContactX - tx
                        val firstDy = chain.firstContactY - ty
                        val firstLen = hypot(firstDx, firstDy)
                        if (firstLen < 1e-6) continue
                        val ghostX = tx - firstDx / firstLen * workingBallRadius * 2.0
                        val ghostY = ty - firstDy / firstLen * workingBallRadius * 2.0
                        if (ghostX !in (left + workingBallRadius)..(right - workingBallRadius) ||
                            ghostY !in (top + workingBallRadius)..(bottom - workingBallRadius)) continue
                        val cueBlocked = objects.filter { it !== target && it !== second }.any { ball ->
                            distanceToSegment(ball.x.toDouble(), ball.y.toDouble(),
                                cue.x.toDouble(), cue.y.toDouble(), ghostX, ghostY) <
                                (cue.radius + ball.radius).toDouble() * 1.2
                        }
                        val chainBlocked = objects.filter { it !== target && it !== second }.any { ball ->
                            distanceToSegment(ball.x.toDouble(), ball.y.toDouble(),
                                tx, ty, second.x.toDouble(), second.y.toDouble()) <
                                (target.radius + ball.radius).toDouble() * 1.2 ||
                            distanceToSegment(ball.x.toDouble(), ball.y.toDouble(),
                                second.x.toDouble(), second.y.toDouble(), pocket.x, pocket.y) <
                                (second.radius + ball.radius).toDouble() * 1.2
                        }
                        if (cueBlocked || chainBlocked) continue
                        val cueDistance = hypot(ghostX - cue.x, ghostY - cue.y)
                        val chainDistance = hypot(second.x - tx, second.y - ty) +
                            hypot(pocket.x - second.x, pocket.y - second.y)
                        val angle = Math.toDegrees(atan2(ghostY - cue.y, ghostX - cue.x))
                        val cut = abs(Math.toDegrees(atan2(firstDy, firstDx) - atan2(ghostY - cue.y, ghostX - cue.x)))
                            .coerceAtMost(180.0)
                        val spin = ShotSolver.suggestSpin(cut, cueDistance + chainDistance)
                        val secondaryScreen = perspectiveTable?.toScreenPoint(second.x, second.y)
                        val pocketScreen = perspectiveTable?.toScreenPoint(pocket.x.toFloat(), pocket.y.toFloat())
                        val ghostScreen = perspectiveTable?.toScreenPoint(ghostX.toFloat(), ghostY.toFloat())
                        val score = (cueDistance + chainDistance) * 100.0 + cut * 1.5 +
                            (1.0 - chain.confidence) * 25.0
                        candidates.add(
                            ShotRecommendation(
                                target = originalByAnalysisBall[target] ?: target,
                                pocketName = pocket.name,
                                pocketX = pocketScreen?.x ?: pocket.x.toFloat(),
                                pocketY = pocketScreen?.y ?: pocket.y.toFloat(),
                                ghostX = ghostScreen?.x ?: ghostX.toFloat(),
                                ghostY = ghostScreen?.y ?: ghostY.toFloat(),
                                angleDegrees = angle,
                                powerPercent = ShotSolver.estimatePower(cueDistance + chainDistance, cut),
                                score = score,
                                secondaryTarget = originalByAnalysisBall[second] ?: second,
                                secondaryX = secondaryScreen?.x ?: second.x,
                                secondaryY = secondaryScreen?.y ?: second.y,
                                spinX = spin.first,
                                spinY = spin.second,
                                confidence = chain.confidence
                            )
                        )
                    }
                    continue
                }

                // Bank/Trick modes solve the object-ball cushion route independently.
                val objectRoute = when {
                    normalizedMode.contains("double bank") ->
                        ShotSolver.multiRailPath(tx, ty, pocket.x, pocket.y, bounds,
                            maxRails = 3, angleStepDegrees = 0.5, minRails = 2)
                    normalizedMode.contains("trick") ->
                        ShotSolver.multiRailPath(tx, ty, pocket.x, pocket.y, bounds, maxRails = 3, angleStepDegrees = 0.5)
                            ?: ShotSolver.bestOneRailPath(tx, ty, pocket.x, pocket.y, bounds, 0.48f)
                    normalizedMode.contains("bank") ->
                        ShotSolver.bestOneRailPath(tx, ty, pocket.x, pocket.y, bounds, 0.62f)
                    else -> null
                }
                if ((normalizedMode.contains("bank") || normalizedMode.contains("trick") || normalizedMode.contains("double bank")) && objectRoute == null) continue
                val objectPath = objectRoute?.points ?: listOf(tx to ty, pocket.x to pocket.y)
                val objectFirst = objectPath.getOrElse(1) { objectPath.last() }
                val objectDx = objectFirst.first - tx
                val objectDy = objectFirst.second - ty
                val objectDirectionLength = hypot(objectDx, objectDy)
                if (objectDirectionLength < 0.0001) continue
                val ux = objectDx / objectDirectionLength
                val uy = objectDy / objectDirectionLength

                val ghostX = tx - ux * workingBallRadius * 2.0
                val ghostY = ty - uy * workingBallRadius * 2.0
                if (
                    ghostX < left + workingBallRadius ||
                    ghostX > right - workingBallRadius ||
                    ghostY < top + workingBallRadius ||
                    ghostY > bottom - workingBallRadius
                ) continue

                // Kick/Cushion modes solve a cue-ball rail route to the ghost point.
                val cueRoute = when {
                    normalizedMode.contains("trick") ->
                        ShotSolver.multiRailPath(cueX, cueY, ghostX, ghostY, bounds, maxRails = 3, angleStepDegrees = 0.5)
                            ?: ShotSolver.bestOneRailPath(cueX, cueY, ghostX, ghostY, bounds, 0.48f)
                    normalizedMode.contains("kick") || normalizedMode.contains("cushion") ->
                        ShotSolver.bestOneRailPath(cueX, cueY, ghostX, ghostY, bounds, 0.58f)
                    else -> null
                }
                if ((normalizedMode.contains("kick") || normalizedMode.contains("cushion") || normalizedMode.contains("trick")) && cueRoute == null) continue
                val cuePath = cueRoute?.points ?: listOf(cueX to cueY, ghostX to ghostY)

                fun pathLength(points: List<Pair<Double, Double>>): Double =
                    points.zipWithNext().sumOf { (a, b) -> hypot(b.first - a.first, b.second - a.second) }

                fun blocked(
                    points: List<Pair<Double, Double>>,
                    movingRadius: Double
                ): Boolean = blockers.any { ball ->
                    val combinedRadius = movingRadius +
                        ball.radius.coerceIn(0.004f, 0.025f).toDouble()
                    val margin = 1.15 + (1f - ball.confidence.coerceIn(0f, 1f)) * 0.35
                    points.zipWithNext().any { (a, b) ->
                        distanceToSegment(ball.x.toDouble(), ball.y.toDouble(),
                            a.first, a.second, b.first, b.second) < combinedRadius * margin
                    }
                }

                if (blocked(cuePath, cue.radius.coerceIn(0.004f, 0.025f).toDouble())) continue
                if (blocked(objectPath, target.radius.coerceIn(0.004f, 0.025f).toDouble())) continue

                val cueFirst = cuePath.getOrElse(1) { cuePath.last() }
                val shotX = cueFirst.first - cueX
                val shotY = cueFirst.second - cueY
                val shotLength = hypot(shotX, shotY).coerceAtLeast(0.0001)
                val dot = (shotX * ux + shotY * uy) / shotLength
                val cutAngle = Math.toDegrees(acos(dot.coerceIn(-1.0, 1.0)))

                val cueDistance = pathLength(cuePath)
                val objectDistance = pathLength(objectPath)
                val totalDistance = cueDistance + objectDistance
                val modePenalty = when {
                    normalizedMode.contains("bank") -> 9.0
                    normalizedMode.contains("kick") || normalizedMode.contains("cushion") -> 11.0
                    normalizedMode.contains("trick") -> 18.0
                    else -> 0.0
                }
                val score = cutAngle * 1.4 + totalDistance * 100.0 + modePenalty
                val power = (totalDistance * 240.0 + cutAngle * 0.45)
                    .roundToInt().coerceIn(20, 85)

                val pocketScreen = perspectiveTable?.toScreenPoint(pocket.x.toFloat(), pocket.y.toFloat())
                val ghostScreen = perspectiveTable?.toScreenPoint(ghostX.toFloat(), ghostY.toFloat())
                candidates.add(
                    ShotRecommendation(
                        target = originalByAnalysisBall[target] ?: target,
                        pocketName = pocket.name,
                        pocketX = pocketScreen?.x ?: pocket.x.toFloat(),
                        pocketY = pocketScreen?.y ?: pocket.y.toFloat(),
                        ghostX = ghostScreen?.x ?: ghostX.toFloat(),
                        ghostY = ghostScreen?.y ?: ghostY.toFloat(),
                        angleDegrees = Math.toDegrees(atan2(shotY, shotX)),
                        powerPercent = power,
                        score = score,
                        spinX = ShotSolver.suggestSpin(cutAngle, totalDistance).first,
                        spinY = ShotSolver.suggestSpin(cutAngle, totalDistance).second,
                        confidence = when {
                            cueRoute != null || objectRoute != null -> 0.58f
                            else -> 0.72f
                        }
                    )
                )
            }
        }

        return candidates.minByOrNull { it.score }
    }

    /**
     * Finds the first object ball intersected by the user's visible in-game aim ray.
     * Coordinates are normalized screen coordinates; distance is measured in pixels
     * so portrait/landscape scaling does not distort the collision corridor.
     */
    fun findTargetAlongAimLine(
        balls: List<Ball>,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        frameWidth: Int,
        frameHeight: Int
    ): Ball? {
        if (frameWidth <= 0 || frameHeight <= 0) return null
        val ax = startX * frameWidth
        val ay = startY * frameHeight
        val dx = (endX - startX) * frameWidth
        val dy = (endY - startY) * frameHeight
        val lengthSquared = dx * dx + dy * dy
        if (lengthSquared < 1f) return null

        return balls.asSequence()
            .filter { it.kind != "cue" }
            .mapNotNull { ball ->
                val bx = ball.x * frameWidth - ax
                val by = ball.y * frameHeight - ay
                val projection = (bx * dx + by * dy) / lengthSquared
                if (projection < 0f || projection > 1.15f) return@mapNotNull null
                val nearestX = ax + projection * dx
                val nearestY = ay + projection * dy
                val distance = hypot(
                    (ball.x * frameWidth - nearestX).toDouble(),
                    (ball.y * frameHeight - nearestY).toDouble()
                ).toFloat()
                // Ball.radius is normalized to captured-frame width throughout
                // the detector and overlay, so use the same scale here.
                val radiusPx = (ball.radius * frameWidth).coerceIn(8f, 30f)
                if (distance > radiusPx * 1.65f) return@mapNotNull null
                Triple(ball, projection, distance)
            }
            .minByOrNull { it.second * lengthSquared + it.third * 0.01f }
            ?.first
    }

    private fun distanceToSegment(
        px: Double,
        py: Double,
        ax: Double,
        ay: Double,
        bx: Double,
        by: Double
    ): Double {
        val dx = bx - ax
        val dy = by - ay
        val lengthSquared = dx * dx + dy * dy

        if (lengthSquared < 0.0000001) {
            return hypot(px - ax, py - ay)
        }

        val t = (
            ((px - ax) * dx + (py - ay) * dy) / lengthSquared
        ).coerceIn(0.0, 1.0)

        val nearestX = ax + t * dx
        val nearestY = ay + t * dy

        return hypot(px - nearestX, py - nearestY)
    }
}
