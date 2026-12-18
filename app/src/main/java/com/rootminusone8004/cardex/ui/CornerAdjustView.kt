package com.rootminusone8004.cardex.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.Magnifier
import androidx.core.content.ContextCompat
import com.rootminusone8004.cardex.R
import com.rootminusone8004.cardex.scan.Quad
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/**
 * Shows a photo with the card's outline on it; each corner can be dragged onto the card's
 * real corner, and each side moved as a whole by the handle at its middle. A magnifier follows the finger where the platform has one. The outline can't
 * be dragged inside out.
 */
class CornerAdjustView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {

    private var bitmap: Bitmap? = null
    private var corners = FloatArray(8) // fractions of the bitmap: tl, tr, br, bl
    private val imageRect = RectF()
    /** The handle being dragged: 0–3 a corner, 4–7 the edge from corner (n - 4) to the next. */
    private var active = -1
    private var lastX = 0f
    private var lastY = 0f

    private val density = resources.displayMetrics.density
    private val orange = ContextCompat.getColor(context, R.color.primaryOrange)
    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dimPaint = Paint().apply { color = Color.argb(140, 0, 0, 0) }
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = orange
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
    }
    private val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, Color.red(orange), Color.green(orange), Color.blue(orange)) }
    private val handleRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * density
    }
    private val handleRadius = 13f * density
    private val edgeHandleLength = 26f * density
    private val edgeHandleWidth = 9f * density
    private val edgeHandleRect = RectF()
    private val touchRadius = 44f * density
    private val path = Path()

    private val magnifier: Magnifier? = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> Magnifier.Builder(this).build()
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> @Suppress("DEPRECATION") Magnifier(this)
        else -> null
    }

    /** The outline as fractions of the photo, in the order the corners were given. */
    val quad: Quad get() = Quad.fromArray(corners)

    fun setImage(image: Bitmap, outline: Quad) {
        bitmap = image
        corners = outline.toArray()
        layoutImage()
        invalidate()
    }

    /** Moves the outline to the photo's edges, for when the card was not found at all. */
    fun selectWholeImage() {
        corners = Quad.fromRect(0f, 0f, 1f, 1f).toArray()
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutImage()
    }

    /** Fits the photo inside the view, leaving room around it to grab corners at its edge. */
    private fun layoutImage() {
        val b = bitmap ?: return
        if (width == 0 || height == 0) return
        val pad = 28f * density
        val scale = min((width - 2 * pad) / b.width, (height - 2 * pad) / b.height)
        val w = b.width * scale
        val h = b.height * scale
        val left = (width - w) / 2
        val top = (height - h) / 2
        imageRect.set(left, top, left + w, top + h)
    }

    private fun px(i: Int) = imageRect.left + corners[2 * i] * imageRect.width()
    private fun py(i: Int) = imageRect.top + corners[2 * i + 1] * imageRect.height()

    /** Middle of the edge from corner [i] to the next one. */
    private fun mx(i: Int) = (px(i) + px((i + 1) % 4)) / 2
    private fun my(i: Int) = (py(i) + py((i + 1) % 4)) / 2

    private fun handleX(h: Int) = if (h < 4) px(h) else mx(h - 4)
    private fun handleY(h: Int) = if (h < 4) py(h) else my(h - 4)

    override fun onDraw(canvas: Canvas) {
        val b = bitmap ?: return
        canvas.drawBitmap(b, null, imageRect, imagePaint)

        path.reset()
        path.moveTo(px(0), py(0))
        for (i in 1..3) path.lineTo(px(i), py(i))
        path.close()

        val dim = Path(path).apply {
            fillType = Path.FillType.INVERSE_WINDING
        }
        canvas.save()
        canvas.clipRect(imageRect)
        canvas.drawPath(dim, dimPaint)
        canvas.restore()

        canvas.drawPath(path, edgePaint)
        // Edge handles: drag one to move a whole side, e.g. when only part of the card was found.
        for (i in 0..3) {
            val angle = Math.toDegrees(
                atan2((py((i + 1) % 4) - py(i)).toDouble(), (px((i + 1) % 4) - px(i)).toDouble())
            ).toFloat()
            canvas.save()
            canvas.rotate(angle, mx(i), my(i))
            edgeHandleRect.set(
                mx(i) - edgeHandleLength / 2, my(i) - edgeHandleWidth / 2,
                mx(i) + edgeHandleLength / 2, my(i) + edgeHandleWidth / 2,
            )
            canvas.drawRoundRect(edgeHandleRect, edgeHandleWidth / 2, edgeHandleWidth / 2, handleFill)
            canvas.drawRoundRect(edgeHandleRect, edgeHandleWidth / 2, edgeHandleWidth / 2, handleRing)
            canvas.restore()
        }
        for (i in 0..3) {
            canvas.drawCircle(px(i), py(i), handleRadius, handleFill)
            canvas.drawCircle(px(i), py(i), handleRadius, handleRing)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (bitmap == null) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Corners win over edge handles when both are within reach.
                val corner = (0..3).minBy { hypot(px(it) - event.x, py(it) - event.y) }
                val edge = (4..7).minBy { hypot(handleX(it) - event.x, handleY(it) - event.y) }
                active = when {
                    hypot(px(corner) - event.x, py(corner) - event.y) <= touchRadius -> corner
                    hypot(handleX(edge) - event.x, handleY(edge) - event.y) <= touchRadius -> edge
                    else -> return false
                }
                lastX = event.x
                lastY = event.y
                parent?.requestDisallowInterceptTouchEvent(true)
                magnifier?.show(handleX(active), handleY(active))
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (active < 0) return false
                val moved = corners.copyOf()
                if (active < 4) {
                    moved[2 * active] = ((event.x - imageRect.left) / imageRect.width()).coerceIn(0f, 1f)
                    moved[2 * active + 1] = ((event.y - imageRect.top) / imageRect.height()).coerceIn(0f, 1f)
                } else {
                    // Move both ends of the side by the finger's movement.
                    val dx = (event.x - lastX) / imageRect.width()
                    val dy = (event.y - lastY) / imageRect.height()
                    for (c in intArrayOf(active - 4, (active - 3) % 4)) {
                        moved[2 * c] = (moved[2 * c] + dx).coerceIn(0f, 1f)
                        moved[2 * c + 1] = (moved[2 * c + 1] + dy).coerceIn(0f, 1f)
                    }
                }
                lastX = event.x
                lastY = event.y
                if (Quad.fromArray(moved).isConvex()) {
                    corners = moved
                    invalidate()
                }
                // Show the corner under the finger; for an edge, its nearer end.
                val (mxp, myp) = if (active < 4) px(active) to py(active) else {
                    val a = active - 4
                    val b = (active - 3) % 4
                    if (hypot(px(a) - event.x, py(a) - event.y) < hypot(px(b) - event.x, py(b) - event.y))
                        px(a) to py(a) else px(b) to py(b)
                }
                magnifier?.show(mxp, myp)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                active = -1
                magnifier?.dismiss()
                return true
            }
        }
        return false
    }
}
