package com.example.ogsmini.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ogsmini.core.MarkShape
import com.example.ogsmini.core.Stone

// Кнопки и значки в стиле сайта OGS. Значки рисуются сами: библиотеки значков в проекте нет.

private val StoneBlack = Color(0xFF111111)
private val StoneWhite = Color(0xFFF7F7F2)
private val StoneWhiteEdge = Color(0xFF555555)
private val StoneBlackEdge = Color(0xFF6B6B6B)

enum class OgsButtonStyle { DEFAULT, PRIMARY }

/** Обычная кнопка сайта: серая, а главное действие (PRIMARY) — синяя. */
@Composable
fun OgsButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: OgsButtonStyle = OgsButtonStyle.DEFAULT,
    enabled: Boolean = true,
    bold: Boolean = false,
) {
    val c = LocalOgsColors.current
    val primary = style == OgsButtonStyle.PRIMARY
    Box(
        modifier = modifier
            .height(36.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(5.dp))
            .background(if (primary) c.primary else c.button)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (primary) c.onPrimary else c.fg,
            fontSize = 14.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

/** Кнопка панели инструментов; включённый инструмент (selected) выделен более тёмным фоном. */
@Composable
fun ToolButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val c = LocalOgsColors.current
    Box(
        modifier = modifier
            .size(width = 38.dp, height = 34.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .background(if (selected) c.shade2 else c.button)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/** Несколько кнопок инструментов, склеенных в одну плашку со скруглёнными краями. */
@Composable
fun ToolGroup(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.clip(RoundedCornerShape(5.dp)),
        horizontalArrangement = Arrangement.spacedBy(1.dp),
        content = content,
    )
}

/** Круглый камень: значок цвета игрока в плашке игрока и в подсказках. У чёрного тоже тонкая рамка: на тёмном фоне он иначе пропадает. */
@Composable
fun StoneDot(stone: Stone, diameter: Dp = 20.dp) {
    val white = stone == Stone.WHITE
    Canvas(Modifier.size(diameter)) {
        val r = diameter.toPx() / 2f
        val edge = diameter.toPx() * 0.07f
        drawCircle(if (white) StoneWhite else StoneBlack, r)
        drawCircle(if (white) StoneWhiteEdge else StoneBlackEdge, r - edge / 2f, style = Stroke(width = edge))
    }
}

enum class StoneTool { ALTERNATE, BLACK, WHITE }

/** Значок кнопок «камни по очереди / чёрные / белые»: половинка чёрная и половинка белая, либо целый камень. */
@Composable
fun StoneToolIcon(kind: StoneTool) {
    Canvas(Modifier.size(20.dp)) {
        val r = size.minDimension / 2f * 0.92f
        val c = center
        val topLeft = Offset(c.x - r, c.y - r)
        val box = Size(r * 2f, r * 2f)
        when (kind) {
            StoneTool.BLACK -> drawCircle(StoneBlack, r, c)
            StoneTool.WHITE -> {
                drawCircle(StoneWhite, r, c)
                drawCircle(StoneWhiteEdge, r, c, style = Stroke(width = r * 0.12f))
            }
            StoneTool.ALTERNATE -> {
                drawArc(StoneBlack, 90f, 180f, true, topLeft, box)
                drawArc(StoneWhite, 270f, 180f, true, topLeft, box)
                drawCircle(StoneWhiteEdge, r, c, style = Stroke(width = r * 0.12f))
            }
        }
    }
}

/** Фигура-пометка: общая для значков панели и для рисования на доске. [r] — «радиус» фигуры. */
internal fun DrawScope.drawMarkShape(shape: MarkShape, c: Offset, r: Float, color: Color, width: Float) {
    val style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    when (shape) {
        MarkShape.CIRCLE -> drawCircle(color, r, c, style = style)
        MarkShape.SQUARE -> drawRect(color, Offset(c.x - r, c.y - r), Size(r * 2f, r * 2f), style = style)
        MarkShape.TRIANGLE -> {
            val p = Path()
            p.moveTo(c.x, c.y - r * 1.05f)
            p.lineTo(c.x + r * 0.98f, c.y + r * 0.72f)
            p.lineTo(c.x - r * 0.98f, c.y + r * 0.72f)
            p.close()
            drawPath(p, color, style = style)
        }
        MarkShape.CROSS -> {
            drawLine(color, Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r), strokeWidth = width, cap = StrokeCap.Round)
            drawLine(color, Offset(c.x - r, c.y + r), Offset(c.x + r, c.y - r), strokeWidth = width, cap = StrokeCap.Round)
        }
    }
}

@Composable
fun MarkToolIcon(shape: MarkShape) {
    val color = LocalOgsColors.current.fg
    Canvas(Modifier.size(18.dp)) {
        drawMarkShape(shape, center, size.minDimension * 0.36f, color, size.minDimension * 0.1f)
    }
}

/** Значок «корзина» для удаления ветки. */
@Composable
fun TrashIcon() {
    val color = LocalOgsColors.current.fg
    Canvas(Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val sw = w * 0.1f
        drawLine(color, Offset(w * 0.12f, h * 0.26f), Offset(w * 0.88f, h * 0.26f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.38f, h * 0.1f), Offset(w * 0.62f, h * 0.1f), strokeWidth = sw, cap = StrokeCap.Round)
        val body = Path()
        body.moveTo(w * 0.22f, h * 0.34f)
        body.lineTo(w * 0.28f, h * 0.9f)
        body.lineTo(w * 0.72f, h * 0.9f)
        body.lineTo(w * 0.78f, h * 0.34f)
        drawPath(body, color, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawLine(color, Offset(w * 0.42f, h * 0.46f), Offset(w * 0.43f, h * 0.78f), strokeWidth = sw * 0.8f, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.58f, h * 0.46f), Offset(w * 0.57f, h * 0.78f), strokeWidth = sw * 0.8f, cap = StrokeCap.Round)
    }
}
