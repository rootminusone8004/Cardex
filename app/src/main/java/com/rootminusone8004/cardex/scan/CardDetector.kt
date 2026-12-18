package com.rootminusone8004.cardex.scan

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** An 8-bit grey image; [pixels] holds one 0..255 value per pixel, row by row. */
class GrayImage(val width: Int, val height: Int, val pixels: IntArray) {
    init {
        require(pixels.size == width * height)
    }
}

/**
 * Finds a visiting card in a photo: the four straight edges that best outline a card-shaped
 * quadrilateral. Edges come from the image gradient, straight lines from a Hough transform
 * steered by each edge pixel's gradient direction, and every pair of roughly parallel lines is
 * tried against every roughly perpendicular pair. A candidate counts when all four sides run
 * along real edges; the best-supported (and largest) wins, and its sides are then refitted to
 * the edge pixels for sub-pixel corners.
 *
 * Works on small images: [LIVE_SIZE] for camera frames, [CAPTURE_SIZE] for a taken photo.
 */
object CardDetector {

    /** Longest side of the grey image for live preview frames. */
    const val LIVE_SIZE = 360

    /** Longest side of the grey image when detecting in a captured photo. */
    const val CAPTURE_SIZE = 720

    private const val THETA_BINS = 180
    private const val VOTE_SPREAD = 4 // degrees either side of an edge pixel's gradient direction
    private const val MAX_LINES = 24
    private const val MIN_EDGE = 20f

    private const val PARALLEL_DEG = 30.0 // opposite sides may differ this much in perspective
    private const val CROSS_MIN_DEG = 50.0 // adjacent sides must meet at least this steeply

    private const val MIN_SIDE_SUPPORT = 0.5f
    private const val MIN_MEAN_SUPPORT = 0.65f

    private val COS = DoubleArray(THETA_BINS) { cos(it * PI / THETA_BINS) }
    private val SIN = DoubleArray(THETA_BINS) { sin(it * PI / THETA_BINS) }

    private class Line(val theta: Double, val rho: Double, val votes: Int) {
        val nx = cos(theta)
        val ny = sin(theta)
    }

    private class Edges(
        val w: Int,
        val h: Int,
        val gx: FloatArray,
        val gy: FloatArray,
        val mag: FloatArray,
        val strong: BooleanArray,
    )

