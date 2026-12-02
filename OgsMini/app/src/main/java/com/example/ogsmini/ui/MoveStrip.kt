package com.example.ogsmini.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ogsmini.GameUi
import kotlin.math.roundToInt

private enum class StripIcon { FAST_BACK, BACK, STEP_BACK, PLAY, PAUSE, STEP_FWD, FWD, FAST_FWD }

private fun DrawScope.triangle(x: Float, width: Float, right: Boolean, color: Color) {
    val h = size.height
    val p = Path()
    if (right) {
        p.moveTo(x, 0f)
        p.lineTo(x + width, h / 2f)
        p.lineTo(x, h)
    } else {
        p.moveTo(x + width, 0f)
        p.lineTo(x, h / 2f)
        p.lineTo(x + width, h)
    }
    p.close()
    drawPath(p, color)
}

private fun DrawScope.bar(x: Float, width: Float, color: Color) {
    drawRect(color, Offset(x, 0f), Size(width, size.height))
}

private fun DrawScope.drawStripIcon(icon: StripIcon, color: Color) {
    val w = size.width
    when (icon) {
        StripIcon.PLAY -> triangle(w * 0.15f, w * 0.72f, true, color)
        StripIcon.PAUSE -> {
            bar(w * 0.16f, w * 0.26f, color)
            bar(w * 0.58f, w * 0.26f, color)
        }
        StripIcon.STEP_FWD -> {
            triangle(w * 0.02f, w * 0.68f, true, color)
            bar(w * 0.78f, w * 0.16f, color)
        }
        StripIcon.STEP_BACK -> {
            bar(w * 0.06f, w * 0.16f, color)
            triangle(w * 0.30f, w * 0.68f, false, color)
        }
        StripIcon.FWD -> {
            triangle(w * 0.0f, w * 0.48f, true, color)
            triangle(w * 0.5f, w * 0.48f, true, color)
        }
        StripIcon.BACK -> {
            triangle(w * 0.02f, w * 0.48f, false, color)
            triangle(w * 0.52f, w * 0.48f, false, color)
        }
        StripIcon.FAST_FWD -> {
            triangle(w * 0.0f, w * 0.4f, true, color)
            triangle(w * 0.4f, w * 0.4f, true, color)
            bar(w * 0.84f, w * 0.14f, color)
        }
        StripIcon.FAST_BACK -> {
            bar(w * 0.02f, w * 0.14f, color)
            triangle(w * 0.2f, w * 0.4f, false, color)
            triangle(w * 0.6f, w * 0.4f, false, color)
        }
    }
}

@Composable
private fun StripButton(icon: StripIcon, enabled: Boolean, onClick: () -> Unit) {
    val color = LocalOgsColors.current.fg
    Box(
        modifier = Modifier
            .size(width = 38.dp, height = 40.dp)
            .alpha(if (enabled) 0.75f else 0.25f)
            .clip(RoundedCornerShape(4.dp))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(17.dp)) { drawStripIcon(icon, color) }
    }
}

/**
 * Полоса под доской, как на сайте: «в начало, −10, назад, автоход, вперёд, +10, в конец» и номер хода.
 * В режиме ползунка вместо кнопок «в начало/−10/+10/в конец» — ползунок по ходам.
 */
@Composable
fun MoveStrip(ui: GameUi, nav: GameNav, slider: Boolean) {
    val c = LocalOgsColors.current
    Column(Modifier.fillMaxWidth().background(c.shade4)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.shade3))
        if (slider) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StripButton(StripIcon.STEP_BACK, ui.canPrev, nav.onPrev)
                StripButton(
                    if (ui.autoplaying) StripIcon.PAUSE else StripIcon.PLAY,
                    ui.canNext || ui.autoplaying,
                    nav.onAutoplay,
                )
                MoveSlider(ui, nav.onSeek, Modifier.weight(1f))
                Text(
                    ui.viewMove.toString(),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = 28.dp),
                )
                StripButton(StripIcon.STEP_FWD, ui.canNext, nav.onNext)
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                StripButton(StripIcon.FAST_BACK, ui.canPrev, nav.onFirst)
                StripButton(StripIcon.BACK, ui.canPrev, nav.onBack10)
                StripButton(StripIcon.STEP_BACK, ui.canPrev, nav.onPrev)
                StripButton(
                    if (ui.autoplaying) StripIcon.PAUSE else StripIcon.PLAY,
                    ui.canNext || ui.autoplaying,
                    nav.onAutoplay,
                )
                StripButton(StripIcon.STEP_FWD, ui.canNext, nav.onNext)
                StripButton(StripIcon.FWD, ui.canNext, nav.onForward10)
                StripButton(StripIcon.FAST_FWD, ui.canNext, nav.onLast)
                Text(
                    "Ход ${ui.viewMove}",
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 6.dp),
                    maxLines = 1,
                )
            }
        }
    }
}

/** Ползунок по ходам. Пока палец на нём, показывает его положение, а не позицию из модели — движение получается плавным. */
@Composable
private fun MoveSlider(ui: GameUi, onSeek: (Int) -> Unit, modifier: Modifier) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val max = ui.lineLength.coerceAtLeast(1).toFloat()
    Slider(
        value = (drag ?: ui.viewMove.toFloat()).coerceIn(0f, max),
        onValueChange = { v ->
            drag = v
            val target = v.roundToInt()
            if (target != ui.viewMove) onSeek(target)
        },
        onValueChangeFinished = { drag = null },
        valueRange = 0f..max,
        enabled = ui.lineLength > 0 && !ui.inVariation,
        modifier = modifier,
    )
}
