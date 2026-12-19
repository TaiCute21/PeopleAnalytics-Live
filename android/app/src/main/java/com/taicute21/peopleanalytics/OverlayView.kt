package com.taicute21.peopleanalytics

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import kotlin.math.max

/**
 * Draws the vertical counting line, arrows, person boxes, face boxes, centroids, and labels
 * aligned with CameraX PreviewView (ScaleType.FILL_CENTER).
 */
class OverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    @Volatile
    private var people: List<TrackedPerson> = emptyList()
    @Volatile
    private var frameWidth: Int = 1
    @Volatile
    private var frameHeight: Int = 1
    @Volatile
    private var linePosition: Float = 0.5f
    @Volatile
    private var faceEnabled: Boolean = true

    private val density = resources.displayMetrics.density

    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EF4444")
        strokeWidth = 3f * density
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(14f * density, 8f * density), 0f)
    }

    private val arrowInPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4ADE80")
        strokeWidth = 3f * density
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val arrowOutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F87171")
        strokeWidth = 3f * density
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val arrowTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 14f * density
        isFakeBoldText = true
    }

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 2.2f * density
        style = Paint.Style.STROKE
    }

    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 4f * density
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#38BDF8")
        strokeWidth = 1.8f * density
        style = Paint.Style.STROKE
    }

    private val centroidFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FACC15")
        style = Paint.Style.FILL
    }

    private val centroidStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        strokeWidth = 1.5f * density
        style = Paint.Style.STROKE
    }

    private val labelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val labelTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = 12f * density
        isFakeBoldText = true
    }

    private val tempPath = Path()
    private val tempRect = RectF()

    fun updateResults(
        people: List<TrackedPerson>,
        frameWidth: Int,
        frameHeight: Int,
        linePosition: Float,
        faceEnabled: Boolean
    ) {
        this.people = people
        this.frameWidth = max(1, frameWidth)
        this.frameHeight = max(1, frameHeight)
        this.linePosition = linePosition
        this.faceEnabled = faceEnabled
        postInvalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return

        // Match PreviewView FILL_CENTER scaling
        val scale = max(viewW / frameWidth, viewH / frameHeight)
        val offsetX = (viewW - frameWidth * scale) / 2f
        val offsetY = (viewH - frameHeight * scale) / 2f

        // Vertical counting line
        val lineX = offsetX + (frameWidth * linePosition) * scale
        tempPath.reset()
        tempPath.moveTo(lineX, 0f)
        tempPath.lineTo(lineX, viewH)
        canvas.drawPath(tempPath, linePaint)

        // Direction arrows & labels
        val arrowLen = 28f * density
        val arrowInY = viewH * 0.36f
        val arrowOutY = viewH * 0.62f

        drawArrow(canvas, lineX - arrowLen, arrowInY, lineX + arrowLen, arrowInY, arrowInPaint)
        arrowTextPaint.color = Color.parseColor("#4ADE80")
        canvas.drawText("VÀO", lineX + arrowLen + 6f * density, arrowInY + 5f * density, arrowTextPaint)

        drawArrow(canvas, lineX + arrowLen, arrowOutY, lineX - arrowLen, arrowOutY, arrowOutPaint)
        arrowTextPaint.color = Color.parseColor("#F87171")
        val outLabel = "RA"
        val outWidth = arrowTextPaint.measureText(outLabel)
        canvas.drawText(outLabel, lineX - arrowLen - outWidth - 6f * density, arrowOutY + 5f * density, arrowTextPaint)

        // Draw people
        val cornerLen = 14f * density
        for (p in people) {
            val left = offsetX + p.rect.left * scale
            val top = offsetY + p.rect.top * scale
            val right = offsetX + p.rect.right * scale
            val bottom = offsetY + p.rect.bottom * scale

            val color = when (p.genderAge?.gender) {
                "Nam" -> Color.parseColor("#38BDF8")
                "Nữ" -> Color.parseColor("#F472B6")
                else -> Color.parseColor("#4ADE80")
            }

            boxPaint.color = color
            cornerPaint.color = color
            canvas.drawRect(left, top, right, bottom, boxPaint)

            // Corner accents
            canvas.drawLine(left, top, left + cornerLen, top, cornerPaint)
            canvas.drawLine(left, top, left, top + cornerLen, cornerPaint)
            canvas.drawLine(right, top, right - cornerLen, top, cornerPaint)
            canvas.drawLine(right, top, right, top + cornerLen, cornerPaint)
            canvas.drawLine(left, bottom, left + cornerLen, bottom, cornerPaint)
            canvas.drawLine(left, bottom, left, bottom - cornerLen, cornerPaint)
            canvas.drawLine(right, bottom, right - cornerLen, bottom, cornerPaint)
            canvas.drawLine(right, bottom, right, bottom - cornerLen, cornerPaint)

            // Face box if detected
            if (faceEnabled && p.faceRect != null) {
                val fl = offsetX + p.faceRect.left * scale
                val ft = offsetY + p.faceRect.top * scale
                val fr = offsetX + p.faceRect.right * scale
                val fb = offsetY + p.faceRect.bottom * scale
                canvas.drawRect(fl, ft, fr, fb, facePaint)
            }

            // Centroid dot
            val cx = offsetX + p.cx * scale
            val cy = offsetY + p.cy * scale
            canvas.drawCircle(cx, cy, 5f * density, centroidFillPaint)
            canvas.drawCircle(cx, cy, 6f * density, centroidStrokePaint)

            // Label pill
            val label = buildString {
                append("ID:").append(p.id)
                val ga = p.genderAge
                if (ga != null) {
                    append(" | ").append(ga.gender)
                    append(" | ").append(ga.ageGroup)
                }
            }
            val textW = labelTextPaint.measureText(label)
            val padH = 6f * density
            val padV = 4f * density
            val textH = 14f * density
            val bgTop = max(0f, top - textH - padV * 2f)
            val bgLeft = left.coerceIn(0f, max(0f, viewW - textW - padH * 2f))
            tempRect.set(bgLeft, bgTop, bgLeft + textW + padH * 2f, bgTop + textH + padV * 2f)

            labelBgPaint.color = Color.argb(225, Color.red(color), Color.green(color), Color.blue(color))
            canvas.drawRoundRect(tempRect, 6f * density, 6f * density, labelBgPaint)
            canvas.drawText(label, tempRect.left + padH, tempRect.bottom - padV - 2f * density, labelTextPaint)
        }
    }

    private fun drawArrow(
        canvas: Canvas,
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        paint: Paint
    ) {
        canvas.drawLine(startX, startY, endX, endY, paint)
        val dir = if (endX >= startX) -1f else 1f
        val head = 8f * density
        canvas.drawLine(endX, endY, endX + dir * head, endY - head * 0.7f, paint)
        canvas.drawLine(endX, endY, endX + dir * head, endY + head * 0.7f, paint)
    }
}
