package com.rootminusone8004.cardex.scan

import kotlin.math.max
import kotlin.math.min

/** A line's position as fractions (0..1) of the image's width and height. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val area get() = max(0f, right - left) * max(0f, bottom - top)
    val centerY get() = (top + bottom) / 2f

    /** Share of this box that [other] covers. */
    fun coveredBy(other: Box): Float {
        val w = min(right, other.right) - max(left, other.left)
        val h = min(bottom, other.bottom) - max(top, other.top)
        if (w <= 0f || h <= 0f || area <= 0f) return 0f
        return w * h / area
    }
}

/**
 * One line of recognised text. [height] is relative to the image height (0..1) and [confidence]
 * runs 0..1. A [structuredOnly] line is a second opinion: the parser takes phones, emails and
 * websites from it, but never a name, title, company or address.
 */
data class OcrLine(
    val text: String,
    val height: Float = 0f,
    val box: Box? = null,
    val confidence: Float = 1f,
    val structuredOnly: Boolean = false,
)

/** Combines what the Latin-script and Bangla recognisers read on the same card. */
object OcrMerger {

    private const val MIN_BANGLA_CONFIDENCE = 0.45f

    fun isBangla(text: String): Boolean {
        val bangla = text.count { it in 'ঀ'..'৿' }
        val letters = text.count { it.isLetter() || it in 'ঀ'..'৿' }
        return bangla >= 2 && bangla >= letters * 0.3f
    }

    /**
     * [latin] is the main Latin-script reading and [latinAlt] a second one (of an enhanced copy
     * of the image); [bangla] comes from the Bangla recogniser. Bangla lines replace whatever
     * the Latin recogniser made of the same spot, which is gibberish for Bangla script, but
     * phones, emails and websites read there are kept. The result is in reading order.
     */
    fun merge(latin: List<OcrLine>, latinAlt: List<OcrLine>, bangla: List<OcrLine>): List<OcrLine> {
        val banglaLines = bangla.filter { isBangla(it.text) && it.confidence >= MIN_BANGLA_CONFIDENCE }

        fun coveredByBangla(line: OcrLine): Boolean {
            val box = line.box ?: return false
            return banglaLines.any { b -> b.box != null && box.coveredBy(b.box) > 0.4f }
        }

        val main = latin.map { if (coveredByBangla(it)) it.copy(structuredOnly = true) else it }
        val ordered = (main + banglaLines).sortedWith(
            compareBy<OcrLine>({ it.box?.centerY ?: Float.MAX_VALUE }, { it.box?.left ?: 0f })
        )
        return ordered + latinAlt.map { it.copy(structuredOnly = true) }
    }

    /** How much readable text a reading holds: confident letters and digits. */
    fun score(lines: List<OcrLine>): Float =
        lines.sumOf { line -> (line.confidence * line.text.count { it.isLetterOrDigit() }).toDouble() }.toFloat()
}
