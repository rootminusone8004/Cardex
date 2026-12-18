package com.rootminusone8004.cardex.scan

import android.content.Context
import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File

/**
 * Reads Bangla text with Tesseract and its Bangla model (assets/tessdata/ben.traineddata,
 * copied to app storage on first use because Tesseract reads it from a file).
 */
class BanglaRecognizer(private val context: Context) {

    private val dataDir: File by lazy { installModel() }

    /** Recognised Bangla lines with their boxes as fractions of [image]; empty if nothing is read. */
    @Synchronized
    fun recognize(image: Bitmap): List<OcrLine> {
        val api = TessBaseAPI()
        try {
            if (!api.init(dataDir.absolutePath, LANGUAGE, TessBaseAPI.OEM_LSTM_ONLY)) return emptyList()
            // Cards have short lines scattered over the surface rather than paragraphs.
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT)
            api.setImage(image)
            api.getUTF8Text() // runs recognition
            val iterator = api.resultIterator ?: return emptyList()
            val w = image.width.toFloat()
            val h = image.height.toFloat()
            val lines = ArrayList<OcrLine>()
            try {
                iterator.begin()
                val level = TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE
                do {
                    val text = iterator.getUTF8Text(level)?.trim().orEmpty()
                    if (text.isEmpty()) continue
                    val r = iterator.getBoundingRect(level)
                    lines += OcrLine(
                        text = text,
                        height = r.height() / h,
                        box = Box(r.left / w, r.top / h, r.right / w, r.bottom / h),
                        confidence = iterator.confidence(level) / 100f,
                    )
                } while (iterator.next(level))
            } finally {
                iterator.delete()
            }
            return lines
        } catch (e: Exception) {
            return emptyList()
        } finally {
            api.recycle()
        }
    }

    private fun installModel(): File {
        val root = File(context.filesDir, "tesseract")
        val target = File(root, "tessdata/$LANGUAGE.traineddata")
        val asset = "tessdata/$LANGUAGE.traineddata"
        val size = context.assets.openFd(asset).use { it.length }
        if (!target.exists() || target.length() != size) {
            target.parentFile?.mkdirs()
            context.assets.open(asset).use { input -> target.outputStream().use { input.copyTo(it) } }
        }
        return root
    }

    private companion object {
        const val LANGUAGE = "ben"
    }
}
