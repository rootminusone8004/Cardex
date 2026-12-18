package com.rootminusone8004.cardex.scan

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Reads a card image as well as conditions allow. The photo is read as taken and again after
 * [ImageEnhancer] evens out its lighting and contrast; the better reading leads and the other
 * adds any phones, emails or websites it caught. If little can be read, the image is tried
 * turned a quarter, half and three-quarter turn, in case the card was photographed sideways or
 * upside down. Bangla is read separately with Tesseract and merged in.
 */
class CardTextRecognizer(context: Context) {

    /** Lines read from the card, and how far to turn its image clockwise to read it upright. */
    data class Recognition(val lines: List<OcrLine>, val rotation: Int)

    private val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val bangla = BanglaRecognizer(context.applicationContext)

    suspend fun recognize(file: File): Recognition {
        val photo = withContext(Dispatchers.IO) { CardImages.load(file) } ?: return Recognition(emptyList(), 0)
        val prepared = withContext(Dispatchers.Default) { prepare(photo) }

        var rotation = 0
        var original = prepared
        var enhanced = withContext(Dispatchers.Default) { enhance(original) }
        var plain = readLatin(original)
        var clean = readLatin(enhanced)

        if (maxOf(OcrMerger.score(plain), OcrMerger.score(clean)) < WEAK_READING) {
            // Perhaps the card is sideways or upside down: keep the turn that reads best.
            var best = maxOf(OcrMerger.score(plain), OcrMerger.score(clean))
            for (degrees in intArrayOf(90, 180, 270)) {
                val turned = CardImages.rotate(enhanced, degrees, keepSource = true)
                val reading = readLatin(turned)
                val score = OcrMerger.score(reading)
                if (score > best * 1.5f && score > MIN_ROTATED_SCORE) {
                    best = score
                    rotation = degrees
                    clean = reading
                }
                turned.recycle()
            }
            if (rotation != 0) {
                original = CardImages.rotate(prepared, rotation, keepSource = true)
                enhanced = withContext(Dispatchers.Default) { enhance(original) }
                plain = readLatin(original)
            }
        }

        val banglaLines = withContext(Dispatchers.Default) { bangla.recognize(enhanced) }
        val (main, alt) = if (OcrMerger.score(clean) > OcrMerger.score(plain)) clean to plain else plain to clean
        return Recognition(OcrMerger.merge(main, alt, banglaLines), rotation)
    }

    /** Keeps text a comfortable size for both recognisers without wasting time on huge images. */
    private fun prepare(photo: Bitmap): Bitmap {
        val longest = maxOf(photo.width, photo.height)
        if (longest in MIN_SIDE..MAX_SIDE) return photo
        val scale = (if (longest > MAX_SIDE) MAX_SIDE else MIN_SIDE).toFloat() / longest
        return Bitmap.createScaledBitmap(photo, (photo.width * scale).toInt(), (photo.height * scale).toInt(), true)
    }

    private fun enhance(bitmap: Bitmap): Bitmap {
        val gray = GrayImages.fromBitmap(bitmap, maxOf(bitmap.width, bitmap.height))
        val out = ImageEnhancer.enhance(gray)
        val argb = IntArray(out.pixels.size) { i ->
            val v = out.pixels[i]
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return Bitmap.createBitmap(argb, out.width, out.height, Bitmap.Config.ARGB_8888)
    }

    private suspend fun readLatin(bitmap: Bitmap): List<OcrLine> {
        val result = latin.process(InputImage.fromBitmap(bitmap, 0)).await()
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        return result.textBlocks.flatMap { block ->
            block.lines.map { line ->
                val r = line.boundingBox
                OcrLine(
                    text = line.text,
                    height = (r?.height() ?: 0) / h,
                    box = r?.let { Box(it.left / w, it.top / h, it.right / w, it.bottom / h) },
                    confidence = line.confidence,
                )
            }
        }
    }

    private companion object {
        const val MIN_SIDE = 1200
        const val MAX_SIDE = 2000
        const val WEAK_READING = 40f
        const val MIN_ROTATED_SCORE = 25f
    }
}
