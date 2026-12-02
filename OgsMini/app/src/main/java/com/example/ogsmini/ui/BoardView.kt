package com.example.ogsmini.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import com.example.ogsmini.GameUi
import com.example.ogsmini.core.Coord
import com.example.ogsmini.core.Stone
import kotlin.math.roundToInt

private val Wood = Color(0xFFDCB35C)
private val GridColor = Color(0xFF3A2A10)
private val BlackStone = Color(0xFF111111)
private val WhiteStone = Color(0xFFF7F7F2)
private val WhiteEdge = Color(0xFF555555)
private val MarkOnEmpty = Color(0xFF2B1D08)
private val MarkOnBlack = Color(0xFFF2F2F2)

private fun starPoints(w: Int, h: Int): List<Pair<Int, Int>> {
    if (w != h) return emptyList()
    val axis = when (w) {
        19 -> listOf(3, 9, 15)
        13 -> listOf(3, 6, 9)
        9 -> listOf(2, 4, 6)
        else -> emptyList()
    }
    return axis.flatMap { x -> axis.map { y -> Pair(x, y) } }
}

private fun DrawScope.drawStone(center: Offset, radius: Float, white: Boolean, alpha: Float = 1f) {
    drawCircle(if (white) WhiteStone else BlackStone, radius, center, alpha)
    if (white) drawCircle(WhiteEdge, radius, center, alpha, Stroke(width = radius * 0.08f))
}

/** Текст по центру точки (cx, cy): по вертикали выравнивается по середине строки, а не по базовой линии. */
private fun DrawScope.drawCentered(paint: Paint, text: String, cx: Float, cy: Float, textSize: Float, color: Color) {
    paint.textSize = textSize
    paint.color = color.toArgb()
    val baseline = cy - (paint.ascent() + paint.descent()) / 2f
    drawContext.canvas.nativeCanvas.drawText(text, cx, baseline, paint)
}

/**
 * Доска: поле с отступом в одну клетку вокруг линий, подписи координат в этом отступе, камни, последний ход,
 * пробный камень, мёртвые камни и пометки анализа (фигуры и надписи).
 */
@Composable
fun GoBoardView(ui: GameUi, onTap: (Int, Int) -> Unit, modifier: Modifier = Modifier) {
    val w = ui.width
    val h = ui.height
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
    }
    Canvas(
        modifier = modifier
            .aspectRatio((w + 1f) / (h + 1f))
            .pointerInput(w, h) {
                detectTapGestures { offset ->
                    val cell = size.width / (w + 1f)
                    val x = ((offset.x - cell) / cell).roundToInt()
                    val y = ((offset.y - cell) / cell).roundToInt()
                    if (x in 0 until w && y in 0 until h) onTap(x, y)
                }
            }
    ) {
        val cell = size.width / (w + 1f)
        fun at(x: Int, y: Int) = Offset(cell * (x + 1), cell * (y + 1))

        drawRect(Wood)
        for (i in 0 until w) drawLine(GridColor, at(i, 0), at(i, h - 1), strokeWidth = 1.5f)
        for (j in 0 until h) drawLine(GridColor, at(0, j), at(w - 1, j), strokeWidth = 1.5f)
        for ((sx, sy) in starPoints(w, h)) drawCircle(GridColor, cell * 0.09f, at(sx, sy))

        // Координаты: буквы сверху и снизу, числа слева и справа (строки считаются снизу)
        val coordColor = GridColor.copy(alpha = 0.75f)
        val coordSize = cell * 0.42f
        for (i in 0 until w) {
            val label = Coord.columnLabel(i)
            drawCentered(paint, label, cell * (i + 1), cell * 0.5f, coordSize, coordColor)
            drawCentered(paint, label, cell * (i + 1), cell * (h + 0.5f), coordSize, coordColor)
        }
        for (j in 0 until h) {
            val label = (h - j).toString()
            drawCentered(paint, label, cell * 0.5f, cell * (j + 1), coordSize, coordColor)
            drawCentered(paint, label, cell * (w + 0.5f), cell * (j + 1), coordSize, coordColor)
        }

        val radius = cell * 0.47f
        if (ui.cells.size == w * h) {
            for (i in ui.cells.indices) {
                val v = ui.cells[i]
                if (v == 0) continue
                val dead = i in ui.removed
                drawStone(at(i % w, i / w), radius, white = v == 2, alpha = if (dead) 0.35f else 1f)
            }
            if (ui.lastMove in ui.cells.indices && ui.cells[ui.lastMove] != 0) {
                val white = ui.cells[ui.lastMove] == 2
                drawCircle(
                    if (white) BlackStone else WhiteStone,
                    cell * 0.2f,
                    at(ui.lastMove % w, ui.lastMove / w),
                    style = Stroke(width = cell * 0.08f),
                )
            }
        }
        if (ui.pending in 0 until w * h) {
            val c = at(ui.pending % w, ui.pending / w)
            drawStone(c, radius, white = ui.toPlay == Stone.WHITE, alpha = 0.6f)
            drawCircle(Color(0xFFD32F2F), radius * 0.35f, c, style = Stroke(width = cell * 0.08f))
        }

        // Пометки анализа лежат поверх камней; на пустой точке надпись закрывает линии сетки
        for ((i, mark) in ui.marks) {
            if (i !in 0 until w * h) continue
            val c = at(i % w, i / w)
            val stone = if (ui.cells.size == w * h) ui.cells[i] else 0
            val color = if (stone == 1) MarkOnBlack else MarkOnEmpty
            val shape = mark.shape
            if (shape != null) {
                drawMarkShape(shape, c, cell * 0.27f, color, cell * 0.09f)
            } else if (mark.label.isNotEmpty()) {
                if (stone == 0) drawCircle(Wood, cell * 0.42f, c)
                val textSize = cell * (if (mark.label.length > 1) 0.5f else 0.66f)
                drawCentered(paint, mark.label, c.x, c.y, textSize, color)
            }
        }
    }
}
