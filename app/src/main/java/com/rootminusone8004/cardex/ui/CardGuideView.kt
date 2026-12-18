package com.rootminusone8004.cardex.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.rootminusone8004.cardex.R
import com.rootminusone8004.cardex.scan.Quad
import kotlin.math.min

/**
 * Camera overlay. While no card is found: a card-shaped frame to line the card up with, orange
 * corner marks, and everything outside the frame dimmed. The frame is wide by default; [upright]
 * turns it for cards printed in portrait. Once a card is found ([detected]), its outline is drawn
 * instead and fills with orange as it is held still ([steadiness]).
 */
class CardGuideView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null,
) : View(context, attrs) {

    var upright: Boolean = false
        set(value) {
            field = value
            layoutGuide(width, height)
            invalidate()
        }

    /** The card found in the preview, in fractions of this view; null while searching. */
    var detected: Quad? = null
        set(value) {
            field = value
            invalidate()
        }

    /** 0..1: how close a held-still card is to being captured automatically. */
    var steadiness: Float = 0f
        set(value) {
            field = value
            invalidate()
        }

    private val guideRect = RectF()
    private val density = resources.displayMetrics.density
    private val cornerRadius = 14f * density

    private val dimPaint = Paint().apply { color = Color.argb(150, 0, 0, 0) }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(110, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
    }
    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.primaryOrange)
        style = Paint.Style.STROKE
        strokeWidth = 4f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val foundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.primaryOrange)
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        strokeJoin = Paint.Join.ROUND
    }
    private val foundFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.primaryOrange)
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val dimPath = Path()
    private val cornerPath = Path()
    private val foundPath = Path()

    /** The frame as fractions (0..1) of this view's width and height. */
    fun guideFraction(): RectF {
        if (width == 0 || height == 0) return RectF(0f, 0f, 1f, 1f)
        return RectF(guideRect.left / width, guideRect.top / height, guideRect.right / width, guideRect.bottom / height)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutGuide(w, h)
    }

    private fun layoutGuide(w: Int, h: Int) {
        if (w == 0 || h == 0) return
        val maxW = w * 0.88f
        val maxH = h * 0.78f
        // Standard visiting cards are 85 x 55 mm.
        val ratio = if (upright) CARD_SHORT / CARD_LONG else CARD_LONG / CARD_SHORT
        var gw = maxW
        var gh = gw / ratio
        if (gh > maxH) {
            gh = maxH
            gw = gh * ratio
        }
        val left = (w - gw) / 2
        val top = (h - gh) / 2
        guideRect.set(left, top, left + gw, top + gh)

        dimPath.reset()
        dimPath.fillType = Path.FillType.EVEN_ODD
        dimPath.addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
        dimPath.addRoundRect(guideRect, cornerRadius, cornerRadius, Path.Direction.CW)

        val arm = min(gw, gh) * 0.16f
        val r = guideRect
        val c = cornerRadius
        cornerPath.reset()
        // Each corner: an arm along one edge, the rounded corner, an arm along the other.
        cornerPath.moveTo(r.left, r.top + arm); cornerPath.lineTo(r.left, r.top + c)
        cornerPath.quadTo(r.left, r.top, r.left + c, r.top); cornerPath.lineTo(r.left + arm, r.top)
        cornerPath.moveTo(r.right - arm, r.top); cornerPath.lineTo(r.right - c, r.top)
        cornerPath.quadTo(r.right, r.top, r.right, r.top + c); cornerPath.lineTo(r.right, r.top + arm)
        cornerPath.moveTo(r.right, r.bottom - arm); cornerPath.lineTo(r.right, r.bottom - c)
        cornerPath.quadTo(r.right, r.bottom, r.right - c, r.bottom); cornerPath.lineTo(r.right - arm, r.bottom)
        cornerPath.moveTo(r.left + arm, r.bottom); cornerPath.lineTo(r.left + c, r.bottom)
        cornerPath.quadTo(r.left, r.bottom, r.left, r.bottom - c); cornerPath.lineTo(r.left, r.bottom - arm)
    }

    override fun onDraw(canvas: Canvas) {
        val found = detected
        if (found != null) {
            drawFound(canvas, found)
            return
        }
        canvas.drawPath(dimPath, dimPaint)
        canvas.drawRoundRect(guideRect, cornerRadius, cornerRadius, outlinePaint)
        canvas.drawPath(cornerPath, cornerPaint)
    }

    private fun drawFound(canvas: Canvas, quad: Quad) {
        val q = quad.scale(width.toFloat(), height.toFloat())
        foundPath.reset()
        foundPath.moveTo(q.tl.x, q.tl.y)
        foundPath.lineTo(q.tr.x, q.tr.y)
        foundPath.lineTo(q.br.x, q.br.y)
        foundPath.lineTo(q.bl.x, q.bl.y)
        foundPath.close()

        val outside = Path(foundPath).apply { fillType = Path.FillType.INVERSE_WINDING }
        canvas.drawPath(outside, dimPaint)
        foundFill.alpha = (25 + 85 * steadiness).toInt()
        canvas.drawPath(foundPath, foundFill)
        canvas.drawPath(foundPath, foundPaint)
        for (p in q.points) canvas.drawCircle(p.x, p.y, 4.5f * density, dotPaint)
    }

    private companion object {
        const val CARD_LONG = 85f
        const val CARD_SHORT = 55f
    }
}
