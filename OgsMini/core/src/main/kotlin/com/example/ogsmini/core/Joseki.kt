package com.example.ogsmini.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.URLEncoder
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

// Джосеки: данные Joseki Explorer с online-go.com и Josekipedia приводятся к одному виду.
// Все позиции хранятся в «каноническом» углу — правом верхнем (так их хранят оба источника):
// точка Q16 на доске 19×19 — это x = 15, y = 3.

/** Откуда берутся джосеки. */
enum class JosekiSource(val title: String) {
    OGS("OGS"),
    JOSEKIPEDIA("Josekipedia"),
}

/** Оценка хода в базе. Цвета те же, что у Joseki Explorer на online-go.com. */
enum class JosekiCategory(val title: String, val short: String, val argb: Long) {
    IDEAL("Идеальный ход", "Идеал", 0xFF008300L),
    GOOD("Хороший ход", "Хорошо", 0xFF436600L),
    MISTAKE("Ошибка", "Ошибка", 0xFFB3001EL),
    TRICK("Ловушка", "Ловушка", 0xFFFFFF00L),
    QUESTION("Под вопросом", "Вопрос", 0xFF00CCFFL),
    OTHER("Без оценки", "—", 0xFF8C8C8CL),
}

/** Следующий ход из позиции: точка (или пас = «тэнуки»), оценка и номер позиции в базе. */
data class JosekiChild(
    val id: String,
    val x: Int,
    val y: Int,
    val category: JosekiCategory,
    /** Цвет хода, если база его указывает (Josekipedia); иначе он следует из очерёдности. */
    val color: Stone? = null,
    /** Метка варианта в базе OGS («1»…«9»); рисуется на маркере. Пусто, если метки нет. */
    val label: String = "",
    /** Описание хода, если оно пришло вместе со списком (Josekipedia). */
    val description: String = "",
) {
    val isPass: Boolean get() = x < 0 || y < 0
}

/** Пометка на доске: буква или цифра на точке (в описании позиции на неё ссылаются). */
data class JosekiMark(val label: String, val x: Int, val y: Int)

/** Одна позиция базы: ход, которым в неё пришли, описание и возможные следующие ходы. */
data class JosekiNode(
    val source: JosekiSource,
    val id: String,
    val isRoot: Boolean,
    /** Точка хода, которым пришли сюда; (-1, -1) — пас. Для корня не используется. */
    val x: Int,
    val y: Int,
    val color: Stone?,
    val category: JosekiCategory,
    val label: String = "",
    /** Текст описания, уже очищенный от разметки. */
    val description: String = "",
    /** Теги OGS и пометки Josekipedia. */
    val notes: List<String> = emptyList(),
    val sources: List<String> = emptyList(),
    val marks: List<JosekiMark> = emptyList(),
    val children: List<JosekiChild> = emptyList(),
    /** false — заготовка из списка следующих ходов: подробности и ходы дальше ещё не загружены. */
    val loaded: Boolean = true,
) {
    val isPass: Boolean get() = !isRoot && (x < 0 || y < 0)
}

/** Позиция на доске после всех ходов пути: камни, номера ходов, чей ход. */
class JosekiPosition(
    /** 0 — пусто, 1 — чёрный, 2 — белый; индекс y * 19 + x. */
    val cells: IntArray,
    /** Номер хода у каждого стоящего камня (0 — нет). */
    val numbers: IntArray,
    val moveCount: Int,
    /** Индекс последнего поставленного камня, если он на доске; иначе -1 (ходов не было, пас, камень снят). */
    val lastIndex: Int,
    val toPlay: Stone,
)

/**
 * Путь от корня базы к текущей позиции. Неизменяемый: каждое действие даёт новый путь,
 * поэтому им удобно пользоваться как состоянием экрана.
 */
class JosekiPath private constructor(val nodes: List<JosekiNode>) {

    val current: JosekiNode get() = nodes.last()

    /** Сколько ходов сыграно (пасы считаются). */
    val depth: Int get() = nodes.size - 1

    val canBack: Boolean get() = nodes.size > 1

