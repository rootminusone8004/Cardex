package com.rootminusone8004.cardex.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrMergerTest {

    @Test
    fun banglaReplacesLatinGibberishInTheSameSpot() {
        val latin = listOf(
            OcrLine("Rahim Uddin", box = Box(0.1f, 0.10f, 0.6f, 0.16f)),
            OcrLine("cAIGa erf", box = Box(0.1f, 0.30f, 0.5f, 0.36f), confidence = 0.3f),
        )
        val bangla = listOf(OcrLine("রহিম ট্রেডার্স", box = Box(0.09f, 0.29f, 0.52f, 0.37f), confidence = 0.8f))
        val merged = OcrMerger.merge(latin, emptyList(), bangla)

        // Same height: the Bangla line starts further left, so it reads first.
        assertEquals(listOf("Rahim Uddin", "রহিম ট্রেডার্স", "cAIGa erf"), merged.map { it.text })
        assertFalse(merged[0].structuredOnly)
        assertFalse(merged[1].structuredOnly)
        assertTrue(merged[2].structuredOnly) // kept only for phones/emails
    }

    @Test
    fun lowConfidenceOrLatinOnlyBanglaReadingsAreDropped() {
        val bangla = listOf(
            OcrLine("ঢাকা", box = Box(0f, 0f, 1f, 0.1f), confidence = 0.2f),
            OcrLine("Dhaka", box = Box(0f, 0.2f, 1f, 0.3f), confidence = 0.9f),
        )
        assertTrue(OcrMerger.merge(emptyList(), emptyList(), bangla).isEmpty())
    }

    @Test
    fun linesComeOutInReadingOrderWithSecondOpinionsLast() {
        val latin = listOf(OcrLine("bottom", box = Box(0f, 0.8f, 1f, 0.9f)))
        val bangla = listOf(OcrLine("উপরে লেখা", box = Box(0f, 0.1f, 1f, 0.2f), confidence = 0.9f))
        val alt = listOf(OcrLine("alt", box = Box(0f, 0f, 1f, 0.05f)))
        val merged = OcrMerger.merge(latin, alt, bangla)
        assertEquals(listOf("উপরে লেখা", "bottom", "alt"), merged.map { it.text })
        assertTrue(merged.last().structuredOnly)
    }
}
