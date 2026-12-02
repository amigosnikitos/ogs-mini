package com.example.ogsmini.core

/**
 * Что делает узел дерева. PLAY — обычный ход (очередь переходит к сопернику, камни снимаются по правилам).
 * SETUP и ERASE — правка позиции в анализе, как инструменты «чёрные/белые камни» на сайте: камень просто
 * появляется или исчезает, очерёдность и захваты не затрагиваются.
 */
enum class MoveKind { PLAY, SETUP, ERASE }

/**
 * Узел дерева партии: чей камень и куда. Пас — координаты (-1, -1).
 * У ERASE [color] — цвет убранного камня.
 */
data class TreeMove(val color: Stone, val x: Int, val y: Int, val kind: MoveKind = MoveKind.PLAY) {
    val isEdit: Boolean get() = kind != MoveKind.PLAY
    val isPass: Boolean get() = kind == MoveKind.PLAY && (x < 0 || y < 0)
}

/** Очерёдность ходов — одно и то же правило для самой партии и для анализа. */
object TurnRules {
    /**
     * Кто ходит после хода игрока [mover], если до этого хода было сыграно [movesBefore] ходов.
     * Обычно очередь переходит к сопернику. Исключение — фора, которую чёрные расставляют сами
     * (`free_handicap_placement`): они делают подряд [handicap] ходов. Это то же правило, что в движке
     * официального клиента OGS.
     */
    fun next(mover: Stone, movesBefore: Int, handicap: Int, freeHandicap: Boolean): Stone {
        val handicapMovesLeft = if (freeHandicap) maxOf(0, handicap - movesBefore) else 0
        return if (handicapMovesLeft < 2) mover.other else mover
    }
}

/** Всё, что определяет начальную позицию и очерёдность. Если это изменилось, дерево строится заново. */
data class TreeSetup(
    val width: Int,
    val height: Int = width,
    val black: List<Pair<Int, Int>> = emptyList(),
    val white: List<Pair<Int, Int>> = emptyList(),
    val initialPlayer: Stone = Stone.BLACK,
    val handicap: Int = 0,
    val freeHandicap: Boolean = false,
)

/**
 * Узел дерева: позиция после хода [move]. Корень (move == null) — начальная позиция с форой.
 * Как и в дереве ходов сайта OGS, у узла основной линии есть [trunkNext] — следующий ход самой партии,
 * а все остальные продолжения — ветки-варианты.
 */
class MoveNode internal constructor(
    val id: Int,
    val parent: MoveNode?,
    val move: TreeMove?,
    /** Сколько ходов сыграно в этой позиции. */
    val number: Int,
    trunk: Boolean,
) {
    /** Узел лежит на основной линии (это ход, который был сыгран в партии). */
    var trunk: Boolean = trunk
        internal set
    var trunkNext: MoveNode? = null
        internal set
    internal val branches = ArrayList<MoveNode>()

    /** Сколько настоящих ходов (не правок позиции) сыграно до этой позиции включительно. */
    internal val plays: Int = (parent?.plays ?: 0) + (if (move != null && !move.isEdit) 1 else 0)

    /** Цвет линии ветки на схеме (0..6) или -1, пока схема этого узла не строилась. Раз выданный, он не меняется. */
    internal var lineColor: Int = -1

    /** Пометки на доске в этой позиции: индекс точки (y * ширина + x) → пометка. */
    internal val marks = LinkedHashMap<Int, Mark>()

    /** Какое продолжение выбрано последним: в него ведёт «вперёд», когда выбор не очевиден. */
    internal var hint: MoveNode? = null

    /** Все продолжения: сначала ход из самой партии (если он есть), затем варианты в порядке создания. */
    val children: List<MoveNode>
        get() {
            val t = trunkNext ?: return branches.toList()
            val out = ArrayList<MoveNode>(branches.size + 1)
            out.add(t)
            out.addAll(branches)
            return out
        }
}

/** Строка списка ходов или вариант продолжения — то, что нужно интерфейсу, без доступа к самим узлам. */
data class NodeInfo(
    val id: Int,
    val number: Int,
    val move: TreeMove?,
    val trunk: Boolean,
    /** Глубина вложенности вариантов: 0 — основная линия, 1 — вариант, 2 — вариант в варианте… */
    val indent: Int = 0,
    val current: Boolean = false,
)

