package com.rootminusone8004.cardex.scan

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class CardDetectorTest {

    private val w = 360
    private val h = 270

    /** Draws a card (with lines of "text") onto a background, softens it and adds sensor noise. */
    private fun scene(
        card: Quad?,
        background: (Int, Int) -> Int = { _, _ -> 70 },
        cardShade: Int = 215,
        inkShade: Int = 40,
        noise: Int = 8,
        seed: Int = 1,
        extra: (IntArray) -> Unit = {},
    ): GrayImage {
        val px = IntArray(w * h) { background(it % w, it / w) }
        if (card != null) {
            val c = card.scale(w.toFloat(), h.toFloat())
            for (y in 0 until h) for (x in 0 until w) {
                if (inside(c, x + 0.5f, y + 0.5f)) px[y * w + x] = cardShade
            }
            // Text lines in card space, mapped with bilinear interpolation of the corners.
            val lines = listOf(0.15f to 0.22f, 0.3f to 0.34f, 0.5f to 0.55f, 0.62f to 0.66f, 0.74f to 0.78f)
            for ((v0, v1) in lines) {
                var v = v0
                while (v < v1) {
                    var u = 0.12f
                    while (u < 0.7f) {
                        // Break the line into "words".
                        if (((u * 40).toInt() % 5) != 4) {
                            val p = bilinear(c, u, v)
                            val xi = p.x.toInt(); val yi = p.y.toInt()
                            if (xi in 0 until w && yi in 0 until h) px[yi * w + xi] = inkShade
                        }
                        u += 0.6f / w
                    }
                    v += 0.6f / h
                }
            }
        }
        extra(px)
        val soft = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0; var n = 0
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx; val yy = y + dy
                if (xx in 0 until w && yy in 0 until h) { s += px[yy * w + xx]; n++ }
            }
            soft[y * w + x] = s / n
        }
        val rnd = Random(seed)
        for (i in soft.indices) soft[i] = (soft[i] + rnd.nextInt(-noise, noise + 1)).coerceIn(0, 255)
        return GrayImage(w, h, soft)
    }

    private fun bilinear(q: Quad, u: Float, v: Float): Pt {
        val top = Pt(q.tl.x + (q.tr.x - q.tl.x) * u, q.tl.y + (q.tr.y - q.tl.y) * u)
        val bottom = Pt(q.bl.x + (q.br.x - q.bl.x) * u, q.bl.y + (q.br.y - q.bl.y) * u)
        return Pt(top.x + (bottom.x - top.x) * v, top.y + (bottom.y - top.y) * v)
    }

    private fun inside(q: Quad, x: Float, y: Float): Boolean {
        val p = q.points
        for (i in 0 until 4) {
            val a = p[i]; val b = p[(i + 1) % 4]
            if ((b.x - a.x) * (y - a.y) - (b.y - a.y) * (x - a.x) < 0) return false
        }
        return true
    }

    private fun rotated(cx: Float, cy: Float, halfW: Float, halfH: Float, deg: Double): Quad {
        val r = Math.toRadians(deg)
        // Work in pixels for an undistorted rotation, then convert to fractions.
        fun p(dx: Float, dy: Float) = Pt(
            cx + (dx * cos(r) - dy * sin(r)).toFloat(),
            cy + (dx * sin(r) + dy * cos(r)).toFloat(),
        )
        val pts = listOf(p(-halfW, -halfH), p(halfW, -halfH), p(halfW, halfH), p(-halfW, halfH))
        return Quad.ordered(pts).scale(1f / w, 1f / h)
    }

    private fun assertFound(expected: Quad, image: GrayImage, tolerance: Float = 0.012f) {
        val found = CardDetector.detect(image)
        assertNotNull("card not found", found)
        val err = found!!.maxCornerDistance(expected)
        assertTrue("corners off by $err: $found vs $expected", err < tolerance)
    }

    @Test
    fun straightCard() {
        val card = Quad.fromRect(0.15f, 0.2f, 0.85f, 0.76f)
        assertFound(card, scene(card))
    }

    @Test
    fun tiltedCard() {
        val card = rotated(180f, 135f, 120f, 78f, 17.0)
        assertFound(card, scene(card))
    }

    @Test
    fun cardSeenAtASlant() {
        val card = Quad(Pt(0.22f, 0.24f), Pt(0.8f, 0.18f), Pt(0.9f, 0.82f), Pt(0.12f, 0.78f))
        assertFound(card, scene(card))
    }

    @Test
    fun lowContrastCard() {
        val card = Quad.fromRect(0.18f, 0.22f, 0.82f, 0.74f)
        assertFound(card, scene(card, background = { _, _ -> 125 }, cardShade = 165, inkShade = 90, noise = 6))
    }

    @Test
    fun darkCardOnLightTable() {
        val card = rotated(180f, 140f, 110f, 72f, -9.0)
        assertFound(card, scene(card, background = { _, _ -> 205 }, cardShade = 45, inkShade = 200))
    }

    @Test
    fun cardOnTwoToneTableWithAnEdgeBehindIt() {
        val card = rotated(175f, 140f, 105f, 68f, 6.0)
        val table: (Int, Int) -> Int = { x, y -> if (y < 0.35 * x + 40) 150 else 60 }
        assertFound(card, scene(card, background = table, cardShade = 230))
    }

    @Test
    fun smallCardFarAway() {
        val card = Quad.fromRect(0.33f, 0.36f, 0.67f, 0.64f)
        assertFound(card, scene(card))
    }

    @Test
    fun noCardInNoise() {
        assertNull(CardDetector.detect(scene(null, noise = 20, seed = 7)))
    }

    @Test
    fun noCardOnPlainTableWithOneEdge() {
        val table: (Int, Int) -> Int = { x, y -> if (y < 0.4 * x + 60) 160 else 70 }
        assertNull(CardDetector.detect(scene(null, background = table)))
    }

    @Test
    fun noCardWhenOnlyAFewTextLines() {
        // Dark text strokes on a light page: lots of short edges, no card outline.
        val image = scene(null, background = { _, _ -> 200 }, extra = { px ->
            val rnd = Random(3)
            repeat(40) {
                val y0 = rnd.nextInt(10, h - 10)
                val x0 = rnd.nextInt(10, w - 80)
                val len = rnd.nextInt(20, 70)
                for (y in y0 until min(h, y0 + 4)) for (x in x0 until min(w, x0 + len)) px[y * w + x] = 30
            }
        })
        assertNull(CardDetector.detect(image))
    }

    @Test
    fun rotateFractionsMatchesUprightFrame() {
        // A point near the buffer's top-left ends up top-right after a 90° clockwise turn.
        val q = Quad.fromRect(0.1f, 0.2f, 0.5f, 0.6f).rotateFractions(90)
        assertTrue(q.maxCornerDistance(Quad.fromRect(0.4f, 0.1f, 0.8f, 0.5f)) < 1e-5f)
    }

    @Test
    fun orderedStartsTopLeftAndGoesClockwise() {
        val q = Quad.ordered(listOf(Pt(10f, 90f), Pt(90f, 10f), Pt(12f, 8f), Pt(88f, 95f)))
        assertTrue(q.tl == Pt(12f, 8f) && q.tr == Pt(90f, 10f) && q.br == Pt(88f, 95f) && q.bl == Pt(10f, 90f))
        assertTrue(q.isConvex())
    }
}
