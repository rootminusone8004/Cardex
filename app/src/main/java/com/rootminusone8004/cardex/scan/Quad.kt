package com.rootminusone8004.cardex.scan

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

data class Pt(val x: Float, val y: Float)

/**
 * A card outline: corners clockwise from the top-left, in whatever units the caller uses
 * (pixels, or fractions of an image's width and height).
 */
data class Quad(val tl: Pt, val tr: Pt, val br: Pt, val bl: Pt) {

    val points: List<Pt> get() = listOf(tl, tr, br, bl)

    fun scale(sx: Float, sy: Float) = Quad(
        Pt(tl.x * sx, tl.y * sy), Pt(tr.x * sx, tr.y * sy),
        Pt(br.x * sx, br.y * sy), Pt(bl.x * sx, bl.y * sy),
    )

    /** Moves each corner [t] of the way towards [other]'s matching corner. */
    fun lerp(other: Quad, t: Float): Quad {
        fun mix(a: Pt, b: Pt) = Pt(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        return Quad(mix(tl, other.tl), mix(tr, other.tr), mix(br, other.br), mix(bl, other.bl))
    }

    fun area(): Float {
        val p = points
        var sum = 0f
        for (i in p.indices) {
            val a = p[i]
            val b = p[(i + 1) % p.size]
            sum += a.x * b.y - b.x * a.y
        }
        return abs(sum) / 2f
    }

    /** True when the corners, in their current order, make a convex outline that doesn't cross itself. */
    fun isConvex(): Boolean {
        val p = points
        var sign = 0
        for (i in p.indices) {
            val a = p[i]
            val b = p[(i + 1) % 4]
            val c = p[(i + 2) % 4]
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            if (abs(cross) < 1e-9f) return false
            val s = if (cross > 0) 1 else -1
            if (sign == 0) sign = s else if (s != sign) return false
        }
        return true
    }

    fun maxCornerDistance(other: Quad): Float =
        points.zip(other.points).maxOf { (a, b) -> hypot(a.x - b.x, a.y - b.y) }

    /**
     * For a quad in fractions of a camera frame: the same outline after the frame is turned
     * [degrees] clockwise to stand upright.
     */
    fun rotateFractions(degrees: Int): Quad = when (((degrees % 360) + 360) % 360) {
        90 -> ordered(points.map { Pt(1f - it.y, it.x) })
        180 -> ordered(points.map { Pt(1f - it.x, 1f - it.y) })
        270 -> ordered(points.map { Pt(it.y, 1f - it.x) })
        else -> this
    }

    /** Longest top/bottom edge and longest left/right edge. */
    fun size(): Pair<Float, Float> {
        val w = max(hypot(tr.x - tl.x, tr.y - tl.y), hypot(br.x - bl.x, br.y - bl.y))
        val h = max(hypot(bl.x - tl.x, bl.y - tl.y), hypot(br.x - tr.x, br.y - tr.y))
        return w to h
    }

    fun toArray() = floatArrayOf(tl.x, tl.y, tr.x, tr.y, br.x, br.y, bl.x, bl.y)

    companion object {
        /** Keeps the given corner order. */
        fun fromArray(a: FloatArray) = Quad(Pt(a[0], a[1]), Pt(a[2], a[3]), Pt(a[4], a[5]), Pt(a[6], a[7]))

        fun fromRect(left: Float, top: Float, right: Float, bottom: Float) =
            Quad(Pt(left, top), Pt(right, top), Pt(right, bottom), Pt(left, bottom))

        /** Puts four corners in clockwise order on screen (y down), starting from the top-left. */
        fun ordered(pts: List<Pt>): Quad {
            require(pts.size == 4)
            val cx = pts.sumOf { it.x.toDouble() }.toFloat() / 4f
            val cy = pts.sumOf { it.y.toDouble() }.toFloat() / 4f
            val sorted = pts.sortedBy { atan2(it.y - cy, it.x - cx) }
            val start = sorted.indices.minBy { sorted[it].x + sorted[it].y }
            val r = List(4) { sorted[(start + it) % 4] }
            return Quad(r[0], r[1], r[2], r[3])
        }
    }
}
