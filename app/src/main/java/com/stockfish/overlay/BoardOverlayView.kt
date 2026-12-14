package com.stockfish.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

class BoardOverlayView(context: Context) : View(context) {

    private var bestMove: String? = null
    private var flipped: Boolean = false

    private val fromFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(110, 239, 68, 68)
        style = Paint.Style.FILL
    }

    private val toFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(145, 220, 38, 38)
        style = Paint.Style.FILL
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(220, 38, 38)
        style = Paint.Style.STROKE
        strokeWidth = 6f
    }

    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(220, 38, 38)
        style = Paint.Style.STROKE
        strokeWidth = 12f
        strokeCap = Paint.Cap.ROUND
    }

    private val arrowHeadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(220, 38, 38)
        style = Paint.Style.FILL
    }

    fun setMove(uciMove: String?, isFlipped: Boolean) {
        bestMove = uciMove
        flipped = isFlipped
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val move = bestMove ?: return
        if (move.length < 4 || move == "(none)") return

        val files = "abcdefgh"
        val fromFile = files.indexOf(move[0])
        val fromRank = move[1].digitToIntOrNull() ?: return
        val toFile = files.indexOf(move[2])
        val toRank = move[3].digitToIntOrNull() ?: return

        if (fromFile !in 0..7 || toFile !in 0..7 || fromRank !in 1..8 || toRank !in 1..8) return

        val sqSize = width / 8f

        fun cellRect(file: Int, rank: Int): RectF {
            val col = if (flipped) 7 - file else file
            val row = if (flipped) rank - 1 else 8 - rank
            val left = col * sqSize
            val top = row * sqSize
            return RectF(left, top, left + sqSize, top + sqSize)
        }

        val fromRect = cellRect(fromFile, fromRank)
        val toRect = cellRect(toFile, toRank)

        canvas.drawRect(fromRect, fromFillPaint)
        canvas.drawRect(fromRect, borderPaint)

        canvas.drawRect(toRect, toFillPaint)
        canvas.drawRect(toRect, borderPaint)

        val x1 = fromRect.centerX()
        val y1 = fromRect.centerY()
        val x2 = toRect.centerX()
        val y2 = toRect.centerY()

        canvas.drawLine(x1, y1, x2, y2, arrowPaint)

        val angle = atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())
        val headLen = sqSize * 0.32f
        val path = Path().apply {
            moveTo(x2, y2)
            lineTo(
                (x2 - headLen * cos(angle - Math.PI / 6)).toFloat(),
                (y2 - headLen * sin(angle - Math.PI / 6)).toFloat()
            )
            lineTo(
                (x2 - headLen * cos(angle + Math.PI / 6)).toFloat(),
                (y2 - headLen * sin(angle + Math.PI / 6)).toFloat()
            )
            close()
        }
        canvas.drawPath(path, arrowHeadPaint)
    }
}
