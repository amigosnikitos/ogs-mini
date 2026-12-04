package com.example.ogsmini.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import com.example.ogsmini.core.Coord
import com.example.ogsmini.core.Joseki
import com.example.ogsmini.core.JosekiCategory
import com.example.ogsmini.core.JosekiNode
import com.example.ogsmini.core.JosekiPosition
import kotlin.math.roundToInt

private val JWood = Color(0xFFDCB35C)
private val JGrid = Color(0xFF3A2A10)
private val JBlack = Color(0xFF111111)
private val JWhite = Color(0xFFF7F7F2)
private val JWhiteEdge = Color(0xFF555555)
private val JMarkOnEmpty = Color(0xFF2B1D08)
private val JLastNumber = Color(0xFFFF5252)
private val JMarkerEdge = Color(0x66000000)
private val JDarkText = Color(0xFF1A1A1A)
private val JLightText = Color(0xFFFFFFFF)
private val JStar = intArrayOf(3, 9, 15)

private fun DrawScope.jCentered(paint: Paint, text: String, cx: Float, cy: Float, textSize: Float, color: Color) {
    paint.textSize = textSize
    paint.color = color.toArgb()
    val baseline = cy - (paint.ascent() + paint.descent()) / 2f
    drawContext.canvas.nativeCanvas.drawText(text, cx, baseline, paint)
}

/**
 * Угол доски для джосеки. Показан правый верхний угол: [lines] линий от верхнего и правого края
 * (13 — немного ближе, чем вся доска, но с запасом на варианты в четверть доски; 19 — вся доска).
 * Ходы из базы нарисованы цветными кружками по оценке хода, нажатие на кружок — сыграть этот ход.
 * Края доски (верх и право) с подписями, на «срезанных» краях линии просто уходят за границу.
 */
@Composable
fun JosekiBoardView(
    position: JosekiPosition,
    node: JosekiNode,
    lines: Int,
    showNumbers: Boolean,
    onTap: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val n = lines.coerceIn(2, Joseki.SIZE)
    val full = n >= Joseki.SIZE
    val x0 = Joseki.SIZE - n
    // Отступ от среза слева и снизу: у полной доски целая клетка (там подписи), у среза — полклетки, чтобы камень не обрезался
    val lead = if (full) 1f else 0.5f
    val total = n + lead
    val currentTap by rememberUpdatedState(onTap)
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
    }

    Canvas(
        modifier = modifier
            .aspectRatio(1f)
            .pointerInput(n) {
                detectTapGestures { offset ->
                    val cell = size.width / total
                    val bx = (offset.x / cell - lead).roundToInt() + x0
                    val by = (offset.y / cell - 1f).roundToInt()
                    if (bx in x0 until Joseki.SIZE && by in 0 until n) currentTap(bx, by)
                }
            }
    ) {
        val cell = size.width / total
        fun gx(bx: Int): Float = (lead + (bx - x0)) * cell
        fun gy(by: Int): Float = (1f + by) * cell
        fun at(bx: Int, by: Int): Offset = Offset(gx(bx), gy(by))

        drawRect(JWood)

        // Линии: верхний и правый край доски настоящие, левый и нижний у среза уходят за границу
        val last = Joseki.SIZE - 1
        val top = gy(0)
        val right = gx(last)
        val leftEnd = if (full) gx(0) else 0f
        val bottomEnd = if (full) gy(last) else size.height
        val thin = maxOf(1f, cell * 0.04f)
        val thick = thin * 2.2f
        for (bx in x0 until Joseki.SIZE) {
            val edge = bx == last || (full && bx == 0)
            drawLine(JGrid, Offset(gx(bx), top), Offset(gx(bx), bottomEnd), strokeWidth = if (edge) thick else thin)
        }
        for (by in 0 until n) {
            val edge = by == 0 || (full && by == last)
            drawLine(JGrid, Offset(leftEnd, gy(by)), Offset(right, gy(by)), strokeWidth = if (edge) thick else thin)
        }
        for (sx in JStar) {
            for (sy in JStar) {
                if (sx >= x0 && sy < n) drawCircle(JGrid, cell * 0.09f, at(sx, sy))
            }
        }

        // Подписи: буквы сверху, числа справа (строки считаются снизу); у полной доски ещё слева и снизу
        val coordColor = JGrid.copy(alpha = 0.75f)
        val coordSize = cell * 0.42f
        for (bx in x0 until Joseki.SIZE) {
            val label = Coord.columnLabel(bx)
            jCentered(paint, label, gx(bx), cell * 0.5f, coordSize, coordColor)
            if (full) jCentered(paint, label, gx(bx), size.height - cell * 0.5f, coordSize, coordColor)
        }
        for (by in 0 until n) {
            val label = (Joseki.SIZE - by).toString()
            jCentered(paint, label, size.width - cell * 0.5f, gy(by), coordSize, coordColor)
            if (full) jCentered(paint, label, cell * 0.5f, gy(by), coordSize, coordColor)
        }

        // Камни, номера ходов и последний ход
        val radius = cell * 0.47f
        val cells = position.cells
        for (i in cells.indices) {
            val v = cells[i]
            if (v == 0) continue
            val bx = i % Joseki.SIZE
            val by = i / Joseki.SIZE
            if (bx < x0 || by >= n) continue
            val c = at(bx, by)
            drawCircle(if (v == 2) JWhite else JBlack, radius, c)
            if (v == 2) drawCircle(JWhiteEdge, radius, c, style = Stroke(width = radius * 0.08f))
            val number = position.numbers[i]
            if (showNumbers && number > 0) {
                val color = if (i == position.lastIndex) JLastNumber else if (v == 2) JBlack else JWhite
                jCentered(paint, number.toString(), c.x, c.y, cell * (if (number >= 10) 0.40f else 0.50f), color)
            }
        }
        val li = position.lastIndex
        if (!showNumbers && li in cells.indices && cells[li] != 0) {
            val bx = li % Joseki.SIZE
            val by = li / Joseki.SIZE
            if (bx >= x0 && by < n) {
                drawCircle(
                    if (cells[li] == 2) JBlack else JWhite,
                    cell * 0.2f,
                    at(bx, by),
                    style = Stroke(width = cell * 0.08f),
                )
            }
        }

        // Пометки A, B… из описания позиции (OGS)
        for (m in node.marks) {
            if (m.x < x0 || m.y >= n) continue
            val c = at(m.x, m.y)
            val stone = cells[m.y * Joseki.SIZE + m.x]
            if (stone == 0) drawCircle(JWood, cell * 0.42f, c)
            val color = if (stone == 1) JWhite else JMarkOnEmpty
            jCentered(paint, m.label, c.x, c.y, cell * (if (m.label.length > 1) 0.5f else 0.66f), color)
        }

        // Ходы из базы: кружок цвета оценки (метка варианта OGS — цифрой внутри)
        for (ch in node.children) {
            if (ch.isPass || ch.x < x0 || ch.y >= n) continue
            if (cells[ch.y * Joseki.SIZE + ch.x] != 0) continue
            val c = at(ch.x, ch.y)
            drawCircle(Color(ch.category.argb), cell * 0.40f, c, alpha = 0.95f)
            drawCircle(JMarkerEdge, cell * 0.40f, c, style = Stroke(width = cell * 0.05f))
            if (ch.label.isNotEmpty()) {
                val dark = ch.category == JosekiCategory.TRICK || ch.category == JosekiCategory.QUESTION
                jCentered(paint, ch.label, c.x, c.y, cell * 0.5f, if (dark) JDarkText else JLightText)
            }
        }
    }
}
