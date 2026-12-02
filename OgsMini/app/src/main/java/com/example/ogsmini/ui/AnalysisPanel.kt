package com.example.ogsmini.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ogsmini.AnalysisTool
import com.example.ogsmini.GameUi
import com.example.ogsmini.core.Coord
import com.example.ogsmini.core.MarkShape
import com.example.ogsmini.core.MoveKind
import com.example.ogsmini.core.NodeInfo
import com.example.ogsmini.core.Stone
import com.example.ogsmini.core.TreeMove

/** Название хода для списка: «D4», «Пас», «+ D4» (поставленный камень), «× D4» (убранный). */
internal fun moveText(m: TreeMove?, height: Int): String {
    if (m == null) return ""
    val where = Coord.label(m.x, m.y, height)
    return when (m.kind) {
        MoveKind.PLAY -> where
        MoveKind.SETUP -> "+ $where"
        MoveKind.ERASE -> "× $where"
    }
}

/**
 * Режим анализа, как на сайте: панель инструментов (камни, пас, удаление ветки, пометки),
 * схема дерева ходов и кнопка «Вернуться в партию». Всё это видно только вам, на сервер ничего не уходит.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalysisPanel(ui: GameUi, nav: GameNav) {
    val c = LocalOgsColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ToolGroup {
                ToolButton(
                    onClick = { nav.onTool(AnalysisTool.ALTERNATE) },
                    selected = ui.tool == AnalysisTool.ALTERNATE,
                ) { StoneToolIcon(StoneTool.ALTERNATE) }
                ToolButton(
                    onClick = { nav.onTool(AnalysisTool.BLACK) },
                    selected = ui.tool == AnalysisTool.BLACK,
                ) { StoneToolIcon(StoneTool.BLACK) }
                ToolButton(
                    onClick = { nav.onTool(AnalysisTool.WHITE) },
                    selected = ui.tool == AnalysisTool.WHITE,
                ) { StoneToolIcon(StoneTool.WHITE) }
                ToolButton(onClick = nav.onAnalysisPass, modifier = Modifier.width(54.dp)) {
                    Text("Пас", fontSize = 13.sp, color = c.fg)
                }
            }
            ToolGroup {
                ToolButton(onClick = nav.onDeleteBranch, enabled = ui.canDelete) { TrashIcon() }
            }
            ToolGroup {
                ToolButton(
                    onClick = { nav.onTool(AnalysisTool.LETTERS) },
                    selected = ui.tool == AnalysisTool.LETTERS,
                ) { Text("A", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = c.fg) }
                ToolButton(
                    onClick = { nav.onTool(AnalysisTool.NUMBERS) },
                    selected = ui.tool == AnalysisTool.NUMBERS,
                ) { Text("1", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = c.fg) }
                ToolButton(
                    onClick = { nav.onTool(AnalysisTool.TRIANGLE) },
                    selected = ui.tool == AnalysisTool.TRIANGLE,
                ) { MarkToolIcon(MarkShape.TRIANGLE) }
                ToolButton(
                    onClick = { nav.onTool(AnalysisTool.SQUARE) },
                    selected = ui.tool == AnalysisTool.SQUARE,
                ) { MarkToolIcon(MarkShape.SQUARE) }
                ToolButton(
                    onClick = { nav.onTool(AnalysisTool.CIRCLE) },
                    selected = ui.tool == AnalysisTool.CIRCLE,
                ) { MarkToolIcon(MarkShape.CIRCLE) }
                ToolButton(
                    onClick = { nav.onTool(AnalysisTool.CROSS) },
                    selected = ui.tool == AnalysisTool.CROSS,
                ) { MarkToolIcon(MarkShape.CROSS) }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StoneDot(ui.analysisColor, 16.dp)
            Text(
                if (ui.analysisColor == Stone.BLACK) "ходят чёрные" else "ходят белые",
                fontSize = 13.sp,
                color = c.dimmed,
                modifier = Modifier.weight(1f),
            )
            OgsButton("Вернуться в партию", nav.onLive, style = OgsButtonStyle.PRIMARY, bold = true)
        }

        val layout = ui.layout
        if (layout != null) MoveTreeView(layout, nav.onNode)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OgsButton("Список ходов", nav.onOpenTree)
            Text(
                "Варианты и пометки видны только вам, на сервер ничего не уходит.",
                fontSize = 12.sp,
                color = c.dimmed,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// ---------------------------------------------------------------------- окно со списком ходов

@Composable
internal fun TreeDialog(ui: GameUi, nav: GameNav) {
    val current = ui.outline.indexOfFirst { it.current }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (current - 4).coerceAtLeast(0))
    AlertDialog(
        onDismissRequest = nav.onCloseTree,
        title = { Text(if (ui.hasVariations) "Ходы и варианты" else "Ходы партии") },
        text = {
            if (ui.outline.isEmpty()) {
                Text("Ходов пока нет.")
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                ) {
                    items(ui.outline, key = { it.id }) { row ->
                        OutlineRow(row, ui.height) { nav.onNode(row.id) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = nav.onCloseTree) { Text("Закрыть") } },
    )
}

/** Строка списка ходов; варианты сдвинуты вправо, ход, на котором стоит показ, подсвечен. */
@Composable
private fun OutlineRow(row: NodeInfo, height: Int, onClick: () -> Unit) {
    val m = row.move
    val background = if (row.current) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    val textColor = when {
        row.current -> MaterialTheme.colorScheme.onSecondaryContainer
        row.trunk -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.tertiary
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
            .clickable(onClick = onClick)
            .padding(start = (8 + 16 * row.indent).dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (m != null) StoneDot(m.color, 12.dp)
        Spacer(Modifier.width(8.dp))
        Text(
            "${row.number}. ${moveText(m, height)}",
            color = textColor,
            fontWeight = if (row.current) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
