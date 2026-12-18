package com.rootminusone8004.cardex.scan

import org.junit.Assert.assertTrue
import org.junit.Test

class ImageEnhancerTest {

    private val w = 400
    private val h = 240

    /** Text strokes on paper lit from one side: the far side is in deep shadow. */
    private fun shadowedCard(ink: Int = 20, paper: Int = 230, darkCard: Boolean = false): GrayImage {
        val px = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            val light = 1f - 0.7f * x / w // 100% on the left down to 30% on the right
            val isInk = (y / 12) % 3 == 1 && (x / 6) % 4 != 3
            val base = if (darkCard) (if (isInk) paper else ink) else (if (isInk) ink else paper)
            (base * light).toInt()
        }
        return GrayImage(w, h, px)
    }

    /** Contrast between ink and paper in a vertical strip starting at [x0]. */
    private fun contrast(img: GrayImage, x0: Int): Int {
        var inkSum = 0; var inkN = 0; var paperSum = 0; var paperN = 0
        for (y in 0 until h) for (x in x0 until x0 + 40) {
            val isInk = (y / 12) % 3 == 1 && (x / 6) % 4 != 3
            val v = img.pixels[y * w + x]
            if (isInk) { inkSum += v; inkN++ } else { paperSum += v; paperN++ }
        }
        return paperSum / paperN - inkSum / inkN
    }

    @Test
    fun shadowsAreEvenedOut() {
        val before = shadowedCard()
        val after = ImageEnhancer.enhance(before)
        // Before, the shadowed side has a fraction of the lit side's contrast.
        assertTrue(contrast(before, 340) < contrast(before, 20) / 2)
        // After, both sides are strongly and similarly contrasted.
        val lit = contrast(after, 20)
        val dark = contrast(after, 340)
        assertTrue("lit $lit dark $dark", dark > 150 && lit > 150 && dark > lit * 0.75)
    }

    @Test
    fun darkCardsBecomeDarkTextOnLightPaper() {
        val after = ImageEnhancer.enhance(shadowedCard(darkCard = true))
        // Paper (the card) is light and ink is dark after enhancement.
        assertTrue(contrast(after, 20) > 150)
        assertTrue(contrast(after, 340) > 120)
    }
}
