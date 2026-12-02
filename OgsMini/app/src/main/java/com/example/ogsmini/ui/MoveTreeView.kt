package com.example.ogsmini.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.ogsmini.core.MoveKind
import com.example.ogsmini.core.Stone
import com.example.ogsmini.core.TreeLayout

private val TreeBackground = Color(0xFF888888)
private val CurrentCell = Color(0xFF6BAADA)
private val TrunkLine = Color(0xFF000000)
private val SetupRing = Color(0xFFC376FE)
private val NodeBlack = Color(0xFF1A1A1A)
private val NodeWhite = Color(0xFFF2F2F2)
private val NodeWhiteEdge = Color(0xFF444444)

/** Цвета линий веток: семь штук, как у схемы на сайте; номер хранится в узлах и не меняется. */
private val BranchColors = listOf(
    Color(0xFFE53935),
    Color(0xFF43A047),
    Color(0xFF1E88E5),
    Color(0xFFFDD835),
    Color(0xFF8E24AA),
    Color(0xFF00ACC1),
    Color(0xFFFB8C00),
)

/**
 * Схема дерева ходов, как на сайте: ходы слева направо, основная линия сверху, варианты под ней.
 * Нажатие на ход — переход к нему. Ходы не из показанной линии бледнее; текущий — на голубом фоне.
 * Прокручивается в обе стороны и сама показывает текущий ход.
 */
@Composable
fun MoveTreeView(layout: TreeLayout, onNode: (Int) -> Unit, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val cellPx = with(density) { 28.dp.toPx() }
    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val paint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
    }
    val contentW = maxOf((layout.columns * cellPx).toInt(), viewport.width)
    val contentH = maxOf((layout.rows * cellPx).toInt(), viewport.height)
    val current = layout.nodes.firstOrNull { it.current }

    // Текущий ход должен быть на виду, но схема не дёргается, пока он и так виден
    LaunchedEffect(current?.id, viewport.width, viewport.height, layout.columns, layout.rows) {
        val n = current
        if (n != null && viewport.width > 0 && viewport.height > 0) {
            val cx = ((n.x + 0.5f) * cellPx).toInt()
            val cy = ((n.y + 0.5f) * cellPx).toInt()
            val margin = (cellPx * 0.75f).toInt()
            if (cx < hScroll.value + margin || cx > hScroll.value + viewport.width - margin) {
                hScroll.animateScrollTo((cx - viewport.width / 2).coerceAtLeast(0))
            }
            if (cy < vScroll.value + margin || cy > vScroll.value + viewport.height - margin) {
                vScroll.animateScrollTo((cy - viewport.height / 2).coerceAtLeast(0))
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(160.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(TreeBackground)
            .onSizeChanged { viewport = it }
            .verticalScroll(vScroll)
            .horizontalScroll(hScroll),
    ) {
        Canvas(
            modifier = Modifier
                .size(
                    width = with(density) { contentW.toDp() },
                    height = with(density) { contentH.toDp() },
                )
                .pointerInput(layout) {
                    detectTapGestures { off ->
                        val col = (off.x / cellPx).toInt()
                        val row = (off.y / cellPx).toInt()
                        val hit = layout.nodes.firstOrNull { it.x == col && it.y == row }
                        if (hit != null) onNode(hit.id)
                    }
                },
        ) {
            val radius = cellPx * 11f / 28f
            val lineWidth = 1.5.dp.toPx()
            val ringWidth = 2.dp.toPx()

            if (current != null) {
                drawRect(CurrentCell, Offset(current.x * cellPx, current.y * cellPx), Size(cellPx, cellPx))
            }

            // Линии: от родителя к ребёнку плавной кривой, как на сайте
            for (n in layout.nodes) {
                if (n.parent < 0) continue
                val p = layout.nodes[n.parent]
                val path = Path()
                path.moveTo((p.x + 0.5f) * cellPx, (p.y + 0.5f) * cellPx)
                path.quadraticBezierTo(
                    (n.x + 0.5f) * cellPx - cellPx / 2f,
                    (n.y + 0.5f) * cellPx,
                    (n.x + 0.5f) * cellPx,
                    (n.y + 0.5f) * cellPx,
                )
                val color = if (n.trunk) TrunkLine else BranchColors[n.lineColor % BranchColors.size]
                drawPath(path, color, style = Stroke(width = lineWidth))
            }

            // Ходы. У корня (начальной позиции) кружка нет
            for (n in layout.nodes) {
                val m = n.move ?: continue
                val center = Offset((n.x + 0.5f) * cellPx, (n.y + 0.5f) * cellPx)
                val alpha = if (n.onPath) 1f else 0.4f
                val white = m.color == Stone.WHITE
                val erase = m.kind == MoveKind.ERASE
                val label = when {
                    erase -> "×"
                    m.isPass -> "П"
                    else -> n.number.toString()
                }
                if (!erase) {
                    drawCircle(if (white) NodeWhite else NodeBlack, radius, center, alpha)
                    if (white) drawCircle(NodeWhiteEdge, radius, center, alpha, Stroke(width = 1.dp.toPx()))
                }
                if (m.isEdit) drawCircle(SetupRing, radius, center, alpha, Stroke(width = ringWidth))
                val textColor = if (erase) NodeWhite else if (white) NodeBlack else NodeWhite
                paint.textSize = cellPx * when {
                    label.length <= 2 -> 0.42f
                    label.length == 3 -> 0.34f
                    else -> 0.28f
                }
                paint.color = textColor.copy(alpha = alpha).toArgb()
                val baseline = center.y - (paint.ascent() + paint.descent()) / 2f
                drawContext.canvas.nativeCanvas.drawText(label, center.x, baseline, paint)
            }
        }
    }
}