    fun push(node: JosekiNode): JosekiPath = JosekiPath(nodes + node)

    fun replaceCurrent(node: JosekiNode): JosekiPath = JosekiPath(nodes.dropLast(1) + node)

    fun back(): JosekiPath = if (nodes.size > 1) JosekiPath(nodes.dropLast(1)) else this

    fun reset(): JosekiPath = if (nodes.size > 1) JosekiPath(listOf(nodes.first())) else this

    /** Следующий ход из текущей позиции, стоящий в точке (x, y). */
    fun childAt(x: Int, y: Int): JosekiChild? = current.children.firstOrNull { !it.isPass && it.x == x && it.y == y }

    /** Цвет хода с номером [index] (1 — первый ход): его указывает база или он следует из очерёдности, чёрные ходят первыми. */
    fun colorAt(index: Int): Stone =
        nodes.getOrNull(index)?.color ?: if ((index - 1) % 2 == 0) Stone.BLACK else Stone.WHITE

    /** Чей сейчас ход. */
    fun toPlay(): Stone {
        val last = current
        if (nodes.size > 1) last.color?.let { return it.other }
        last.children.firstOrNull { it.color != null }?.color?.let { return it }
        return if (depth % 2 == 0) Stone.BLACK else Stone.WHITE
    }

    /** Ходы пути в виде подписей: «Q16», «R14», «пас». */
    fun moveTexts(): List<String> =
        nodes.drop(1).map { if (it.isPass) "пас" else Coord.label(it.x, it.y, Joseki.SIZE) }

    /** Воспроизводит ходы на пустой доске (с захватами). */
    fun position(): JosekiPosition {
        val n = Joseki.SIZE
        val board = GoBoard(n)
        val numbers = IntArray(n * n)
        var last = -1
        for (i in 1 until nodes.size) {
            val node = nodes[i]
            if (node.isPass) {
                board.pass()
                last = -1
            } else {
                val color = colorAt(i)
                board.play(node.x, node.y, color)
                val idx = node.y * n + node.x
                if (board.get(node.x, node.y) == color) {
                    numbers[idx] = i
                    last = idx
                } else {
                    last = -1
                }
            }
            for (k in numbers.indices) if (numbers[k] != 0 && board.at(k) == null) numbers[k] = 0
        }
        return JosekiPosition(board.snapshot(), numbers, depth, last, toPlay())
    }

    companion object {
        fun start(root: JosekiNode): JosekiPath = JosekiPath(listOf(root))
    }
}

/** Сколько линий доски показывать: угол с запасом, а если камни или варианты не помещаются — больше. */
object JosekiViewport {
    fun lines(position: JosekiPosition, node: JosekiNode, full: Boolean, atLeast: Int = Joseki.DEFAULT_LINES): Int {
        if (full) return Joseki.SIZE
        var minX = Joseki.SIZE
        var maxY = -1
        fun take(x: Int, y: Int) {
            if (x < 0 || y < 0) return
            if (x < minX) minX = x
            if (y > maxY) maxY = y
        }
        for (i in position.cells.indices) {
            if (position.cells[i] != 0) take(i % Joseki.SIZE, i / Joseki.SIZE)
        }
        for (c in node.children) take(c.x, c.y)
        for (m in node.marks) take(m.x, m.y)
        // нужные линии до самого дальнего камня и ещё одна свободная
        val need = if (maxY < 0) 0 else maxOf(Joseki.SIZE - minX, maxY + 1) + 1
        return minOf(Joseki.SIZE, maxOf(Joseki.DEFAULT_LINES, atLeast, need))
    }
}

object Joseki {
    const val SIZE = 19

    /** Столько линий угла видно по умолчанию: четверть доски (10) и запас. */
    const val DEFAULT_LINES = 13

    const val OGS_ROOT = "root"
    const val JOSEKIPEDIA_ROOT = "1"

    fun rootId(source: JosekiSource): String = when (source) {
        JosekiSource.OGS -> OGS_ROOT
        JosekiSource.JOSEKIPEDIA -> JOSEKIPEDIA_ROOT
    }