    /** Returns the card's corners as fractions of the image's width and height, or null. */
    fun detect(image: GrayImage): Quad? {
        val w = image.width
        val h = image.height
        if (w < 48 || h < 48) return null

        val smooth = blur(image.pixels, w, h)
        val gx = FloatArray(w * h)
        val gy = FloatArray(w * h)
        val mag = FloatArray(w * h)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                val tl = smooth[i - w - 1]; val t = smooth[i - w]; val tr = smooth[i - w + 1]
                val l = smooth[i - 1]; val r = smooth[i + 1]
                val bl = smooth[i + w - 1]; val b = smooth[i + w]; val br = smooth[i + w + 1]
                val sx = (tr + 2 * r + br) - (tl + 2 * l + bl)
                val sy = (bl + 2 * b + br) - (tl + 2 * t + tr)
                gx[i] = sx
                gy[i] = sy
                mag[i] = sqrt(sx * sx + sy * sy)
            }
        }

        val threshold = edgeThreshold(mag, w, h)
        val strong = BooleanArray(w * h) { mag[it] > threshold * 0.5f }
        val edges = Edges(w, h, gx, gy, mag, strong)

        val edgePixels = thinEdges(edges, threshold)
        if (edgePixels.size < min(w, h)) return null

        val lines = houghLines(edges, edgePixels)
        if (lines.size < 4) return null

        val best = bestQuad(edges, lines) ?: return null
        val refined = refine(edges, best) ?: best
        return refined.scale(1f / w, 1f / h)
    }

    // region Edges

    /** Two passes of a [1 2 1] filter each way: a small Gaussian blur that keeps edges straight. */
    private fun blur(src: IntArray, w: Int, h: Int): FloatArray {
        val a = FloatArray(w * h) { src[it].toFloat() }
        val b = FloatArray(w * h)
        repeat(2) {
            for (y in 0 until h) {
                val row = y * w
                for (x in 0 until w) {
                    val l = a[row + max(x - 1, 0)]
                    val r = a[row + min(x + 1, w - 1)]
                    b[row + x] = (l + 2 * a[row + x] + r) * 0.25f
                }
            }
            for (y in 0 until h) {
                val up = max(y - 1, 0) * w
                val dn = min(y + 1, h - 1) * w
                val row = y * w
                for (x in 0 until w) a[row + x] = (b[up + x] + 2 * b[row + x] + b[dn + x]) * 0.25f
            }
        }
        return a
    }

    /** Edge strength that stands out from the image's own texture and noise. */
    private fun edgeThreshold(mag: FloatArray, w: Int, h: Int): Float {
        val bins = IntArray(1024)
        var count = 0
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                bins[min(mag[y * w + x].toInt(), 1023)]++
                count++
            }
        }
        var seen = 0
        var median = 0
        for (i in bins.indices) {
            seen += bins[i]
            if (seen * 2 >= count) {
                median = i
                break
            }
        }
        return max(MIN_EDGE, median * 3f)
    }

    /** Non-maximum suppression: keeps the ridge of each edge, one pixel wide. */
    private fun thinEdges(e: Edges, threshold: Float): IntArray {
        val w = e.w
        val out = ArrayList<Int>()
        for (y in 2 until e.h - 2) {
            for (x in 2 until w - 2) {
                val i = y * w + x
                val m = e.mag[i]
                if (m <= threshold) continue
                val ax = abs(e.gx[i])
                val ay = abs(e.gy[i])
                val (n1, n2) = when {
                    ay <= ax * 0.4142f -> i - 1 to i + 1
                    ax <= ay * 0.4142f -> i - w to i + w
                    e.gx[i] * e.gy[i] > 0 -> i - w - 1 to i + w + 1
                    else -> i - w + 1 to i + w - 1
                }
                if (m >= e.mag[n1] && m > e.mag[n2]) out += i
            }
        }
        return out.toIntArray()
    }

    // endregion

    // region Lines

    private fun houghLines(e: Edges, edgePixels: IntArray): List<Line> {
        val w = e.w
        val diag = ceil(hypot(e.w.toDouble(), e.h.toDouble())).toInt()
        val rhoBins = 2 * diag + 1
        val acc = IntArray(THETA_BINS * rhoBins)

        for (i in edgePixels) {
            val x = i % w
            val y = i / w
            var deg = Math.toDegrees(atan2(e.gy[i].toDouble(), e.gx[i].toDouble()))
            deg = ((deg % 180) + 180) % 180
            val t0 = deg.roundToInt()
            for (dt in -VOTE_SPREAD..VOTE_SPREAD) {
                val t = ((t0 + dt) % THETA_BINS + THETA_BINS) % THETA_BINS
                val rho = (x * COS[t] + y * SIN[t]).roundToInt() + diag
                acc[t * rhoBins + rho]++
            }
        }

        val minVotes = max(12, (0.12f * min(e.w, e.h)).toInt())
        val peaks = ArrayList<Line>()
        for (t in 0 until THETA_BINS) {
            for (r in 0 until rhoBins) {
                val v = acc[t * rhoBins + r]
                if (v < minVotes || !isPeak(acc, rhoBins, t, r, v)) continue
                peaks += Line(t * PI / THETA_BINS, (r - diag).toDouble(), v)
            }
        }
        peaks.sortByDescending { it.votes }

        val cx = e.w / 2.0
        val cy = e.h / 2.0
        val chosen = ArrayList<Line>()
        for (p in peaks) {
            if (chosen.size >= MAX_LINES) break
            val duplicate = chosen.any { angleBetween(it, p) < 3.0 && separation(it, p, cx, cy) < 5.0 }
            if (!duplicate) chosen += p
        }
        return chosen
    }

    private fun isPeak(acc: IntArray, rhoBins: Int, t: Int, r: Int, v: Int): Boolean {
        for (dt in -2..2) {
            val tt = t + dt
            if (tt < 0 || tt >= THETA_BINS) continue
            for (dr in -3..3) {
                val rr = r + dr
                if (rr < 0 || rr >= rhoBins || (dt == 0 && dr == 0)) continue
                val o = acc[tt * rhoBins + rr]
                // Ties go to the first cell in scan order.
                if (o > v || (o == v && (dt < 0 || (dt == 0 && dr < 0)))) return false
            }
        }
        return true
    }

    /** Angle between two lines in degrees, 0..90. */
    private fun angleBetween(a: Line, b: Line): Double {
        var d = abs(a.theta - b.theta) % PI
        if (d > PI / 2) d = PI - d
        return Math.toDegrees(d)
    }

    /** How far apart two roughly parallel lines are, measured through the point (cx, cy). */
    private fun separation(a: Line, b: Line, cx: Double, cy: Double): Double {
        val da = a.nx * cx + a.ny * cy - a.rho
        val db = b.nx * cx + b.ny * cy - b.rho
        val sign = if (a.nx * b.nx + a.ny * b.ny >= 0) 1.0 else -1.0
        return abs(da - sign * db)
    }

    private fun intersect(a: Line, b: Line): Pt? {
        val det = a.nx * b.ny - a.ny * b.nx
        if (abs(det) < 1e-6) return null
        val x = (a.rho * b.ny - a.ny * b.rho) / det
        val y = (a.nx * b.rho - a.rho * b.nx) / det
        return Pt(x.toFloat(), y.toFloat())
    }

    // endregion

    // region Quads

    private fun bestQuad(e: Edges, lines: List<Line>): Quad? {
        val w = e.w.toFloat()
        val h = e.h.toFloat()
        val small = min(w, h)
        val cx = w / 2.0
        val cy = h / 2.0

        val pairs = ArrayList<Pair<Int, Int>>()
        for (i in lines.indices) {
            for (j in i + 1 until lines.size) {
                if (angleBetween(lines[i], lines[j]) < PARALLEL_DEG &&
                    separation(lines[i], lines[j], cx, cy) > 0.12 * small
                ) pairs += i to j
            }
        }

        var best: Quad? = null
        var bestScore = Float.NEGATIVE_INFINITY
        for (p in pairs.indices) {
            for (q in p + 1 until pairs.size) {
                val (a, b) = pairs[p]
                val (c, d) = pairs[q]
                if (a == c || a == d || b == c || b == d) continue
                val la = lines[a]; val lb = lines[b]; val lc = lines[c]; val ld = lines[d]
                if (angleBetween(la, lc) < CROSS_MIN_DEG || angleBetween(la, ld) < CROSS_MIN_DEG ||
                    angleBetween(lb, lc) < CROSS_MIN_DEG || angleBetween(lb, ld) < CROSS_MIN_DEG
                ) continue

                val corners = listOf(
                    intersect(la, lc) ?: continue,
                    intersect(la, ld) ?: continue,
                    intersect(lb, ld) ?: continue,
                    intersect(lb, lc) ?: continue,
                )
                val margin = 0.06f * small
                if (corners.any { it.x < -margin || it.y < -margin || it.x > w + margin || it.y > h + margin }) continue

                val quad = Quad.ordered(corners)
                if (!quad.isConvex()) continue
                val areaFraction = quad.area() / (w * h)
                if (areaFraction < 0.08f || areaFraction > 0.98f) continue
                val sides = quad.points.indices.map { k ->
                    val s0 = quad.points[k]
                    val s1 = quad.points[(k + 1) % 4]
                    hypot(s1.x - s0.x, s1.y - s0.y)
                }
                if (sides.min() < 0.12f * small) continue
                // Opposite sides of a card seen at a slant stay within a few times each other's length.
                if (max(sides[0], sides[2]) > 2.5f * min(sides[0], sides[2]) ||
                    max(sides[1], sides[3]) > 2.5f * min(sides[1], sides[3])
                ) continue

                val support = quad.points.indices.map { k -> support(e, quad.points[k], quad.points[(k + 1) % 4]) }
                val minSupport = support.min()
                val meanSupport = support.average().toFloat()
                if (minSupport < MIN_SIDE_SUPPORT || meanSupport < MIN_MEAN_SUPPORT) continue

                val score = 0.6f * meanSupport + 0.4f * minSupport + 0.35f * areaFraction
                if (score > bestScore) {
                    bestScore = score
                    best = quad
                }
            }
        }
        return best
    }

    /**
     * Share of the side [p0]-[p1] (leaving out its ends, which a rounded card corner doesn't
     * reach) that runs along an edge facing the same way.
     */
    private fun support(e: Edges, p0: Pt, p1: Pt): Float {
        val dx = p1.x - p0.x
        val dy = p1.y - p0.y
        val len = hypot(dx, dy)
        if (len < 1f) return 0f
        val nx = -dy / len
        val ny = dx / len
        val n = max(12, (len / 2f).toInt())
        var hits = 0
        for (k in 0 until n) {
            val t = 0.1f + 0.8f * k / (n - 1)
            val x = p0.x + dx * t
            val y = p0.y + dy * t
            if (edgeNear(e, x, y, nx, ny, 2) != null) hits++
        }
        return hits.toFloat() / n
    }

    /**
     * The strongest edge pixel within [reach] pixels of (x, y) along the normal (nx, ny) whose
     * gradient faces along that normal; null if there is none.
     */
    private fun edgeNear(e: Edges, x: Float, y: Float, nx: Float, ny: Float, reach: Int): Int? {
        var best: Int? = null
        var bestMag = 0f
        for (o in -reach..reach) {
            val xi = (x + nx * o).roundToInt()
            val yi = (y + ny * o).roundToInt()
            if (xi < 1 || yi < 1 || xi >= e.w - 1 || yi >= e.h - 1) continue
            val i = yi * e.w + xi
            if (!e.strong[i]) continue
            val m = e.mag[i]
            if (abs(e.gx[i] * nx + e.gy[i] * ny) / m < 0.85f) continue
            if (m > bestMag) {
                bestMag = m
                best = i
            }
        }
        return best
    }

    /** Refits each side to the edge pixels along it, then takes the corners where the fits meet. */
    private fun refine(e: Edges, quad: Quad): Quad? {
        val pts = quad.points
        val fitted = pts.indices.map { k ->
            val p0 = pts[k]
            val p1 = pts[(k + 1) % 4]
            val dx = p1.x - p0.x
            val dy = p1.y - p0.y
            val len = hypot(dx, dy)
            val nx = -dy / len
            val ny = dx / len
            val n = max(12, len.toInt())
            val xs = ArrayList<Float>()
            val ys = ArrayList<Float>()
            for (s in 0 until n) {
                val t = 0.1f + 0.8f * s / (n - 1)
                val i = edgeNear(e, p0.x + dx * t, p0.y + dy * t, nx, ny, 3) ?: continue
                xs += (i % e.w).toFloat()
                ys += (i / e.w).toFloat()
            }
            if (xs.size < 8) return null
            fitLine(xs, ys)
        }
        val corners = List(4) { k -> intersect(fitted[(k + 3) % 4], fitted[k]) ?: return null }
        val refined = Quad.ordered(corners)
        // Keep the refit only if it stays close to what the lines found.
        return if (refined.isConvex() && refined.maxCornerDistance(quad) < 0.05f * min(e.w, e.h)) refined else null
    }

    /** Total-least-squares line through the points. */
    private fun fitLine(xs: List<Float>, ys: List<Float>): Line {
        val n = xs.size
        val mx = xs.sum() / n
        val my = ys.sum() / n
        var sxx = 0.0
        var syy = 0.0
        var sxy = 0.0
        for (i in 0 until n) {
            val dx = (xs[i] - mx).toDouble()
            val dy = (ys[i] - my).toDouble()
            sxx += dx * dx
            syy += dy * dy
            sxy += dx * dy
        }
        val dir = 0.5 * atan2(2 * sxy, sxx - syy) // direction of the line
        val theta = dir + PI / 2 // its normal
        val rho = mx * cos(theta) + my * sin(theta)
        return Line(theta, rho, n)
    }

    // endregion
}
