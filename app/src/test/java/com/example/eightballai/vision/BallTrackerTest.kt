package com.example.eightballai.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BallTrackerTest {

    @Test
    fun keepsStableTrackIdsAcrossFrames() {
        val tracker = BallTracker()

        val frame1 = listOf(
            DetectedBall(0.40f, 0.50f, 0.009f, BallKind.CUE, "white", 0.90f),
            DetectedBall(0.60f, 0.45f, 0.009f, BallKind.SOLID, "red", 0.85f)
        )
        val out1 = tracker.update(frame1)
        assertEquals(2, out1.size)

        val cueId = out1.first { it.kind == BallKind.CUE }.trackId
        val redId = out1.first { it.kind == BallKind.SOLID }.trackId

        val frame2 = listOf(
            DetectedBall(0.405f, 0.502f, 0.009f, BallKind.CUE, "white", 0.88f),
            DetectedBall(0.603f, 0.448f, 0.009f, BallKind.SOLID, "red", 0.86f)
        )
        val out2 = tracker.update(frame2)
        assertEquals(2, out2.size)
        assertEquals(cueId, out2.first { it.kind == BallKind.CUE }.trackId)
        assertEquals(redId, out2.first { it.kind == BallKind.SOLID }.trackId)
    }

    @Test
    fun suppressesSingleFrameLowConfidenceNoise() {
        val tracker = BallTracker()
        val noise = listOf(
            DetectedBall(0.50f, 0.50f, 0.009f, BallKind.SOLID, "blue", 0.50f)
        )

        val first = tracker.update(noise)
        assertTrue(first.isEmpty())

        // Once confirmed on the second consecutive frame, the track appears.
        val second = tracker.update(noise)
        assertEquals(1, second.size)
    }

    @Test
    fun retainsTemporarilyOccludedBallThenDropsIt() {
        val tracker = BallTracker(maxMissedFrames = 2)
        val cue = listOf(DetectedBall(0.35f, 0.55f, 0.009f, BallKind.CUE, "white", 0.90f))

        assertEquals(1, tracker.update(cue).size)
        assertEquals(1, tracker.update(emptyList()).size) // missed 1
        assertEquals(1, tracker.update(emptyList()).size) // missed 2
        assertTrue(tracker.update(emptyList()).isEmpty())  // missed 3 -> dropped
    }

    @Test
    fun preservesSingleCueAndEightLabels() {
        val tracker = BallTracker()
        val frame = listOf(
            DetectedBall(0.30f, 0.50f, 0.009f, BallKind.CUE, "white", 0.92f),
            DetectedBall(0.45f, 0.50f, 0.009f, BallKind.CUE, "white", 0.75f),
            DetectedBall(0.65f, 0.50f, 0.009f, BallKind.EIGHT, "black", 0.88f),
            DetectedBall(0.75f, 0.50f, 0.009f, BallKind.EIGHT, "black", 0.72f)
        )
        val tracked = tracker.update(frame)
        assertEquals(1, tracked.count { it.kind == BallKind.CUE })
        assertEquals(1, tracked.count { it.kind == BallKind.EIGHT })
    }

    @Test
    fun stabilizesClassificationAgainstSingleFrameFlicker() {
        val tracker = BallTracker()
        val stripe = listOf(DetectedBall(0.55f, 0.45f, 0.009f, BallKind.STRIPE, "orange", 0.88f))
        tracker.update(stripe)
        tracker.update(stripe)
        tracker.update(stripe)

        // One noisy frame flips it to SOLID, but majority vote keeps STRIPE.
        val flickered = listOf(DetectedBall(0.551f, 0.451f, 0.009f, BallKind.SOLID, "orange", 0.55f))
        val out = tracker.update(flickered)
        assertEquals(1, out.size)
        assertEquals(BallKind.STRIPE, out[0].kind)
    }

    @Test
    fun resetClearsTracksAndIds() {
        val tracker = BallTracker()
        val cue = listOf(DetectedBall(0.35f, 0.55f, 0.009f, BallKind.CUE, "white", 0.90f))
        val before = tracker.update(cue)
        assertEquals(1, before[0].trackId)

        tracker.reset()
        val after = tracker.update(cue)
        assertEquals(1, after[0].trackId)
    }
}