    /** Адрес, по которому источник отдаёт позицию в виде JSON. */
    fun nodeUrl(source: JosekiSource, id: String): String {
        val q = URLEncoder.encode(id, "UTF-8")
        return when (source) {
            JosekiSource.OGS -> "https://online-go.com/oje/position?id=$q&mode=0"
            JosekiSource.JOSEKIPEDIA -> "https://www.josekipedia.com/db/node.php?id=$q&pid=0"
        }
    }

    /** Страница позиции на сайте (у Josekipedia прямых ссылок нет — открывается главная). */
    fun pageUrl(source: JosekiSource, node: JosekiNode): String = when (source) {
        JosekiSource.OGS ->
            if (node.isRoot) "https://online-go.com/joseki" else "https://online-go.com/joseki/" + URLEncoder.encode(node.id, "UTF-8")
        JosekiSource.JOSEKIPEDIA -> "https://www.josekipedia.com/"
    }

    fun parse(source: JosekiSource, text: String): JosekiNode? {
        val el = Wire.parseJson(text) ?: return null
        return when (source) {
            JosekiSource.OGS -> parseOgs(el)
            JosekiSource.JOSEKIPEDIA -> parseJosekipedia(el)
        }
    }

    /** Заготовка позиции из строки списка следующих ходов: на экране сразу видна точка, а остальное догружается. */
    fun stub(source: JosekiSource, c: JosekiChild): JosekiNode = JosekiNode(
        source = source,
        id = c.id,
        isRoot = false,
        x = c.x,
        y = c.y,
        color = c.color,
        category = c.category,
        label = c.label,
        description = c.description,
        loaded = false,
    )

    // ------------------------------------------------------------------ OGS

    /** Ответ `GET /oje/position?id=…` — позиция и её следующие ходы. */
    fun parseOgs(el: JsonElement?): JosekiNode? {
        val o = el as? JsonObject ?: return null
        val id = o.str("node_id") ?: return null
        val placement = o.str("placement").orEmpty().trim()
        val isRoot = placement.equals("root", ignoreCase = true)
        var x = -1
        var y = -1
        if (!isRoot && !placement.equals("pass", ignoreCase = true)) {
            val p = Coord.parseLabel(placement, SIZE) ?: return null
            x = p.first
            y = p.second
        }

        val children = ArrayList<JosekiChild>()
        val next = o["next_moves"] as? JsonArray
        if (next != null) {
            for (item in next) {
                val c = item as? JsonObject ?: continue
                val cid = c.str("node_id") ?: continue
                val pl = c.str("placement").orEmpty().trim()
                val label = c.str("variation_label").orEmpty().trim().let { if (it == "_") "" else it }
                val category = ogsCategory(c.str("category"))
                if (pl.equals("pass", ignoreCase = true)) {
                    children.add(JosekiChild(cid, -1, -1, category, null, label))
                } else {
                    val p = Coord.parseLabel(pl, SIZE) ?: continue
                    children.add(JosekiChild(cid, p.first, p.second, category, null, label))
                }
            }
        }

        val notes = ArrayList<String>()
        val tags = o["tags"] as? JsonArray
        if (tags != null) {
            for (t in tags) {
                val d = (t as? JsonObject)?.str("description")?.trim()
                if (!d.isNullOrEmpty()) notes.add(d)
            }
        }

        val sources = ArrayList<String>()
        val src = o["joseki_source"] as? JsonObject
        if (src != null) {
            val d = src.str("description")?.trim().orEmpty()
            val u = src.str("url")?.trim().orEmpty()
            val line = if (d.isNotEmpty() && u.isNotEmpty()) "$d — $u" else d.ifEmpty { u }
            if (line.isNotEmpty()) sources.add(line)
        }

        return JosekiNode(
            source = JosekiSource.OGS,
            id = id,
            isRoot = isRoot,
            x = x,
            y = y,
            color = null,
            category = ogsCategory(o.str("category")),
            label = o.str("variation_label").orEmpty().trim().let { if (it == "_") "" else it },
            description = JosekiText.ogsMarkdown(o.str("description").orEmpty()),
            notes = notes,
            sources = sources,
            marks = ogsMarks(o["marks"]),
            children = children,
        )
    }

