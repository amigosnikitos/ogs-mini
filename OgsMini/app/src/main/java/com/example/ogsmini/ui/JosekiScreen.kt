package com.example.ogsmini.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ogsmini.JosekiUi
import com.example.ogsmini.core.Joseki
import com.example.ogsmini.core.JosekiCategory
import com.example.ogsmini.core.JosekiChild
import com.example.ogsmini.core.JosekiPath
import com.example.ogsmini.core.JosekiPosition
import com.example.ogsmini.core.JosekiSource
import com.example.ogsmini.core.Stone

/** Всё, что экран джосеки вызывает у приложения. */
class JosekiNav(
    val onMenu: () -> Unit,
    val onSource: (JosekiSource) -> Unit,
    /** Нажатие на точку доски (если там есть ход из базы, он будет сыгран). */
    val onTap: (Int, Int) -> Unit,
    /** Сыграть ход из базы без точки на доске — пас («тэнуки»). */
    val onChild: (JosekiChild) -> Unit,
    /** Ход назад. */
    val onBack: () -> Unit,
    val onReset: () -> Unit,
    val onRetry: () -> Unit,
    val onToggleNumbers: () -> Unit,
    val onToggleFull: () -> Unit,
    val onOpenSite: (String) -> Unit,
)

private val LEGEND = listOf(
    JosekiCategory.IDEAL,
    JosekiCategory.GOOD,
    JosekiCategory.MISTAKE,
    JosekiCategory.TRICK,
    JosekiCategory.QUESTION,
)

/**
 * Джосеки: угол доски, на котором следующие ходы из базы отмечены цветными кружками, как в Joseki Explorer
 * на online-go.com. Источник — OGS или Josekipedia. Доска и кнопки закреплены сверху, описание прокручивается.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JosekiScreen(state: JosekiUi, nav: JosekiNav) {
    val c = LocalOgsColors.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Джосеки", maxLines = 1, style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { MenuButton(nav.onMenu) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = c.navbar,
                    titleContentColor = c.fg,
                    navigationIconContentColor = c.fg,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize(),
        ) {
            SourceTabs(state.source, nav.onSource)
            val path = state.path
            val position = state.position
            if (path == null || position == null) {
                StartPane(state, nav)
            } else {
                JosekiBody(state, path, position, nav)
            }
        }
    }
}

/** Пока нет корня базы: загрузка или ошибка с кнопкой «Повторить». */
@Composable
private fun StartPane(state: JosekiUi, nav: JosekiNav) {
    val c = LocalOgsColors.current
    val error = state.error
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(12.dp))
            OgsButton("Повторить", nav.onRetry, style = OgsButtonStyle.PRIMARY)
        } else {
            CircularProgressIndicator()
            Spacer(Modifier.height(12.dp))
            Text("Загружаю позиции…", color = c.dimmed)
        }
    }
}