enum class MarkShape { TRIANGLE, SQUARE, CIRCLE, CROSS }

/** Пометка на точке доски: фигура либо надпись (буква или число). */
data class Mark(val shape: MarkShape? = null, val label: String = "")

/**
 * Узел на схеме дерева. [x] — столбец (по номеру хода), [y] — строка: основная линия всегда в строке 0,
 * варианты ниже. [parent] — индекс родителя в [TreeLayout.nodes] (у корня -1).
 */
data class LayoutNode(
    val id: Int,
    val x: Int,
    val y: Int,
    val parent: Int,
    val number: Int,
    val move: TreeMove?,
    val trunk: Boolean,
    /** Цвет линии ветки, 0..6 — индекс в палитре интерфейса. */
    val lineColor: Int,
    /** Узел лежит на показанной линии; остальные на схеме рисуются бледнее. */
    val onPath: Boolean,
    val current: Boolean,
)

/** Схема дерева: узлы в порядке обхода (родитель раньше потомков), размеры в клетках. */
class TreeLayout(val nodes: List<LayoutNode>, val columns: Int, val rows: Int)

/**
 * Дерево ходов партии: основная линия (то, что сыграно на самом деле, её присылает сервер) и ветки-варианты,
 * которые пользователь строит у себя в режиме анализа. Варианты никуда не отправляются.
 *
 * Правила повторяют дерево ходов сайта OGS:
 *  * «вперёд» всегда идёт по основной линии, пока она есть; в варианте — в ветку, из которой вернулись, иначе в первую;
 *  * поставить в анализе камень туда, где продолжение уже есть, значит перейти в него, а не создавать копию;
 *  * когда сервер присылает ход, совпадающий с вариантом, вариант становится основной линией;
 *  * основную линию удалить нельзя, ветку — можно.
 *
 * Вне режима анализа курсор всегда на основной линии (это просто листание истории партии).
 */
class GameTree(val setup: TreeSetup) {

    private var nextId = 1

    val root = MoveNode(0, null, null, 0, true)

    /** Последний сыгранный ход основной линии (текущая позиция партии). */
    var trunkEnd: MoveNode = root
        private set

    /** Показанная позиция. */
    var cursor: MoveNode = root
        private set

    var analysis: Boolean = false
        private set

    /** Растёт при каждом изменении структуры дерева — для кэшей в интерфейсе. */
    var version: Int = 0
        private set

    val width: Int get() = setup.width
    val height: Int get() = setup.height

    /** Сколько ходов сыграно в партии. */
    val trunkLength: Int get() = trunkEnd.number

    /** Показана текущая позиция партии (не история и не анализ). */
    val live: Boolean get() = !analysis && cursor === trunkEnd

    // ------------------------------------------------------------------ основная линия

    /** Новый ход из партии. Если курсор стоял на последнем ходу (и не анализ), он идёт за партией. */
    fun appendTrunk(move: TreeMove) {
        val follow = !analysis && cursor === trunkEnd
        addTrunkNode(move)
        if (follow) cursor = trunkEnd
        version++
    }

    /**
     * Приводит основную линию к списку ходов [moves], который прислал сервер. Общее начало остаётся как есть
     * (вместе с вариантами), хвост заменяется. Так же обрабатывается повторная загрузка партии и отмена хода.
     */
    fun syncTrunk(moves: List<TreeMove>) {
        val follow = !analysis && cursor === trunkEnd
        val nodes = ArrayList<MoveNode>()
        var n: MoveNode? = root
        while (n != null) {
            nodes.add(n)
            n = n.trunkNext
        }
        var common = 0
        while (common < moves.size && common + 1 < nodes.size && nodes[common + 1].move == moves[common]) common++
        if (common == moves.size && common + 1 == nodes.size) return // уже совпадает

        val anchor = nodes[common]
        val cut = anchor.trunkNext
        val cursorCut = cut != null && isWithin(cursor, cut)
        anchor.trunkNext = null
        trunkEnd = anchor
        for (i in common until moves.size) addTrunkNode(moves[i])
        if (follow) cursor = trunkEnd else if (cursorCut) cursor = anchor
        version++
    }