    private fun ogsCategory(s: String?): JosekiCategory = when (s?.trim()?.uppercase()) {
        "IDEAL" -> JosekiCategory.IDEAL
        "GOOD" -> JosekiCategory.GOOD
        "MISTAKE" -> JosekiCategory.MISTAKE
        "TRICK" -> JosekiCategory.TRICK
        "QUESTION" -> JosekiCategory.QUESTION
        else -> JosekiCategory.OTHER
    }

    /** `marks` приходит строкой с JSON-массивом `[{"label":"A","position":"Q16"}]` (или самим массивом, или null). */
    private fun ogsMarks(raw: JsonElement?): List<JosekiMark> {
        val arr: JsonArray? = when (raw) {
            null -> null
            is JsonArray -> raw
            is JsonNull -> null
            is JsonPrimitive -> Wire.parseJson(raw.content) as? JsonArray
            else -> null
        }
        if (arr == null) return emptyList()
        val out = ArrayList<JosekiMark>()
        for (item in arr) {
            val m = item as? JsonObject ?: continue
            val label = m.str("label")?.trim().orEmpty()
            val p = Coord.parseLabel(m.str("position").orEmpty(), SIZE) ?: continue
            if (label.isNotEmpty()) out.add(JosekiMark(label, p.first, p.second))
        }
        return out
    }

    // ------------------------------------------------------------------ Josekipedia

    private class RawMove(val color: Stone, val x: Int, val y: Int)

    /** Ход в записи SGF: ключ B или W, значение вроде "pd"; пусто или "tt" — пас. */
    private fun josekipediaMove(o: JsonObject): RawMove? {
        val b = o.str("B")
        val w = o.str("W")
        val color = when {
            b != null -> Stone.BLACK
            w != null -> Stone.WHITE
            else -> return null
        }
        val sgf = (b ?: w).orEmpty().trim()
        if (sgf.isEmpty() || sgf.equals("tt", ignoreCase = true)) return RawMove(color, -1, -1)
        val p = Coord.decode(sgf) ?: return null
        return if (p.first >= SIZE || p.second >= SIZE) null else RawMove(color, p.first, p.second)
    }

    private fun josekipediaCategory(o: JsonObject): JosekiCategory = when (o.int("_mtype")) {
        0 -> JosekiCategory.IDEAL
        1 -> JosekiCategory.GOOD
        2 -> JosekiCategory.MISTAKE
        3 -> JosekiCategory.TRICK
        4 -> JosekiCategory.QUESTION
        else -> JosekiCategory.OTHER
    }

    /** Ответ `GET /db/node.php?id=…&pid=0`. */
    fun parseJosekipedia(el: JsonElement?): JosekiNode? {
        val o = el as? JsonObject ?: return null
        val id = o.str("_id") ?: return null
        val move = josekipediaMove(o)
        val isRoot = move == null && id == JOSEKIPEDIA_ROOT
        if (move == null && !isRoot) return null

        val children = ArrayList<JosekiChild>()
        val list = o["_children"] as? JsonArray
        if (list != null) {
            for (item in list) {
                val c = item as? JsonObject ?: continue
                val cid = c.str("_id") ?: continue
                val m = josekipediaMove(c) ?: continue
                children.add(
                    JosekiChild(
                        id = cid,
                        x = m.x,
                        y = m.y,
                        category = josekipediaCategory(c),
                        color = m.color,
                        description = JosekiText.josekipediaComment(c.str("C").orEmpty()),
                    )
                )
            }
        }

        val notes = ArrayList<String>()
        val labels = o["_labels"] as? JsonArray
        if (labels != null) {
            for (l in labels) {
                val n = (l as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content?.toIntOrNull() ?: continue
                JosekiText.josekipediaLabel(n)?.let { notes.add(it) }
            }
        }

        val sources = ArrayList<String>()
        val srcs = o["_sources"] as? JsonArray
        if (srcs != null) {
            for (s in srcs) {
                val parts = (s as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.content.orEmpty() } ?: continue
                JosekiText.describeSource(parts)?.let { sources.add(it) }
            }
        }

        return JosekiNode(
            source = JosekiSource.JOSEKIPEDIA,
            id = id,
            isRoot = isRoot,
            x = move?.x ?: -1,
            y = move?.y ?: -1,
            color = move?.color,
            category = if (isRoot) JosekiCategory.IDEAL else josekipediaCategory(o),
            description = JosekiText.josekipediaComment(o.str("C").orEmpty()),
            notes = notes,
            sources = sources,
            children = children,
        )
    }
}

/** Очистка текстов баз: Markdown у OGS, HTML-сущности и ссылки в квадратных скобках у Josekipedia. */
object JosekiText {

