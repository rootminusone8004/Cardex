package com.rootminusone8004.cardex.scan

import kotlin.math.max
import kotlin.math.min

/**
 * Cleans a card photo up for text recognition in poor conditions: shadows, uneven or dim
 * light, faded print, and dark cards with light text. The light and dark levels are estimated
 * across the card and each pixel is stretched between its local levels, so the paper becomes
 * evenly white and the ink black everywhere. Dark cards come out as dark text on white, which
 * is what text recognisers expect.
 */
object ImageEnhancer {

    /** The smallest light-to-dark spread that is stretched to full contrast; keeps blank paper from becoming noise. */
    private const val MIN_RANGE = 28f

    fun enhance(image: GrayImage): GrayImage {
        val w = image.width
        val h = image.height
        val px = image.pixels
        val darkCard = median(px) < 110
        val high = localLevel(px, w, h, 0.95f)
        val low = localLevel(px, w, h, 0.05f)
        val out = IntArray(w * h) { i ->
            val hi = high[i]
            val lo = low[i]
            val v = px[i].toFloat()
            val t = if (darkCard) {
                // Card is the dark level; light text should come out black.
                val range = maxOf(hi - lo, MIN_RANGE)
                (lo + range - v) / range
            } else {
                // Paper is the light level; ink should come out black.
                val range = maxOf(hi - lo, MIN_RANGE, hi * 0.35f)
                (v - (hi - range)) / range
            }
            (t * 255f).toInt().coerceIn(0, 255)
        }
        return GrayImage(w, h, out)
    }

    /**
     * The [fraction] percentile of brightness around every pixel, measured in blocks larger
     * than text strokes, smoothed and interpolated back to full size.
     */
    private fun localLevel(src: IntArray, w: Int, h: Int, fraction: Float): FloatArray {
        val block = max(12, min(w, h) / 24)
        val gw = (w + block - 1) / block
        val gh = (h + block - 1) / block
        var grid = FloatArray(gw * gh)
        val hist = IntArray(256)
        for (gy in 0 until gh) {
            for (gx in 0 until gw) {
                hist.fill(0)
                var n = 0
                for (y in gy * block until min(h, (gy + 1) * block)) {
                    for (x in gx * block until min(w, (gx + 1) * block)) {
                        hist[src[y * w + x]]++
                        n++
                    }
                }
                val target = (n * fraction).toInt()
                var v = 0
                var seen = hist[0]
                while (v < 255 && seen <= target) {
                    v++
                    seen += hist[v]
                }
                grid[gy * gw + gx] = v.toFloat()
            }
        }
        repeat(2) {
            val next = FloatArray(gw * gh)
            for (gy in 0 until gh) for (gx in 0 until gw) {
                var s = 0f
                var c = 0
                for (dy in -1..1) for (dx in -1..1) {
                    val x = gx + dx
                    val y = gy + dy
                    if (x in 0 until gw && y in 0 until gh) {
                        s += grid[y * gw + x]
                        c++
                    }
                }
                next[gy * gw + gx] = s / c
            }
            grid = next
        }

        val out = FloatArray(w * h)
        for (y in 0 until h) {
            val fy = ((y + 0.5f) / block - 0.5f).coerceIn(0f, (gh - 1).toFloat())
            val y0 = fy.toInt()
            val y1 = min(y0 + 1, gh - 1)
            val ty = fy - y0
            for (x in 0 until w) {
                val fx = ((x + 0.5f) / block - 0.5f).coerceIn(0f, (gw - 1).toFloat())
                val x0 = fx.toInt()
                val x1 = min(x0 + 1, gw - 1)
                val tx = fx - x0
                val top = grid[y0 * gw + x0] * (1 - tx) + grid[y0 * gw + x1] * tx
                val bottom = grid[y1 * gw + x0] * (1 - tx) + grid[y1 * gw + x1] * tx
                out[y * w + x] = top * (1 - ty) + bottom * ty
            }
        }
        return out
    }

    private fun median(px: IntArray): Int {
        val hist = IntArray(256)
        for (v in px) hist[v]++
        var seen = 0
        for (i in 0..255) {
            seen += hist[i]
            if (seen * 2 >= px.size) return i
        }
        return 255
    }
}
