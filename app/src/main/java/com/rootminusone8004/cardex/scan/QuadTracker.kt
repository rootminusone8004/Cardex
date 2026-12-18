package com.rootminusone8004.cardex.scan

/**
 * Follows the card found in successive camera frames. Smooths small jitter, rides out a few
 * frames where detection drops, and measures how long the card has been held still, which
 * drives automatic capture. Quads are in fractions of the frame.
 */
class QuadTracker(
    private val stableMillis: Long = 1000,
    private val holdFrames: Int = 5,
) {
    /** The outline to show, or null when no card is being tracked. */
    var quad: Quad? = null
        private set

    private var lastSeen: Quad? = null
    private var misses = 0
    private var stableSince: Long? = null

    fun update(detected: Quad?, now: Long) {
        if (detected == null) {
            misses++
            if (misses > holdFrames) reset()
            return
        }
        misses = 0
        val previous = lastSeen
        lastSeen = detected
        val shown = quad
        if (shown != null && detected.maxCornerDistance(shown) < SAME_CARD) {
            quad = shown.lerp(detected, SMOOTHING)
            val still = previous != null && detected.maxCornerDistance(previous) < STILL
            if (still) {
                if (stableSince == null) stableSince = now
            } else {
                stableSince = null
            }
        } else {
            quad = detected
            stableSince = null
        }
    }

    /** 0 while moving, rising to 1 once the card has been still for the full time. */
    fun steadiness(now: Long): Float {
        val since = stableSince ?: return 0f
        return ((now - since).toFloat() / stableMillis).coerceIn(0f, 1f)
    }

    fun reset() {
        quad = null
        lastSeen = null
        misses = 0
        stableSince = null
    }

    private companion object {
        const val SAME_CARD = 0.08f // larger jumps mean another card or a lost lock
        const val STILL = 0.015f // per-frame movement of a steadily held card
        const val SMOOTHING = 0.5f
    }
}
