package com.example.eightballai.vision

import kotlin.math.hypot

/**
 * Temporal ball tracker assigning stable tracking IDs, smoothing coordinates,
 * stabilizing classifications across frames, and suppressing single-frame glitches.
 *
 * Pure Kotlin (no Android/OpenCV dependency) so it can be unit-tested on the JVM.
 */
class BallTracker(
    private val maxMatchDist: Float = 0.045f,
    private val maxMissedFrames: Int = 4,
    private val moveAlpha: Float = 0.45f,
    private val stillAlpha: Float = 0.25f,
    private val instantConfirmConfidence: Float = 0.68f
) {

    private class Track(
        val id: Int,
        var x: Float,
        var y: Float,
        var radius: Float,
        var confidence: Float,
        var hits: Int = 1,
        var missed: Int = 0
    ) {
        val kindVotes = mutableMapOf<BallKind, Float>()
        val colorVotes = mutableMapOf<String, Float>()

        fun addVote(kind: BallKind, colorName: String, weight: Float) {
            kindVotes[kind] = (kindVotes[kind] ?: 0f) + weight
            colorVotes[colorName] = (colorVotes[colorName] ?: 0f) + weight
        }

        fun bestKind(): BallKind = kindVotes.maxByOrNull { it.value }?.key ?: BallKind.SOLID
        fun bestColor(): String = colorVotes.maxByOrNull { it.value }?.key ?: "unknown"

        fun decayVotes() {
            kindVotes.keys.toList().forEach { k -> kindVotes[k] = (kindVotes[k] ?: 0f) * 0.85f }
            colorVotes.keys.toList().forEach { c -> colorVotes[c] = (colorVotes[c] ?: 0f) * 0.85f }
        }
    }

    private val tracks = mutableListOf<Track>()
    private var nextId = 1

    @Synchronized
    fun reset() {
        tracks.clear()
        nextId = 1
    }

    @Synchronized
    fun update(detections: List<DetectedBall>): List<DetectedBall> {
        // Compute all candidate track-detection pairs within maxMatchDist.
        data class Match(val trackIdx: Int, val detIdx: Int, val cost: Float)

        val candidates = ArrayList<Match>()
        for (ti in tracks.indices) {
            val t = tracks[ti]
            val tKind = t.bestKind()
            for (di in detections.indices) {
                val d = detections[di]
                val dist = hypot((t.x - d.x).toDouble(), (t.y - d.y).toDouble()).toFloat()
                if (dist > maxMatchDist) continue
                // Slightly favor matching identical classifications (e.g. cue↔cue, eight↔eight).
                val kindPenalty = if (tKind == d.kind) 0f else 0.008f
                candidates.add(Match(ti, di, dist + kindPenalty))
            }
        }
        candidates.sortBy { it.cost }

        val matchedTracks = BooleanArray(tracks.size)
        val matchedDets = BooleanArray(detections.size)

        for (m in candidates) {
            if (matchedTracks[m.trackIdx] || matchedDets[m.detIdx]) continue
            matchedTracks[m.trackIdx] = true
            matchedDets[m.detIdx] = true

            val t = tracks[m.trackIdx]
            val d = detections[m.detIdx]
            val dist = hypot((t.x - d.x).toDouble(), (t.y - d.y).toDouble()).toFloat()
            val alpha = if (dist > 0.006f) moveAlpha else stillAlpha

            t.x += (d.x - t.x) * alpha
            t.y += (d.y - t.y) * alpha
            t.radius += (d.radius - t.radius) * 0.30f
            t.confidence += (d.confidence - t.confidence) * 0.35f
            t.hits++
            t.missed = 0
            t.decayVotes()
            t.addVote(d.kind, d.colorName, d.confidence)
        }

        // Age unmatched tracks and prune stale ones.
        val iterator = tracks.iterator()
        var idx = 0
        while (iterator.hasNext()) {
            val t = iterator.next()
            if (!matchedTracks[idx]) {
                t.missed++
                t.confidence *= 0.90f
                if (t.missed > maxMissedFrames) {
                    iterator.remove()
                }
            }
            idx++
        }

        // Spawn new tracks for unmatched detections.
        for (di in detections.indices) {
            if (matchedDets[di]) continue
            val d = detections[di]
            val track = Track(
                id = nextId++,
                x = d.x,
                y = d.y,
                radius = d.radius,
                confidence = d.confidence
            )
            track.addVote(d.kind, d.colorName, d.confidence)
            tracks.add(track)
        }

        // Emit confirmed tracks (or high-confidence first-seen tracks) and keep unique cue/eight labels.
        val confirmed = tracks
            .filter { it.hits >= 2 || it.confidence >= instantConfirmConfidence }
            .map { t ->
                DetectedBall(
                    x = t.x,
                    y = t.y,
                    radius = t.radius,
                    kind = t.bestKind(),
                    colorName = t.bestColor(),
                    confidence = t.confidence.coerceIn(0f, 1f),
                    trackId = t.id
                )
            }
            .sortedByDescending { it.confidence }

        val output = mutableListOf<DetectedBall>()
        var hasCue = false
        var hasEight = false
        for (b in confirmed) {
            val resolvedKind = when (b.kind) {
                BallKind.CUE -> if (!hasCue) {
                    hasCue = true
                    BallKind.CUE
                } else {
                    BallKind.STRIPE
                }
                BallKind.EIGHT -> if (!hasEight) {
                    hasEight = true
                    BallKind.EIGHT
                } else {
                    BallKind.SOLID
                }
                else -> b.kind
            }
            output.add(if (resolvedKind == b.kind) b else b.copy(kind = resolvedKind))
            if (output.size >= 16) break
        }
        return output
    }
}