@Composable
private fun JosekiBody(state: JosekiUi, path: JosekiPath, position: JosekiPosition, nav: JosekiNav) {
    val node = path.current
    // На низких экранах доска уже, чтобы под ней осталось место для описания
    val maxBoard = (LocalConfiguration.current.screenHeightDp * 0.5f).dp
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            JosekiBoardView(
                position = position,
                node = node,
                lines = state.lines,
                showNumbers = state.showNumbers,
                onTap = nav.onTap,
                modifier = Modifier
                    .widthIn(max = maxBoard)
                    .fillMaxWidth(),
            )
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
        ) {
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OgsButton("В начало", nav.onReset, modifier = Modifier.weight(1f), enabled = path.canBack)
            OgsButton("Назад", nav.onBack, modifier = Modifier.weight(1f), enabled = path.canBack)
        }
        Legend()

        val scroll = rememberScrollState()
        // Новая позиция — описание снова с начала
        LaunchedEffect(node.id, path.depth) { scroll.scrollTo(0) }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Info(state, path, position, nav)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Info(state: JosekiUi, path: JosekiPath, position: JosekiPosition, nav: JosekiNav) {
    val c = LocalOgsColors.current
    val node = path.current

    val error = state.error
    if (error != null) {
        ErrorBox(error)
        OgsButton("Повторить", nav.onRetry, style = OgsButtonStyle.PRIMARY)
    }

    // Чей ход и сколько вариантов в базе
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StoneDot(position.toPlay)
        val who = if (position.toPlay == Stone.BLACK) "Ход чёрных" else "Ход белых"
        val count = when {
            !node.loaded -> ""
            node.children.isEmpty() -> " · дальше ходов в базе нет"
            else -> " · ходов в базе: ${node.children.size}"
        }
        Text(who + count, color = c.fg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }

    // Пройденные ходы
    if (path.depth > 0) {
        Text(
            path.moveTexts().withIndex().joinToString("  ") { (i, t) -> "${i + 1}.$t" },
            color = c.dimmed,
            fontSize = 13.sp,
        )
    } else {
        Text(
            "Нажмите на цветной кружок на доске, чтобы сыграть этот ход.",
            color = c.dimmed,
            fontSize = 13.sp,
        )
    }

    // Оценка хода, которым пришли в позицию
    if (!node.isRoot) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CategoryDot(node.category, 14.dp)
            Text(node.category.title, color = c.fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }

    // Пас («тэнуки») на доске не нарисуешь — отдельная кнопка
    val passes = node.children.filter { it.isPass }
    if (passes.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (p in passes) PassChip(p) { nav.onChild(p) }
        }
    }

    if (node.description.isNotBlank()) {
        Text(node.description, color = c.fg, fontSize = 14.sp, lineHeight = 20.sp)
    } else if (node.loaded && !node.isRoot) {
        Text("Описания у этой позиции нет.", color = c.dimmed, fontSize = 13.sp)
    }

    if (node.notes.isNotEmpty()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (t in node.notes) NoteChip(t)
        }
    }

    if (node.sources.isNotEmpty()) {
        SectionTitle("Источники")
        for (s in node.sources) Text(s, color = c.fg, fontSize = 13.sp)
    }

    // Настройки вида
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ToggleChip("Номера ходов", state.showNumbers, nav.onToggleNumbers)
        ToggleChip("Вся доска", state.fullBoard, nav.onToggleFull)
    }

    val site = if (state.source == JosekiSource.OGS) "Joseki Explorer на online-go.com" else "Josekipedia (josekipedia.com)"
    Text(
        "Данные: $site. Описания на английском, как на сайтах.",
        color = c.dimmed,
        fontSize = 12.sp,
    )
    TextButton(onClick = { nav.onOpenSite(Joseki.pageUrl(state.source, node)) }) { Text("Открыть на сайте") }
}

@Composable
private fun CategoryDot(category: JosekiCategory, diameter: Dp) {
    Box(
        Modifier
            .size(diameter)
            .background(Color(category.argb), CircleShape)
            .border(1.dp, Color(0x33000000), CircleShape)
    )
}

@Composable
private fun PassChip(child: JosekiChild, onClick: () -> Unit) {
    val c = LocalOgsColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(c.button)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CategoryDot(child.category, 12.dp)
        Text("Пас (тэнуки)", color = c.fg, fontSize = 14.sp)
    }
}

@Composable
private fun NoteChip(text: String) {
    val c = LocalOgsColors.current
    Text(
        text,
        color = c.fg,
        fontSize = 12.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(c.shade4)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

/** Какой цвет что значит; те же пять, что у ходов на доске. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    val c = LocalOgsColors.current
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (cat in LEGEND) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                CategoryDot(cat, 10.dp)
                Text(cat.short, fontSize = 12.sp, color = c.dimmed)
            }
        }
    }
}

/** Выбор базы: OGS или Josekipedia (у каждой свой путь, при возвращении он на месте). */
@Composable
private fun SourceTabs(selected: JosekiSource, onSelect: (JosekiSource) -> Unit) {
    val c = LocalOgsColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(c.shade5),
    ) {
        for (s in JosekiSource.values()) {
            SourceTab(s.title, s == selected, { onSelect(s) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SourceTab(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val c = LocalOgsColors.current
    Box(
        modifier = modifier
            .height(44.dp)
            .clickable(enabled = !selected, onClick = onClick),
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
