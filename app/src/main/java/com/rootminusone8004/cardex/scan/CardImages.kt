package com.rootminusone8004.cardex.scan

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.camera.core.ImageProxy
import androidx.exifinterface.media.ExifInterface
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/** Turns camera frames and imported photos into upright, cropped card images on disk. */
object CardImages {

    /** Longest side of a saved card image: sharp enough for OCR, small enough to store. */
    private const val MAX_SIDE = 2000

    /** Longest side of the kept photo a card is cut out of; a little larger than the card itself. */
    const val ORIGINAL_MAX_SIDE = 2400

    /** Extra room kept around the guide frame when no card was found, as a fraction of its size. */
    private const val MARGIN = 0.04f

    /**
     * The part of a captured frame that the preview showed, upright. Capture and preview share
     * one view port, so this matches what was on screen and preview fractions apply to it.
     */
    fun visibleFrame(image: ImageProxy): Bitmap {
        val full = image.toBitmap()
        val crop = image.cropRect
        val visible = Bitmap.createBitmap(full, crop.left, crop.top, crop.width(), crop.height())
        if (visible !== full) full.recycle()
        return scaleDown(rotate(visible, image.imageInfo.rotationDegrees), ORIGINAL_MAX_SIDE)
    }

    /** The guide frame, with a little margin, as a quad in fractions of the frame. */
    fun guideQuad(guide: RectF): Quad {
        val mx = guide.width() * MARGIN
        val my = guide.height() * MARGIN
        return Quad.fromRect(
            (guide.left - mx).coerceAtLeast(0f), (guide.top - my).coerceAtLeast(0f),
            (guide.right + mx).coerceAtMost(1f), (guide.bottom + my).coerceAtMost(1f),
        )
    }

    /**
     * Cuts the card outlined by [quad] (fractions of [source]) out of the photo and straightens
     * it into a rectangle, then turns it [quarterTurns] times clockwise.
     */
    fun straighten(source: Bitmap, quad: Quad, quarterTurns: Int = 0): Bitmap {
        val q = quad.scale(source.width.toFloat(), source.height.toFloat())
        val (qw, qh) = q.size()
        val scale = minOf(1f, MAX_SIDE / max(qw, qh))
        val ow = max(1, (qw * scale).roundToInt())
        val oh = max(1, (qh * scale).roundToInt())

        val matrix = Matrix()
        matrix.setPolyToPoly(
            q.toArray(), 0,
            floatArrayOf(0f, 0f, ow.toFloat(), 0f, ow.toFloat(), oh.toFloat(), 0f, oh.toFloat()), 0,
            4,
        )
        val out = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.WHITE)
            drawBitmap(source, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        }
        return rotate(out, 90 * quarterTurns)
    }

    /** Decodes a photo, applying its EXIF orientation and keeping its longest side near [ORIGINAL_MAX_SIDE]. */
    fun decode(context: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= ORIGINAL_MAX_SIDE) sample *= 2
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null

        val degrees = context.contentResolver.openInputStream(uri)?.use {
            ExifInterface(it).rotationDegrees
        } ?: 0
        return scaleDown(rotate(bitmap, degrees), ORIGINAL_MAX_SIDE)
    }

    fun load(file: File): Bitmap? = BitmapFactory.decodeFile(file.absolutePath)

    fun save(bitmap: Bitmap, file: File) {
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    }

    /** Rotates clockwise; recycles [bitmap] unless [keepSource] (e.g. while it is on screen). */
    fun rotate(bitmap: Bitmap, degrees: Int, keepSource: Boolean = false): Bitmap {
        if (degrees % 360 == 0) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap && !keepSource) bitmap.recycle()
        return rotated
    }

    private fun scaleDown(bitmap: Bitmap, maxSide: Int): Bitmap {
        val longest = max(bitmap.width, bitmap.height)
        if (longest <= maxSide) return bitmap
        val scale = maxSide.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(
            bitmap, (bitmap.width * scale).roundToInt(), (bitmap.height * scale).roundToInt(), true,
        )
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }
}
