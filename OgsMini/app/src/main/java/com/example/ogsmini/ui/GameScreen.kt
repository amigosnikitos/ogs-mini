package com.example.ogsmini.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ogsmini.AnalysisTool
import com.example.ogsmini.GameUi
import com.example.ogsmini.core.Stone

/** Всё, что экран партии вызывает для листания истории и анализа (варианты, пометки). */
class GameNav(
    val onFirst: () -> Unit,
    val onBack10: () -> Unit,
    val onPrev: () -> Unit,
    val onNext: () -> Unit,
    val onForward10: () -> Unit,
    val onLast: () -> Unit,
    val onSeek: (Int) -> Unit,
    val onAutoplay: () -> Unit,
    /** К текущей позиции партии; анализ выключается. */
    val onLive: () -> Unit,
    /** Включить анализ на показанной позиции. */
    val onAnalysis: () -> Unit,
    val onTool: (AnalysisTool) -> Unit,
    val onAnalysisPass: () -> Unit,
    val onDeleteBranch: () -> Unit,
    /** Перейти к ходу по номеру узла: со схемы дерева или из списка ходов. */
    val onNode: (Int) -> Unit,
    val onOpenTree: () -> Unit,
    val onCloseTree: () -> Unit,
)

/**
 * Экран партии в духе сайта OGS: плашка противника, доска, ваша плашка, под ними кнопки хода
 * (в анализе — панель инструментов и схема дерева). Внизу, поверх прокрутки, полоса листания ходов
 * и переключатель «Партия | Анализ».
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameScreen(
    ui: GameUi?,
    nav: GameNav,
    slider: Boolean,
    onBack: () -> Unit,
    onTap: (Int, Int) -> Unit,
    onConfirm: () -> Unit,
    onPass: () -> Unit,
    onResign: () -> Unit,
    onAccept: () -> Unit,
) {
    val c = LocalOgsColors.current
    var askResign by remember { mutableStateOf(false) }
    var askPass by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (ui != null && ui.title.isNotBlank()) ui.title else "Партия",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = { TextButton(onClick = onBack) { Text("← Назад") } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = c.navbar,
                    titleContentColor = c.fg,
                    navigationIconContentColor = c.fg,
                ),
            )
        },
    ) { padding ->
        if (ui == null) {
            Box(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator() }
        } else {
            Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
            ) {
                GameBody(
                    ui = ui,
                    nav = nav,
                    onTap = onTap,
                    onConfirm = onConfirm,
                    onAccept = onAccept,
                    onAskPass = { askPass = true },
                    onAskResign = { askResign = true },
                    modifier = Modifier.weight(1f),
                )
                if (ui.loaded) {
                    MoveStrip(ui, nav, slider)
                    ModeTabs(ui, nav)
                }
            }
        }
    }

    if (ui != null && ui.showTree) TreeDialog(ui, nav)

    if (askPass) {
        AlertDialog(
            onDismissRequest = { askPass = false },
            title = { Text("Сделать пас?") },
            confirmButton = {
                TextButton(onClick = {
                    askPass = false
                    onPass()
                }) { Text("Пас") }
            },
            dismissButton = { TextButton(onClick = { askPass = false }) { Text("Отмена") } },
        )
    }
    if (askResign) {
        AlertDialog(
            onDismissRequest = { askResign = false },
            title = { Text("Сдаться?") },
            text = { Text("Партия будет засчитана как проигранная.") },
            confirmButton = {
                TextButton(onClick = {
                    askResign = false
                    onResign()
                }) { Text("Сдаться") }
            },
            dismissButton = { TextButton(onClick = { askResign = false }) { Text("Отмена") } },
        )
    }
}

/** Прокручиваемая часть экрана: плашки игроков, доска и всё, что под ней. */
@Composable
private fun GameBody(
    ui: GameUi,
    nav: GameNav,
    onTap: (Int, Int) -> Unit,
    onConfirm: () -> Unit,
    onAccept: () -> Unit,
    onAskPass: () -> Unit,
    onAskResign: () -> Unit,
    modifier: Modifier,
) {
    val c = LocalOgsColors.current
    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        if (!ui.loaded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CircularProgressIndicator()
                Text(ui.status, color = c.dimmed)
            }
        } else {
            // Соперник сверху, вы снизу; наблюдатель смотрит со стороны чёрных
            val top = if (ui.myColor == Stone.WHITE) Stone.BLACK else Stone.WHITE
            PlayerBar(ui, top)
            // В анализе доска обведена рамкой: сразу видно, что это не настоящая позиция партии
            val frame = if (ui.analysis) Modifier.border(2.dp, c.info) else Modifier
            Box(modifier = Modifier.fillMaxWidth().then(frame)) {
                GoBoardView(ui, onTap, Modifier.fillMaxWidth())
            }
            PlayerBar(ui, top.other)

            val statusText = if (ui.analysis && ui.yourTurn) {
                "Сейчас ваш ход в партии — нажмите «Вернуться в партию»"
            } else {
                ui.status
            }
            Text(
                statusText,
                fontSize = 14.sp,
                fontWeight = if (ui.canMove) FontWeight.SemiBold else FontWeight.Normal,
                color = if (ui.canMove) c.fg else c.dimmed,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )

            if (ui.analysis) {
                AnalysisPanel(ui, nav)
            } else {
                if (!ui.live) HistoryBanner(ui, nav)
                PlayButtons(ui, onConfirm, onAccept, onAskPass, onAskResign)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Плашка игрока: камень, имя, ранг, число взятых камней и часы. У того, чей сейчас ход, она подсвечена. */
@Composable
private fun PlayerBar(ui: GameUi, stone: Stone) {
    val c = LocalOgsColors.current
    val black = stone == Stone.BLACK
    val name = if (black) ui.blackName else ui.whiteName
    val rank = if (black) ui.blackRank else ui.whiteRank
    val captures = if (black) ui.blackCaptures else ui.whiteCaptures
    val clock = if (black) ui.blackClock else ui.whiteClock
    val active = ui.phase == "play" && ui.toPlay == stone
    val highlight = if (c.dark) Color(0xFF2B3D57) else Color(0xFFD3E4FF)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (active) highlight else c.card)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StoneDot(stone, 22.dp)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (rank.isNotEmpty()) {
                    Text(" [$rank]", fontSize = 14.sp, color = c.dimmed, maxLines = 1)
                }
            }
            val mine = if (ui.myColor == stone) "вы · " else ""
            Text("${mine}взято $captures", fontSize = 12.sp, color = c.dimmed)
        }
        if (clock != null) {
            Text(
                clock,
                fontSize = 20.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
            )
        }
    }
}

