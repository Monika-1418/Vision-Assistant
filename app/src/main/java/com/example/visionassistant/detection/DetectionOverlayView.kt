
package com.example.visionassistant.detection

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import com.example.visionassistant.model.DetectionResult

class DetectionOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GREEN
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 36f
        style = Paint.Style.FILL
        setShadowLayer(4f, 2f, 2f, Color.BLACK)
    }

    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0, 120, 0)
        style = Paint.Style.FILL
    }

    private var detections: List<DetectionResult> = emptyList()

    private var imageWidth = 1
    private var imageHeight = 1

    fun setResults(
        results: List<DetectionResult>,
        sourceWidth: Int,
        sourceHeight: Int
    ) {
        detections = results
        imageWidth = sourceWidth.coerceAtLeast(1)
        imageHeight = sourceHeight.coerceAtLeast(1)
        invalidate()
    }

    fun clearResults() {
        detections = emptyList()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        if (detections.isEmpty()) return

        val scale = minOf(
            width.toFloat() / imageWidth,
            height.toFloat() / imageHeight
        )

        val displayedWidth = imageWidth * scale
        val displayedHeight = imageHeight * scale

        val offsetX = (width - displayedWidth) / 2f
        val offsetY = (height - displayedHeight) / 2f

        detections.forEach { result ->

            val left = offsetX + result.left * scale
            val top = offsetY + result.top * scale
            val right = offsetX + result.right * scale
            val bottom = offsetY + result.bottom * scale

            canvas.drawRect(
                left,
                top,
                right,
                bottom,
                boxPaint
            )

            val confidence = (result.confidence * 100).toInt()

            val label = "${result.label} $confidence%"

            val labelWidth = textPaint.measureText(label) + 20f
            val labelHeight = 44f

            val labelTop = (top - labelHeight).coerceAtLeast(0f)

            canvas.drawRect(
                left,
                labelTop,
                left + labelWidth,
                labelTop + labelHeight,
                backgroundPaint
            )

            canvas.drawText(
                label,
                left + 10f,
                labelTop + 32f,
                textPaint
            )
        }
    }
}
