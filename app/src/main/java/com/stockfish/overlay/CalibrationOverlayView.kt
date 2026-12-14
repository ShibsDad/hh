package com.stockfish.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import kotlin.math.max
import kotlin.math.min

class CalibrationOverlayView(
    context: Context,
    initialRect: RectF,
    private val onConfirm: (RectF) -> Unit
) : View(context) {

    private val boxRect = RectF(initialRect)
    private var dragMode = 0 // 0=none, 1=move, 2=resize bottom-right
    private var lastX = 0f
    private var lastY = 0f

    private val dimPaint = Paint().apply {
        color = Color.argb(120, 0, 0, 0)
    }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(180, 239, 68, 68)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(220, 38, 38)
        style = Paint.Style.FILL
    }
    private val btnRect = RectF()
    private val btnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(5, 150, 105)
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 40f
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)

        // Tegn 8x8 gitter
        canvas.drawRect(boxRect, gridPaint)
        val step = boxRect.width() / 8f
        for (i in 1..7) {
            val x = boxRect.left + i * step
            val y = boxRect.top + i * step
            canvas.drawLine(x, boxRect.top, x, boxRect.bottom, gridPaint)
            canvas.drawLine(boxRect.left, y, boxRect.right, y, gridPaint)
        }

        // Håndtag nederst til højre til størrelse
        canvas.drawCircle(boxRect.right, boxRect.bottom, 34f, handlePaint)

        // Gem-knap
        val btnW = 460f
        val btnH = 110f
        val btnTop = if (boxRect.bottom + 150f < height) boxRect.bottom + 30f else max(60f, boxRect.top - 140f)
        btnRect.set((width - btnW) / 2f, btnTop, (width + btnW) / 2f, btnTop + btnH)
        canvas.drawRoundRect(btnRect, 20f, 20f, btnPaint)
        canvas.drawText("GEM BRÆT-POSITION", btnRect.centerX(), btnRect.centerY() + 14f, textPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                if (btnRect.contains(x, y)) {
                    onConfirm(RectF(boxRect))
                    return true
                }
                val distCorner = Math.hypot((x - boxRect.right).toDouble(), (y - boxRect.bottom).toDouble())
                dragMode = when {
                    distCorner < 75.0 -> 2
                    boxRect.contains(x, y) -> 1
                    else -> 0
                }
                lastX = x
                lastY = y
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = x - lastX
                val dy = y - lastY
                if (dragMode == 1) {
                    boxRect.offset(dx, dy)
                } else if (dragMode == 2) {
                    val newSize = max(240f, min(width.toFloat(), boxRect.width() + dx))
                    boxRect.right = boxRect.left + newSize
                    boxRect.bottom = boxRect.top + newSize
                }
                lastX = x
                lastY = y
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                dragMode = 0
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
