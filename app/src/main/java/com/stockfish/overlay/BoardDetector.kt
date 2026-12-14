package com.stockfish.overlay

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs

/**
 * Overvåger det kalibrerede 8x8 skakbræt på skærmen, registrerer træk ved pixelskift
 * og opdaterer brættets FEN-stilling løbende.
 */
class BoardDetector(private val flipped: Boolean) {

    // Standard startopstilling [row 0..7][col 0..7] i skærmkoordinater
    private val board: Array<Array<Char>> = Array(8) { r ->
        Array(8) { c ->
            val actualRow = if (flipped) 7 - r else r
            val actualCol = if (flipped) 7 - c else c
            initialPieceAt(actualRow, actualCol)
        }
    }

    private var turn: Char = 'w'
    private var prevOccupancy: Array<IntArray>? = null // 0=tom, 1=hvid brik, 2=sort brik

    private fun initialPieceAt(row: Int, col: Int): Char {
        val backRank = charArrayOf('r', 'n', 'b', 'q', 'k', 'b', 'n', 'r')
        return when (row) {
            0 -> backRank[col]
            1 -> 'p'
            6 -> 'P'
            7 -> backRank[col].uppercaseChar()
            else -> '.'
        }
    }

    /**
     * Returnerer ny FEN-streng hvis et træk er registreret siden sidste frame, ellers null.
     */
    fun processBoardBitmap(boardBmp: Bitmap): Pair<String, Char>? {
        val occ = classifyOccupancy(boardBmp)
        val prev = prevOccupancy
        if (prev == null) {
            prevOccupancy = occ
            return buildFen() to turn
        }

        val vacated = mutableListOf<Pair<Int, Int>>()
        val arrived = mutableListOf<Pair<Int, Int>>()

        for (r in 0..7) {
            for (c in 0..7) {
                if (prev[r][c] != occ[r][c]) {
                    if (occ[r][c] == 0 && prev[r][c] != 0) {
                        vacated.add(r to c)
                    } else if (occ[r][c] != 0) {
                        arrived.add(r to c)
                    }
                }
            }
        }

        // Normalt træk (1 felt forladt, 1 felt besat) eller rokade (2 felter forladt, 2 besat)
        if (vacated.isEmpty() || arrived.isEmpty() || vacated.size > 2 || arrived.size > 2) {
            return null
        }

        if (vacated.size == 1 && arrived.size == 1) {
            val (fr, fc) = vacated[0]
            val (tr, tc) = arrived[0]
            val movingPiece = board[fr][fc]
            if (movingPiece == '.') return null

            board[fr][fc] = '.'
            // Bondeforvandling til dronning på baglinjen
            val isWhite = movingPiece.isUpperCase()
            val targetRank = if (flipped) 7 - tr else tr
            board[tr][tc] = when {
                movingPiece == 'P' && targetRank == 0 -> 'Q'
                movingPiece == 'p' && targetRank == 7 -> 'q'
                else -> movingPiece
            }
            turn = if (isWhite) 'b' else 'w'
        } else if (vacated.size == 2 && arrived.size == 2) {
            // Rokade
            val kingFrom = vacated.firstOrNull { (r, c) -> board[r][c].lowercaseChar() == 'k' }
            val rookFrom = vacated.firstOrNull { (r, c) -> board[r][c].lowercaseChar() == 'r' }
            if (kingFrom != null && rookFrom != null) {
                val kingPiece = board[kingFrom.first][kingFrom.second]
                val rookPiece = board[rookFrom.first][rookFrom.second]
                val kingTo = arrived.minByOrNull { (_, c) -> abs(c - rookFrom.second) } ?: arrived[0]
                val rookTo = arrived.first { it != kingTo }

                board[kingFrom.first][kingFrom.second] = '.'
                board[rookFrom.first][rookFrom.second] = '.'
                board[kingTo.first][kingTo.second] = kingPiece
                board[rookTo.first][rookTo.second] = rookPiece
                turn = if (kingPiece.isUpperCase()) 'b' else 'w'
            }
        }

        prevOccupancy = occ
        return buildFen() to turn
    }

    private fun classifyOccupancy(bmp: Bitmap): Array<IntArray> {
        val w = bmp.width
        val h = bmp.height
        val cellW = w / 8f
        val cellH = h / 8f
        val result = Array(8) { IntArray(8) }

        for (r in 0..7) {
            for (c in 0..7) {
                // Sammenlign feltets midte (brik) med feltets hjørne (baggrundsfarve)
                val cornerX = (c * cellW + cellW * 0.12f).toInt().coerceIn(0, w - 1)
                val cornerY = (r * cellH + cellH * 0.12f).toInt().coerceIn(0, h - 1)
                val bgPixel = bmp.getPixel(cornerX, cornerY)
                val bgLum = luminance(bgPixel)

                var maxDiff = 0f
                var pieceLumSum = 0f
                var samples = 0

                for (dy in listOf(0.38f, 0.50f, 0.62f)) {
                    for (dx in listOf(0.38f, 0.50f, 0.62f)) {
                        val px = (c * cellW + cellW * dx).toInt().coerceIn(0, w - 1)
                        val py = (r * cellH + cellH * dy).toInt().coerceIn(0, h - 1)
                        val p = bmp.getPixel(px, py)
                        val diff = colorDistance(bgPixel, p)
                        if (diff > maxDiff) maxDiff = diff
                        pieceLumSum += luminance(p)
                        samples++
                    }
                }

                val avgLum = pieceLumSum / samples
                result[r][c] = when {
                    maxDiff < 42f -> 0 // Tomt felt
                    avgLum > bgLum && avgLum > 145f -> 1 // Hvid brik
                    else -> 2 // Sort brik
                }
            }
        }
        return result
    }

    private fun luminance(color: Int): Float {
        return 0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)
    }

    private fun colorDistance(c1: Int, c2: Int): Float {
        val dr = Color.red(c1) - Color.red(c2)
        val dg = Color.green(c1) - Color.green(c2)
        val db = Color.blue(c1) - Color.blue(c2)
        return kotlin.math.sqrt((dr * dr + dg * dg + db * db).toFloat())
    }

    private fun buildFen(): String {
        val sb = StringBuilder()
        for (r in 0..7) {
            val actualRow = if (flipped) 7 - r else r
            var empty = 0
            for (c in 0..7) {
                val actualCol = if (flipped) 7 - c else c
                val ch = board[actualRow][actualCol]
                if (ch == '.') {
                    empty++
                } else {
                    if (empty > 0) {
                        sb.append(empty)
                        empty = 0
                    }
                    sb.append(ch)
                }
            }
            if (empty > 0) sb.append(empty)
            if (r < 7) sb.append('/')
        }
        sb.append(" $turn KQkq - 0 1")
        return sb.toString()
    }
}