    // ---------- Josekipedia ----------

    private val pathRef = Regex("\\[path:([a-zA-Z]*)\\]")
    private val srcRef = Regex("\\[src:([^\\]]*)\\]")
    private val pointRef = Regex("\\[([A-HJ-T](?:1[0-9]|[1-9]))\\]")

    /** Комментарий к ходу в Josekipedia: «[P17]» — точка, «[path:qd]» — ход по записи SGF, «[src:код]» — книга. */
    fun josekipediaComment(raw: String): String {
        var t = decodeEntities(fixMojibake(raw))
        t = t.replace("\r\n", "\n").replace('\r', '\n')
        t = pathRef.replace(t) { m -> "(ходы: " + pathText(m.groupValues[1]) + ")" }
        t = srcRef.replace(t) { m -> citation(m.groupValues[1]) }
        t = pointRef.replace(t) { m -> m.groupValues[1] }
        return tidy(t)
    }

    private fun pathText(sgf: String): String {
        val parts = ArrayList<String>()
        var i = 0
        while (i + 1 < sgf.length) {
            val p = Coord.decode(sgf, i)
            if (p != null) {
                if (sgf.regionMatches(i, "tt", 0, 2, ignoreCase = true)) {
                    parts.add("пас")
                } else if (p.first < Joseki.SIZE && p.second < Joseki.SIZE) {
                    parts.add(Coord.label(p.first, p.second, Joseki.SIZE))
                }
            }
            i += 2
        }
        return parts.joinToString(" → ")
    }

    /** «[src:dobj, стр. 5]» → «(Dictionary of Basic Joseki, стр. 5)»; неизвестные коды выбрасываются. */
    private fun citation(inner: String): String {
        val comma = inner.indexOf(',')
        val parts = if (comma > 0) listOf(inner.substring(0, comma), inner.substring(comma + 1)) else listOf(inner)
        val d = describeSource(parts) ?: return ""
        return "($d)"
    }

    /** Источник из поля `_sources`: [код книги, подробности] или [player…, заметка, имя игрока]. */
    fun describeSource(parts: List<String>): String? {
        if (parts.isEmpty()) return null
        val code = parts[0].trim()
        val detail = parts.getOrNull(1)?.trim().orEmpty()
        if (code.startsWith("player")) {
            val name = parts.getOrNull(2)?.trim().orEmpty()
            if (name.isEmpty()) return null
            return if (detail.isEmpty()) name else "$name — $detail"
        }
        val title = BOOKS[code] ?: return null
        return if (detail.isEmpty()) title else "$title — $detail"
    }

    /** Пометка Josekipedia (поле `_labels`) по номеру; незнакомые номера — null. */
    fun josekipediaLabel(id: Int): String? = LABELS[id]