    private fun addTrunkNode(move: TreeMove) {
        val end = trunkEnd
        val promoted = end.branches.indexOfFirst { it.move == move }
        val node = if (promoted >= 0) {
            // такой вариант уже был: он становится ходом партии, вместе со всем, что под ним
            end.branches.removeAt(promoted).also { it.trunk = true }
        } else {
            MoveNode(nextId++, end, move, end.number + 1, true)
        }
        end.trunkNext = node
        trunkEnd = node
    }

    private fun isWithin(node: MoveNode, subtreeRoot: MoveNode): Boolean {
        var n: MoveNode? = node
        while (n != null) {
            if (n === subtreeRoot) return true
            n = n.parent
        }
        return false
    }

    // ------------------------------------------------------------------ листание

    /** Куда ведёт «вперёд» из [node]. Вне анализа — только по основной линии. */
    private fun step(node: MoveNode): MoveNode? {
        node.trunkNext?.let { return it }
        if (!analysis) return null
        val h = node.hint
        if (h != null && node.branches.any { it === h }) return h
        return node.branches.firstOrNull()
    }

    /** Есть ход назад от показанной позиции. */
    val hasPrev: Boolean get() = cursor.parent != null

    /** Есть ход вперёд от показанной позиции (вне анализа — только по партии). */
    val hasNext: Boolean get() = step(cursor) != null

    fun first() {
        cursor = root
    }

    fun prev(): Boolean {
        val p = cursor.parent ?: return false
        p.hint = cursor
        cursor = p
        return true
    }

    fun next(): Boolean {
        val n = step(cursor) ?: return false
        cursor = n
        return true
    }

    /** Шаг на [n] ходов вперёд (отрицательное — назад), как кнопки «±10». Останавливается там, где идти некуда. */
    fun stepBy(n: Int) {
        if (n >= 0) repeat(n) { if (!next()) return } else repeat(-n) { if (!prev()) return }
    }

    /** В конец показанной линии: до последнего хода основной линии или до конца варианта. */
    fun last() {
        var n = cursor
        while (true) n = step(n) ?: break
        cursor = n
    }

    /** К текущей позиции партии; режим анализа выключается (построенные варианты остаются). */
    fun goLive() {
        analysis = false
        cursor = trunkEnd
    }

    /**
     * Выключить анализ, оставшись на месте. Если курсор стоял в варианте, он переходит на ближайший ход
     * партии, от которого вариант ответвлялся. Построенные варианты остаются в дереве.
     */
    fun exitAnalysis() {
        analysis = false
        var n = cursor
        while (!n.trunk) n = n.parent ?: break
        cursor = n
    }

    /** Показанная линия: от начала партии через курсор и дальше до конца. */
    fun line(): List<MoveNode> {
        val out = ArrayList<MoveNode>()
        var n: MoveNode? = cursor
        while (n != null) {
            out.add(n)
            n = n.parent
        }
        out.reverse()
        var m = step(cursor)
        while (m != null) {
            out.add(m)
            m = step(m)
        }
        return out
    }

    /** Сколько ходов в показанной линии. */
    fun lineLength(): Int = line().size - 1

    /** Перейти к ходу номер [index] показанной линии (для ползунка). */
    fun seek(index: Int) {
        val l = line()
        val target = l[index.coerceIn(0, l.lastIndex)]
        markPath(target)
        cursor = target
    }

    /** Перейти к узлу [node] (например, из списка ходов). Узел вне основной линии включает анализ. */
    fun jumpTo(node: MoveNode) {
        if (!node.trunk) analysis = true
        markPath(node)
        cursor = node
    }

    private fun markPath(node: MoveNode) {
        var c = node
        while (true) {
            val p = c.parent ?: break
            p.hint = c
            c = p
        }
    }

    /** Все продолжения показанной позиции. */
    fun siblings(): List<MoveNode> = cursor.parent?.children ?: listOf(cursor)

    /** Переключиться на соседний вариант того же хода (в рамках одного родителя). */
    fun moveSibling(delta: Int): Boolean {
        if (!analysis) return false
        val p = cursor.parent ?: return false
        val list = p.children
        val i = list.indexOfFirst { it === cursor }
        val j = i + delta
        if (i < 0 || j !in list.indices) return false
        p.hint = list[j]
        cursor = list[j]
        return true
    }