/** Полоса над кнопками, когда показана прошлая позиция партии, а анализ недоступен. */
@Composable
private fun HistoryBanner(ui: GameUi, nav: GameNav) {
    val c = LocalOgsColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            "Просмотр истории: ход ${ui.viewMove} из ${ui.trunkLength}",
            fontSize = 13.sp,
            color = c.dimmed,
            modifier = Modifier.weight(1f),
        )
        OgsButton("К текущей", nav.onLive, style = OgsButtonStyle.PRIMARY, bold = true)
    }
}

/** Кнопки игрока под доской: «Пас · Подтвердить · Сдаться», а при подсчёте — «Принять». Зрителям и в оконченной партии их нет. */
@Composable
private fun PlayButtons(
    ui: GameUi,
    onConfirm: () -> Unit,
    onAccept: () -> Unit,
    onAskPass: () -> Unit,
    onAskResign: () -> Unit,
) {
    val removal = ui.phase == "stone removal"
    val show = ui.myColor != null && (ui.phase == "play" || removal)
    if (show) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (removal) {
                OgsButton(
                    "Принять",
                    onAccept,
                    Modifier.weight(1f),
                    style = OgsButtonStyle.PRIMARY,
                    enabled = ui.canRemove,
                    bold = true,
                )
            } else {
                OgsButton("Пас", onAskPass, Modifier.weight(1f), enabled = ui.canMove)
                OgsButton(
                    "Подтвердить",
                    onConfirm,
                    Modifier.weight(1.5f),
                    style = OgsButtonStyle.PRIMARY,
                    enabled = ui.canMove && ui.pending >= 0,
                    bold = true,
                )
                OgsButton("Сдаться", onAskResign, Modifier.weight(1f))
            }
        }
    }
}

// ---------------------------------------------------------------------- вкладки «Партия | Анализ»

@Composable
private fun ModeTabs(ui: GameUi, nav: GameNav) {
    val c = LocalOgsColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.shade5),
    ) {
        ModeTab("Партия", selected = !ui.analysis, enabled = true, onClick = nav.onLive, modifier = Modifier.weight(1f))
        ModeTab(
            "Анализ",
            selected = ui.analysis,
            enabled = ui.canAnalyze || ui.analysis,
            onClick = nav.onAnalysis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ModeTab(text: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val c = LocalOgsColors.current
    Box(
        modifier = modifier
            .height(44.dp)
            .alpha(if (enabled) 1f else 0.35f)
            .clickable(enabled = enabled && !selected, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) c.primary else c.dimmed,
        )
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(c.primary),
            )
        }
    }
}