    private val BOOKS = mapOf(
        "100tips" to "100 Tips for Amateur Players 1",
        "100tips2" to "100 Tips for Amateur Players 2",
        "dobj21" to "21st Century Dictionary of Basic Joseki",
        "21st" to "21st Century New Openings",
        "38bj" to "38 Basic Joseki",
        "ctp" to "A Compendium of Trick Plays",
        "aaj" to "All About Joseki",
        "afg" to "Appreciating Famous Games",
        "cosmic" to "Cosmic Go: A Guide to Four-Stone Handicap Games",
        "dobj" to "Dictionary of Basic Joseki",
        "eoj" to "Encyclopedia of Joseki",
        "ej" to "Essential Joseki",
        "jiot" to "Jungsuk in Our Time",
        "ksob" to "Korean Style of Baduk",
        "mgs" to "Making Good Shape",
        "mjf1" to "Modern Joseki and Fuseki, Volume 1",
        "mjf2" to "Modern Joseki and Fuseki, Volume 2",
        "nm" to "New Moves",
        "pacjm" to "Punishing and Correcting Joseki Mistakes",
        "ssj" to "Sekai no Shin Joseki",
        "shojiten" to "Shin Hayawakari Shojiten",
        "sps" to "Star Point Joseki",
        "tij" to "Tricks in Joseki",
    )

    private val LABELS = mapOf(
        1 to "Хорошо для белых.",
        2 to "Хорошо для чёрных.",
        3 to "У белых хорошее влияние.",
        4 to "У чёрных хорошее влияние.",
        5 to "Нужна выгодная лестница.",
        6 to "Этот ход требует выгодной лестницы.",
        7 to "Ведёт к ко.",
        8 to "Этот ход ведёт к ко.",
        9 to "Белые могут сыграть в другом месте (тэнуки).",
        10 to "Чёрные могут сыграть в другом месте (тэнуки).",
        11 to "Белые берут угол.",
        12 to "Чёрные берут угол.",
        13 to "Крепкий ход.",
        14 to "Старая форма.",
        15 to "Обязательный ход.",
        16 to "Жертва.",
        17 to "У белых толщина.",
        18 to "У чёрных толщина.",
        19 to "Тэсудзи.",
        20 to "Белые рушатся.",
        21 to "Чёрные рушатся.",
        22 to "Современная форма.",
        23 to "Позиция завершена.",
        24 to "У белых хорошая территория.",
        25 to "У чёрных хорошая территория.",
        26 to "Жизненно важная точка.",
        27 to "Простая позиция.",
        28 to "Сложная позиция.",
        29 to "Боевая форма.",
        30 to "Бой на бегу.",
        31 to "Пробный ход.",
        32 to "Хонтэ (надёжный ход).",
        33 to "Ведёт к сложным вариантам.",
        34 to "Этот ход ведёт к сложным вариантам.",
        35 to "Убивает.",
        36 to "Ход на сокращение.",
        37 to "Этот ход убивает.",
        38 to "Этот ход сокращает.",
        39 to "Забирает сэнте.",
        40 to "Перегиб.",
        41 to "Этот ход — перегиб.",
        42 to "Оставляет слабости.",
        43 to "Делает жизнь.",
        44 to "Опровергает ловушку.",
        45 to "Позиция равная.",
        46 to "Немного лучше для чёрных.",
        47 to "Немного лучше для белых.",
        48 to "Белые соединяются.",
        49 to "Чёрные соединяются.",
        50 to "Ко.",
        51 to "Чёрные зажаты.",
        52 to "Белые зажаты.",
        53 to "Вялый ход.",
        54 to "У чёрных плохая форма.",
        55 to "У белых плохая форма.",
    )

    // ---------- OGS ----------

    private val markRef = Regex("<([A-Z]):[A-Z][0-9]{1,2}>")
    private val positionRef = Regex("<position: *([0-9]+)>", RegexOption.IGNORE_CASE)
    private val image = Regex("!\\[[^\\]]*\\]\\([^)]*\\)")
    private val link = Regex("\\[([^\\]]*)\\]\\([^)]*\\)")
    private val lineBreak = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
    private val htmlTag = Regex("</?[A-Za-z][^>]*>")
    private val heading = Regex("^\\s{0,3}#{1,6}\\s*")
    private val bullet = Regex("^(\\s*)[-*+]\\s+")
    private val quote = Regex("^\\s{0,3}>\\s?")
    private val bold = Regex("\\*\\*(.+?)\\*\\*")
    private val boldUnderscore = Regex("__(.+?)__")
    private val italicStar = Regex("(?<![*\\w])\\*(?![*\\s])(.+?)(?<![*\\s])\\*(?![*\\w])")
    private val italicUnderscore = Regex("(?<![_\\w])_(?![_\\s])(.+?)(?<![_\\s])_(?![_\\w])")
    private val code = Regex("`([^`]*)`")

