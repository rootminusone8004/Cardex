package com.rootminusone8004.cardex.scan

import android.graphics.Bitmap
import androidx.camera.core.ImageProxy
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/** Builds small grey images for [CardDetector] from camera frames and bitmaps. */
object GrayImages {

    /**
     * The luma plane of a YUV camera frame, limited to its crop rect and averaged down so its
     * longest side is at most [maxSide]. Stays in the sensor's orientation: turn the detected
     * quad with [Quad.rotateFractions] using the frame's rotation.
     */
    fun fromLuma(image: ImageProxy, maxSide: Int): GrayImage {
        val plane = image.planes[0]
        val buffer = plane.buffer.duplicate().apply { rewind() }
        val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val crop = image.cropRect

        val step = max(1, ceil(max(crop.width(), crop.height()).toFloat() / maxSide).toInt())
        val w = crop.width() / step
        val h = crop.height() / step
        val out = IntArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sum = 0
                val x0 = crop.left + x * step
                val y0 = crop.top + y * step
                for (dy in 0 until step) {
                    val row = (y0 + dy) * rowStride
                    for (dx in 0 until step) sum += bytes[row + (x0 + dx) * pixelStride].toInt() and 0xFF
                }
                out[y * w + x] = sum / (step * step)
            }
        }
        return GrayImage(w, h, out)
    }

    /** The bitmap scaled so its longest side is at most [maxSide], as grey. */
    fun fromBitmap(bitmap: Bitmap, maxSide: Int): GrayImage {
        val scale = minOf(1f, maxSide.toFloat() / max(bitmap.width, bitmap.height))
        val w = max(1, (bitmap.width * scale).roundToInt())
        val h = max(1, (bitmap.height * scale).roundToInt())
        val small = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, w, h, true) else bitmap
        val argb = IntArray(w * h)
        small.getPixels(argb, 0, w, 0, 0, w, h)
        if (small !== bitmap) small.recycle()
        val gray = IntArray(w * h) { i ->
            val c = argb[i]
            ((c shr 16 and 0xFF) * 77 + (c shr 8 and 0xFF) * 150 + (c and 0xFF) * 29) shr 8
        }
        return GrayImage(w, h, gray)
    }
}