    fun find(id: Int): MoveNode? {
        val stack = ArrayList<MoveNode>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val n = stack.removeAt(stack.lastIndex)
            if (n.id == id) return n
            stack.addAll(n.children)
        }
        return null
    }

    // ------------------------------------------------------------------ анализ

    fun enterAnalysis() {
        analysis = true
    }

    /**
     * Поставить камень в режиме анализа. Если такое продолжение уже есть, просто переходит в него.
     * Возвращает результат проверки правил; не OK — ничего не изменилось.
     * Вне анализа ставить нельзя (OFF_BOARD).
     */
    fun play(x: Int, y: Int): PlayCheck {
        if (!analysis) return PlayCheck.OFF_BOARD
        val node = cursor
        val existing = node.children.firstOrNull {
            val m = it.move
            m != null && m.kind == MoveKind.PLAY && m.x == x && m.y == y
        }
        if (existing != null) {
            node.hint = existing
            cursor = existing
            return PlayCheck.OK
        }
        val color = colorToPlay(node)
        val check = boardAt(node).check(x, y, color)
        if (check != PlayCheck.OK) return check
        addBranch(node, TreeMove(color, x, y))
        return PlayCheck.OK
    }

    /** Пас в режиме анализа. */
    fun pass(): Boolean {
        if (!analysis) return false
        val node = cursor
        val existing = node.children.firstOrNull { it.move?.isPass == true }
        if (existing != null) {
            node.hint = existing
            cursor = existing
            return true
        }
        addBranch(node, TreeMove(colorToPlay(node), -1, -1))
        return true
    }

    private fun addBranch(parent: MoveNode, move: TreeMove) {
        val n = MoveNode(nextId++, parent, move, parent.number + 1, false)
        parent.branches.add(n)
        parent.hint = n
        cursor = n
        version++
    }

    /**
     * Инструмент «чёрные/белые камни» в анализе: ставит камень [color] без очерёдности и без снятия камней.
     * Если в точке уже стоит камень такого же цвета, он убирается. Камень другого цвета заменяется.
     * Как и обычный ход, это новая ветка; такая же правка, уже сделанная здесь, просто открывается.
     */
    fun editStone(x: Int, y: Int, color: Stone): Boolean {
        if (!analysis) return false
        val node = cursor
        val b = boardAt(node)
        if (!b.inside(x, y)) return false
        val move = TreeMove(color, x, y, if (b.get(x, y) == color) MoveKind.ERASE else MoveKind.SETUP)
        val existing = node.children.firstOrNull { it.move == move }
        if (existing != null) {
            node.hint = existing
            cursor = existing
            return true
        }
        addBranch(node, move)
        return true
    }

    // ------------------------------------------------------------------ пометки

    /** Пометки в позиции [node]: индекс точки (y * ширина + x) → пометка. Результат не изменять. */
    fun marks(node: MoveNode = cursor): Map<Int, Mark> = node.marks

    /** Фигура-пометка: повторное нажатие на ту же фигуру снимает её, другая пометка заменяется. */
    fun toggleShape(x: Int, y: Int, shape: MarkShape): Boolean {
        if (!analysis || x !in 0 until width || y !in 0 until height) return false
        val i = y * width + x
        val m = cursor.marks
        if (m[i]?.shape == shape) m.remove(i) else m[i] = Mark(shape = shape)
        return true
    }

    /**
     * Надпись: на пустой точке ставится следующая свободная буква (A, B, …) либо число (1, 2, …), а нажатие
     * на уже подписанную точку убирает надпись.
     */
    fun toggleLabel(x: Int, y: Int, numbers: Boolean): Boolean {
        if (!analysis || x !in 0 until width || y !in 0 until height) return false
        val i = y * width + x
        val m = cursor.marks
        if (m[i]?.label?.isNotEmpty() == true) {
            m.remove(i)
            return true
        }
        val used = m.values.mapNotNull { it.label.takeIf { s -> s.isNotEmpty() } }.toSet()
        var n = 0
        while (true) {
            val candidate = if (numbers) (n + 1).toString() else letterLabel(n)
            if (candidate !in used) {
                m[i] = Mark(label = candidate)
                return true
            }
            n++
        }
    }

    // A..Z, дальше AA, AB, … как столбцы таблицы
    private fun letterLabel(n: Int): String {
        var k = n
        val sb = StringBuilder()
        while (true) {
            sb.append('A' + k % 26)
            k = k / 26 - 1
            if (k < 0) break
        }
        return sb.reverse().toString()
    }

    val canDeleteBranch: Boolean get() = analysis && !cursor.trunk && cursor.parent != null

    /** Удалить ветку, на которой стоит курсор (вместе с продолжениями). Ходы партии не удаляются. */
    fun deleteBranch(): Boolean {
        if (!canDeleteBranch) return false
        val n = cursor
        val p = n.parent ?: return false
        p.branches.removeAll { it === n }
        if (p.hint === n) p.hint = null
        cursor = p
        version++
        return true
    }

    // ------------------------------------------------------------------ вопросы

    /** Чей ход в позиции [node]. Правки позиции (камни, поставленные инструментом) очередь не меняют. */
    fun colorToPlay(node: MoveNode = cursor): Stone {
        var n: MoveNode = node
        while (true) {
            val m = n.move
            if (m == null) return setup.initialPlayer
            if (!m.isEdit) return TurnRules.next(m.color, n.plays - 1, setup.handicap, setup.freeHandicap)
            n = n.parent ?: return setup.initialPlayer
        }
    }

    private var cacheId = -1
    private var cacheVersion = -1
    private var cacheBoard: GoBoard? = null

    /**
     * Доска в позиции [node]: начальные камни и все ходы от начала партии. Результат не изменять —
     * для последней запрошенной позиции он хранится в кэше.
     */
    fun boardAt(node: MoveNode = cursor): GoBoard {
        val cached = cacheBoard
        if (cached != null && node.id == cacheId && version == cacheVersion) return cached
        val b = GoBoard(setup.width, setup.height)
        for ((x, y) in setup.black) b.setStone(x, y, Stone.BLACK)
        for ((x, y) in setup.white) b.setStone(x, y, Stone.WHITE)
        val path = ArrayList<MoveNode>()
        var n: MoveNode? = node
        while (n != null && n.move != null) {
            path.add(n)
            n = n.parent
        }
        for (i in path.indices.reversed()) {
            val m = path[i].move ?: continue
            when (m.kind) {
                MoveKind.PLAY -> b.play(m.x, m.y, m.color)
                MoveKind.SETUP -> {
                    b.setStone(m.x, m.y, m.color)
                    b.pass() // правка позиции сбрасывает ко и отметку последнего хода
                }
                MoveKind.ERASE -> {
                    b.setStone(m.x, m.y, null)
                    b.pass()
                }
            }
        }
        cacheId = node.id
        cacheVersion = version
        cacheBoard = b
        return b
    }

    fun info(node: MoveNode, indent: Int = 0): NodeInfo =
        NodeInfo(node.id, node.number, node.move, node.trunk, indent, node === cursor)

    /** Варианты продолжения показанной позиции — только если их несколько. */
    fun branchChoices(): List<NodeInfo> {
        val c = cursor.children
        return if (analysis && c.size >= 2) c.map { info(it) } else emptyList()
    }

    /** Есть ли в дереве хотя бы один вариант (ветка вне основной линии). */
    fun hasVariations(): Boolean {
        val stack = ArrayList<MoveNode>()
        stack.add(root)
        while (stack.isNotEmpty()) {
            val n = stack.removeAt(stack.lastIndex)
            if (n.branches.isNotEmpty()) return true
            n.trunkNext?.let { stack.add(it) }
        }
        return false
    }

    /**
     * Список ходов с вариантами, как структура вложенности: основная линия с отступом 0; варианты идут сразу
     * после хода, от которого ответвились, с отступом больше, а основная линия продолжается после них.
     */
    fun outline(maxRows: Int = 5000): List<NodeInfo> {
        val rows = ArrayList<NodeInfo>()
        val stack = ArrayList<Pair<MoveNode, Int>>()
        pushChildren(root, 0, stack)
        while (stack.isNotEmpty() && rows.size < maxRows) {
            val (n, indent) = stack.removeAt(stack.lastIndex)
            rows.add(info(n, indent))
            pushChildren(n, indent, stack)
        }
        return rows
    }

    // Порядок обхода: сначала альтернативы (на уровень глубже), затем основное продолжение.
    // Стек работает с конца, поэтому кладём в обратном порядке.
    private fun pushChildren(n: MoveNode, indent: Int, stack: MutableList<Pair<MoveNode, Int>>) {
        val c = n.children
        if (c.isEmpty()) return
        stack.add(c[0] to indent)
        for (i in c.lastIndex downTo 1) stack.add(c[i] to indent + 1)
    }

    // ------------------------------------------------------------------ схема дерева

    private var layoutCache: TreeLayout? = null
    private var layoutKey: Triple<Int, Int, Boolean>? = null

    /**
     * Схема дерева, как диаграмма ходов на сайте OGS: основная линия — строка 0, столбец равен номеру хода,
     * варианты ниже. Раскладка по тем же правилам, что на сайте:
     *  * узлы ставятся с конца основной линии к началу, ветки — по порядку создания;
     *  * ветка занимает строку ниже всего, что в её столбце уже стоит;
     *  * у родителя ветки в этом столбце резервируются клетки для линии ветки, поэтому линии не пересекают чужие узлы;
     *  * цвет линии ветки хранится в узле и не меняется при перестройке.
     * Результат кэшируется до изменения дерева или курсора.
     */
    fun layout(): TreeLayout {
        val key = Triple(version, cursor.id, analysis)
        layoutCache?.let { if (key == layoutKey) return it }
        val built = TreeLayouter(this).build()
        layoutCache = built
        layoutKey = key
        return built
    }

    private class TreeLayouter(val tree: GameTree) {
        private val maxDepth = 2500
        private val bottom = ArrayList<Int>() // самая нижняя занятая строка в каждом столбце
        private val px = HashMap<Int, Int>()
        private val py = HashMap<Int, Int>()

        private fun bottomAt(x: Int): Int {
            while (bottom.size <= x) bottom.add(0)
            return bottom[x]
        }

        /** Раскладывает поддерево [node] с корнем в столбце [x]. Возвращает строку, в которую встал сам узел. */
        private fun place(node: MoveNode, x: Int, minYIn: Int, colorIn: Int, depth: Int): Int {
            var minY = maxOf(bottomAt(x) + 1, minYIn)
            if (depth < maxDepth) {
                node.trunkNext?.let { place(it, x + 1, 0, (node.number + 1) % COLORS, depth + 1) }
            }
            if (node.lineColor < 0) node.lineColor = colorIn
            if (depth < maxDepth) {
                var next = node.lineColor + node.number
                for ((i, branch) in node.branches.withIndex()) {
                    next %= COLORS
                    if (i > 0 && next == node.lineColor) next = (next + 2) % COLORS // соседние цвета не повторяются
                    val color: Int
                    if (i == 0) {
                        color = node.lineColor
                    } else {
                        color = next
                        next++
                    }
                    val row = place(branch, x + 1, minY, color, depth + 1)
                    if (i == 0) minY = maxOf(minY, row - 1)
                    next++
                }
            }
            val y = if (node.trunk) 0 else minY
            px[node.id] = x
            py[node.id] = y
            bottom[x] = maxOf(y, bottomAt(x))
            if (x > 0) bottom[x - 1] = maxOf(y - 1, bottomAt(x - 1))
            return y
        }

        fun build(): TreeLayout {
            place(tree.root, 0, 0, 0, 0)
            val onPath = HashSet<Int>()
            for (n in tree.line()) onPath.add(n.id)
            val nodes = ArrayList<LayoutNode>()
            val index = HashMap<Int, Int>()
            var maxX = 0
            var maxY = 0
            val stack = ArrayList<MoveNode>()
            stack.add(tree.root)
            while (stack.isNotEmpty()) {
                val n = stack.removeAt(stack.lastIndex)
                val x = px[n.id] ?: continue
                val y = py[n.id] ?: continue
                index[n.id] = nodes.size
                nodes.add(
                    LayoutNode(
                        id = n.id,
                        x = x,
                        y = y,
                        parent = n.parent?.let { index[it.id] } ?: -1,
                        number = n.number,
                        move = n.move,
                        trunk = n.trunk,
                        lineColor = n.lineColor.coerceAtLeast(0),
                        onPath = n.id in onPath,
                        current = n === tree.cursor,
                    ),
                )
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
                val c = n.children
                for (i in c.lastIndex downTo 0) stack.add(c[i])
            }
            return TreeLayout(nodes, maxX + 1, maxY + 1)
        }

        companion object {
            const val COLORS = 7
        }
    }

}