    /**
     * Описание позиции OGS (Markdown) → простой текст. `<A:Q16>` — ссылка на пометку A на доске, остаётся буква;
     * `<position: 123>` — ссылка на другую позицию. Заголовки, выделение и ссылки теряют разметку.
     */
    fun ogsMarkdown(md: String): String {
        var t = md.replace("\r\n", "\n").replace('\r', '\n')
        t = markRef.replace(t) { m -> m.groupValues[1] }
        t = positionRef.replace(t) { m -> "позиция " + m.groupValues[1] }
        t = image.replace(t, "")
        t = link.replace(t) { m -> m.groupValues[1] }
        t = lineBreak.replace(t, "\n")
        t = htmlTag.replace(t, "")
        val lines = t.split('\n').map { raw ->
            var line = heading.replace(raw, "")
            line = quote.replace(line, "")
            line = bullet.replace(line) { m -> m.groupValues[1] + "• " }
            line = bold.replace(line) { m -> m.groupValues[1] }
            line = boldUnderscore.replace(line) { m -> m.groupValues[1] }
            line = italicStar.replace(line) { m -> m.groupValues[1] }
            line = italicUnderscore.replace(line) { m -> m.groupValues[1] }
            code.replace(line) { m -> m.groupValues[1] }
        }
        return tidy(decodeEntities(lines.joinToString("\n")))
    }

    // ---------- общее ----------

    private val entity = Regex("&(#[xX][0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);")

    /** «&#39;», «&amp;», «&quot;» и подобные → символы. */
    fun decodeEntities(s: String): String {
        if (s.indexOf('&') < 0) return s
        return entity.replace(s) { m ->
            val body = m.groupValues[1]
            when {
                body.startsWith("#x") || body.startsWith("#X") -> codePointText(body.substring(2).toIntOrNull(16), m.value)
                body.startsWith("#") -> codePointText(body.substring(1).toIntOrNull(), m.value)
                else -> when (body.lowercase()) {
                    "amp" -> "&"
                    "lt" -> "<"
                    "gt" -> ">"
                    "quot" -> "\""
                    "apos" -> "'"
                    "nbsp" -> " "
                    else -> m.value
                }
            }
        }
    }

    private fun codePointText(cp: Int?, original: String): String =
        if (cp == null || cp < 1 || !Character.isValidCodePoint(cp)) original else String(Character.toChars(cp))

    private val mojibakeHint = Regex(
        "[ÂÃÅ][\\u0080-\\u00BF\\u0152\\u0153\\u0160\\u0161\\u0178\\u017D\\u017E\\u0192\\u02C6\\u02DC" +
            "\\u2013\\u2014\\u2018-\\u201E\\u2020-\\u2022\\u2026\\u2030\\u2039\\u203A\\u20AC\\u2122]|â€"
    )

    /** Чинит текст, в котором UTF-8 прочитали как Windows-1252 («â€™» вместо «’»); если не получается — возвращает как был. */
    fun fixMojibake(s: String): String {
        if (!mojibakeHint.containsMatchIn(s)) return s
        return try {
            val bytes = Charset.forName("windows-1252").newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .encode(CharBuffer.wrap(s))
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(bytes)
                .toString()
        } catch (e: CharacterCodingException) {
            s
        } catch (e: RuntimeException) {
            s
        }
    }

    /** Убирает пробелы в конце строк и лишние пустые строки. */
    fun tidy(s: String): String =
        s.split('\n').joinToString("\n") { it.trimEnd() }.replace(Regex("\n{3,}"), "\n\n").trim()
}
