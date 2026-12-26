package com.example.eightballai.practice

import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShotFinderTest {

    private fun legal(balls: List<PoolBall>) = balls.map { it.id }.filter { it != CUE_ID && it != EIGHT_ID }.toSet()

    @Test
    fun everyExampleHasAWorkingShotWithLinesIntoThePocket() {
        val problems = mutableListOf<String>()
        for (type in ShotType.entries) {
            for (a in type.example) if (!PoolTable.isFree(a.x, a.y, type.example - a)) problems += "$type: ball ${a.id} overlaps"
            val shot = ShotFinder.find(type.example, type)
            if (shot == null) {
                problems += "$type: no shot"
                continue
            }
            val sim = Simulation(type.example, shot.angle, shot.power).apply { runToEnd() }
            if (!type.matches(sim, legal(type.example))) problems += "$type: shot fails"
            val p = predict(type.example, shot.angle, shot.power)
            for (id in p.potted) {
                val path = if (id == p.hitBall) p.hitPath else p.otherPaths.getValue(id)
                if (path.last() !in PoolTable.pockets) problems += "$type: line for ball $id stops at ${path.last()}"
            }
        }
        assertEquals(emptyList<String>(), problems)
    }

    @Test
    fun everyShotTypeWorksOnTheSavedPositions() {
        for (position in SavedPosition.entries) for (type in ShotType.entries) {
            val name = "${position.label} ${type.label}"
            val shot = ShotFinder.find(position.balls, type)
            assertNotNull(name, shot)
            val sim = Simulation(position.balls, shot!!.angle, shot.power).apply { runToEnd() }
            assertTrue(name, type.matches(sim, legal(position.balls)))
        }
    }

    @Test
    fun findsMostShotsOnRandomTables() {
        val random = Random(3)
        val found = ShotType.entries.associateWith { 0 }.toMutableMap()
        var slowest = 0L
        val tables = 20
        repeat(tables) {
            val balls = mutableListOf<PoolBall>()
            for (id in listOf(CUE_ID, 1, 2, 3, 9, 10, EIGHT_ID)) {
                while (true) {
                    val x = random.nextDouble(0.1, 1.9)
                    val y = random.nextDouble(0.1, 0.9)
                    if (PoolTable.isFree(x, y, balls)) { balls += PoolBall(id, x, y); break }
                }
            }
            for (type in ShotType.entries) {
                val start = System.nanoTime()
                val shot = ShotFinder.find(balls, type)
                slowest = maxOf(slowest, (System.nanoTime() - start) / 1_000_000)
                if (shot != null) {
                    found[type] = found.getValue(type) + 1
                    val sim = Simulation(balls, shot.angle, shot.power).apply { runToEnd() }
                    assertTrue("$type", type.matches(sim, legal(balls)))
                }
            }
        }
        println("FOUND of $tables: $found, slowest ${slowest}ms")
        for (type in ShotType.entries) assertTrue("$found", found.getValue(type) >= tables / 2)
    }

    @Test
    fun softShotStillShowsTheLineToThePocket() {
        val balls = listOf(PoolBall(CUE_ID, 0.8, 0.8), PoolBall(1, 1.0, 0.8))
        val p = predict(balls, 0.0, 0.12)
        assertTrue(p.potted.isEmpty())
        // Straight along the table: never a pocket within two cushions, so nothing is promised.
        assertTrue(p.extension.isEmpty())

        val toCorner = listOf(PoolBall(CUE_ID, 1.2, 0.2), PoolBall(1, 1.4, 0.4))
        val q = predict(toCorner, 45.0, 0.12)
        assertTrue(q.potted.isEmpty())
        assertEquals(Pt(2.0, 1.0), q.extension.last())
    }

    @Test
    fun hitBallLeavesAlongTheLineOfCentresAtAnySpeed() {
        val balls = listOf(PoolBall(CUE_ID, 0.5, 0.5), PoolBall(1, 1.0, 0.53))
        val directions = listOf(0.3, 0.6, 1.0).map { power ->
            val path = predict(balls, 0.0, power).hitPath
            val end = path.first { it.x > 1.1 }
            degrees(end.x - path[0].x, end.y - path[0].y)
        }
        // sin(angle) = 0.03 / (2 * radius)
        for (d in directions) assertEquals(32.4, d, 0.5)
    }

    @Test
    fun gameLoadsAnExampleAndFindsShots() = runBlocking {
        val game = PracticeGame()
        game.changeMode(PracticeGame.Mode.PRESETS)
        for (type in ShotType.entries) {
            game.showExample(type)
            assertEquals("${type.label} is ready. Press Shoot.", game.message)
            assertTrue(game.prediction.potted.isNotEmpty())
        }
        game.reset()
        game.findShot(ShotType.STRAIGHT)
        assertNotNull(game.message)
    }
}
