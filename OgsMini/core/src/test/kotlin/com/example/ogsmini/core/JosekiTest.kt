package com.example.ogsmini.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JosekiTest {

    // Форма ответа OGS Joseki Explorer: поля node_id, placement, category, variation_label, description, marks (строка), tags,
    // joseki_source, next_moves
    private val ogsRoot = """
        {"node_id":"15081","placement":"root","play":".root","category":"IDEAL","variation_label":"_",
         "description":"The empty board.\n\nChoose a **first move**.","marks":null,"tags":[],"joseki_source":null,
         "next_moves":[
           {"placement":"Q16","category":"IDEAL","variation_label":"1","node_id":"15082"},
           {"placement":"R14","category":"GOOD","variation_label":"2","node_id":"15083"},
           {"placement":"pass","category":"MISTAKE","variation_label":"_","node_id":"15084"},
           {"placement":"Z99","category":"GOOD","variation_label":"_","node_id":"15085"},
           {"placement":"D4","category":"WEIRD","variation_label":"_","node_id":"15086"}
         ],"child_count":5,"see_also":[],"parent":null,"contributor":1,"comment_count":0,"db_locked_down":false}
    """.trimIndent()

    private val ogsPosition = """
        {"node_id":"15090","placement":"R14","play":".root.Q16.R14","category":"GOOD","variation_label":"3",
         "description":"White **approaches**. See <A:R15> and <position: 123>.\n\n* first\n* second",
         "marks":"[{\"label\":\"A\",\"position\":\"R15\"},{\"label\":\"B\",\"position\":\"??\"}]",
         "tags":[{"id":1,"description":"Kosumi Tsuke","group":0,"seq":1},{"id":2,"description":"","group":0,"seq":2}],
         "joseki_source":{"url":"https://example.org/x","description":"A book","id":7},
         "next_moves":[]}
    """.trimIndent()

    // Начало настоящего корня Josekipedia (id 1), урезанное до трёх ходов
    private val jpRoot = """
        {"_id":1,"_mtype":0,"_contins":"-","_lock":2000,"_metalock":0,"_labels":[29,999],"_sources":[["cosmic",""],["nope",""]],
         "C":"","_lang":"en","_alllangs":["en","ru"],"_talkCount":"550","_votes":[[0,122,66]],
         "_children":[
          {"_id":39,"B":"qd","_mtype":0,"_contins":219484,"_lock":1000,"_metalock":0,
           "C":"Komoku\n\nBalances territory and influence.\n\nPrepares the enclosure at [P17].\n\nThis move is known as &#39;Komoku&#39; in Japanese."},
          {"_id":40,"B":"pd","_mtype":0,"_sources":[["100tips",""]],"C":"Star point\n\nIt is called &#39;Hoshi&#39; in Japanese."},
          {"_id":101,"B":"pc","_mtype":4,"C":"This hand has a symmetry point [R16], please delete this move\n\nSee this instead:\n\n[path:qd]"}
         ],
         "_ghosts":[{"loc":"kj","mtype":1,"id":"2489"}]}
    """.trimIndent()

    private val jpNode = """
        {"_id":10,"W":"oc","_mtype":1,"C":"","_children":[
          {"_id":11,"B":"tt","_mtype":3},
          {"_id":12,"B":"","_mtype":2},
          {"_id":13,"B":"qc","_mtype":0},
          {"_id":14,"_mtype":0},
          {"_id":15,"B":"zz","_mtype":0}
        ]}
    """.trimIndent()

    private fun root(source: JosekiSource = JosekiSource.OGS) =
        JosekiNode(source, Joseki.rootId(source), true, -1, -1, null, JosekiCategory.IDEAL)

    private fun move(i: Int, x: Int, y: Int, color: Stone? = null, source: JosekiSource = JosekiSource.OGS) =
        JosekiNode(source, "n$i", false, x, y, color, JosekiCategory.GOOD)

    // ---------------------------------------------------------------- OGS

    @Test fun ogsRootIsParsed() {
        val n = Joseki.parseOgs(Wire.parseJson(ogsRoot))!!
        assertEquals("15081", n.id)
        assertTrue(n.isRoot)
        assertEquals("The empty board.\n\nChoose a first move.", n.description)
        // Z99 не точка доски и отбрасывается; неизвестная оценка — «без оценки»
        assertEquals(listOf("15082", "15083", "15084", "15086"), n.children.map { it.id })
        val q16 = n.children[0]
        assertEquals(15, q16.x)
        assertEquals(3, q16.y)
        assertEquals(JosekiCategory.IDEAL, q16.category)
        assertEquals("1", q16.label)
        assertEquals(JosekiCategory.GOOD, n.children[1].category)
        val pass = n.children[2]
        assertTrue(pass.isPass)
        assertEquals(JosekiCategory.MISTAKE, pass.category)
        assertEquals("", pass.label)
        assertEquals(JosekiCategory.OTHER, n.children[3].category)
        assertTrue(n.loaded)
    }

    @Test fun ogsPositionWithMarksTagsAndSource() {
        val n = Joseki.parseOgs(Wire.parseJson(ogsPosition))!!
        assertFalse(n.isRoot)
        assertEquals(16, n.x)
        assertEquals(5, n.y)
        assertEquals(JosekiCategory.GOOD, n.category)
        assertEquals("3", n.label)
        assertEquals(listOf(JosekiMark("A", 16, 4)), n.marks) // «??» пропущена
        assertEquals(listOf("Kosumi Tsuke"), n.notes)
        assertEquals(listOf("A book — https://example.org/x"), n.sources)
        assertEquals("White approaches. See A and позиция 123.\n\n• first\n• second", n.description)
        assertTrue(n.children.isEmpty())
    }

    @Test fun ogsGarbageIsRejected() {
        assertNull(Joseki.parseOgs(null))
        assertNull(Joseki.parseOgs(Wire.parseJson("[1,2]")))
        assertNull(Joseki.parseOgs(Wire.parseJson("""{"placement":"Q16"}""")))
        assertNull(Joseki.parseOgs(Wire.parseJson("""{"node_id":"1","placement":"ZZ"}""")))
        assertNull(Joseki.parse(JosekiSource.OGS, "не json"))
    }

    @Test fun ogsPassNodeAndNumericId() {
        val n = Joseki.parseOgs(Wire.parseJson("""{"node_id":77,"placement":"pass","category":"Good","next_moves":null,"marks":[]}"""))!!
        assertEquals("77", n.id)
        assertTrue(n.isPass)
        assertEquals(JosekiCategory.GOOD, n.category)
        assertTrue(n.children.isEmpty())
    }

    // ---------------------------------------------------------------- Josekipedia

    @Test fun josekipediaRootIsParsed() {
        val n = Joseki.parseJosekipedia(Wire.parseJson(jpRoot))!!
        assertEquals("1", n.id)
        assertTrue(n.isRoot)
        assertNull(n.color)
        assertEquals(listOf("Боевая форма."), n.notes) // номер 999 неизвестен
        assertEquals(listOf("Cosmic Go: A Guide to Four-Stone Handicap Games"), n.sources)
        assertEquals(3, n.children.size)
        val komoku = n.children[0]
        assertEquals("39", komoku.id)
        assertEquals(16, komoku.x)
        assertEquals(3, komoku.y)
        assertEquals(Stone.BLACK, komoku.color)
        assertEquals(JosekiCategory.IDEAL, komoku.category)
        assertEquals(
            "Komoku\n\nBalances territory and influence.\n\nPrepares the enclosure at P17.\n\nThis move is known as 'Komoku' in Japanese.",
            komoku.description,
        )
        assertEquals(15, n.children[1].x)
        assertEquals(JosekiCategory.QUESTION, n.children[2].category)
        assertTrue(n.children[2].description.contains("(ходы: R16)"))
        assertTrue(n.children[2].description.contains("symmetry point R16"))
    }

    @Test fun josekipediaPassesAndBrokenChildren() {
        val n = Joseki.parseJosekipedia(Wire.parseJson(jpNode))!!
        assertFalse(n.isRoot)
        assertEquals(Stone.WHITE, n.color)
        assertEquals(14, n.x)
        assertEquals(2, n.y)
        assertEquals(JosekiCategory.GOOD, n.category)
        // у 14 нет цвета хода, у 15 непонятная точка — оба пропущены; "tt" и пустая строка — пасы
        assertEquals(listOf("11", "12", "13"), n.children.map { it.id })
        assertTrue(n.children[0].isPass)
        assertEquals(JosekiCategory.TRICK, n.children[0].category)
        assertTrue(n.children[1].isPass)
        assertEquals(JosekiCategory.MISTAKE, n.children[1].category)
        assertFalse(n.children[2].isPass)
        assertEquals(Stone.BLACK, n.children[2].color)
        // конец линии: узел без _children
        val leaf = Joseki.parseJosekipedia(Wire.parseJson("""{"_id":99,"B":"pd","_mtype":0}"""))!!
        assertTrue(leaf.children.isEmpty())
    }

    @Test fun josekipediaGarbageIsRejected() {
        assertNull(Joseki.parseJosekipedia(null))
        assertNull(Joseki.parseJosekipedia(Wire.parseJson("""{"_id":7,"_mtype":0}""")))
        assertNull(Joseki.parseJosekipedia(Wire.parseJson("""{"B":"pd"}""")))
        assertNull(Joseki.parse(JosekiSource.JOSEKIPEDIA, "<html>oops</html>"))
        assertNotNull(Joseki.parse(JosekiSource.JOSEKIPEDIA, jpRoot))
        assertNotNull(Joseki.parse(JosekiSource.OGS, ogsRoot))
    }

    @Test fun josekipediaPlayerSourceAndLabels() {
        assertEquals("Takemiya — game 3", JosekiText.describeSource(listOf("player123", "game 3", "Takemiya")))
        assertNull(JosekiText.describeSource(listOf("player5", "", "")))
        assertEquals("Dictionary of Basic Joseki — p. 4", JosekiText.describeSource(listOf("dobj", "p. 4")))
        assertNull(JosekiText.describeSource(emptyList()))
        for (id in 1..55) assertNotNull("метка $id", JosekiText.josekipediaLabel(id))
        assertNull(JosekiText.josekipediaLabel(0))
        assertNull(JosekiText.josekipediaLabel(56))
    }

    // ---------------------------------------------------------------- тексты

    @Test fun commentEntitiesMojibakeAndReferences() {
        assertEquals("It’s a trick & fun", JosekiText.josekipediaComment("Itâ€™s a trick &amp; fun"))
        assertEquals("café", JosekiText.josekipediaComment("cafÃ©"))
        assertEquals("Привет", JosekiText.josekipediaComment("Привет")) // настоящий текст не трогаем
        assertEquals("a \"b\" c < d", JosekiText.josekipediaComment("a &#34;b&quot; c &lt; d"))
        assertEquals("(Dictionary of Basic Joseki — p. 5) text", JosekiText.josekipediaComment("[src:dobj, p. 5] text"))
        assertEquals("text", JosekiText.josekipediaComment("[src:unknown] text"))
        assertEquals("play at Q16 or T19", JosekiText.josekipediaComment("play at [Q16] or [T19]"))
        assertEquals("[Z5] stays", JosekiText.josekipediaComment("[Z5] stays"))
        assertEquals("(ходы: R16 → Q17 → пас)", JosekiText.josekipediaComment("[path:qdpctt]"))
        assertEquals("one\n\ntwo", JosekiText.josekipediaComment("one  \r\n\r\n\r\n\r\ntwo  \n"))
        assertEquals("&unknown; &#xZZ;", JosekiText.decodeEntities("&unknown; &#xZZ;"))
        assertEquals("A", JosekiText.decodeEntities("&#x41;"))
    }

    @Test fun markdownIsReducedToPlainText() {
        val md = "# Title\n\n**Bold** and *it* and _it2_ with snake_case_word, [link](http://x.y) and `code`.\n\n- a\n- b\n\n\n\nEnd"
        assertEquals(
            "Title\n\nBold and it and it2 with snake_case_word, link and code.\n\n• a\n• b\n\nEnd",
            JosekiText.ogsMarkdown(md),
        )
        assertEquals("pic text", JosekiText.ogsMarkdown("![alt](http://x/i.png)pic text"))
        assertEquals("one\ntwo", JosekiText.ogsMarkdown("one<br>two"))
        assertEquals("quote", JosekiText.ogsMarkdown("> quote"))
        assertEquals("2 * 3 * 4", JosekiText.ogsMarkdown("2 * 3 * 4"))
        assertEquals("", JosekiText.ogsMarkdown(""))
    }

    // ---------------------------------------------------------------- координаты

    @Test fun boardLabelsRoundTrip() {
        for (x in 0 until 19) for (y in 0 until 19) {
            assertEquals(Pair(x, y), Coord.parseLabel(Coord.label(x, y, 19), 19))
        }
        assertEquals(Pair(15, 3), Coord.parseLabel("Q16", 19))
        assertEquals(Pair(15, 3), Coord.parseLabel(" q16 ", 19))
        assertEquals(Pair(0, 18), Coord.parseLabel("A1", 19))
        assertEquals(Pair(18, 0), Coord.parseLabel("T19", 19))
        for (bad in listOf("I5", "A0", "A20", "pass", "", "Q", "5Q", "U3")) assertNull(bad, Coord.parseLabel(bad, 19))
        // тот же угол в записи SGF: Q16 — «pd»
        assertEquals(Pair(15, 3), Coord.decode("pd"))
    }

    // ---------------------------------------------------------------- путь и позиция

    @Test fun pathPushBackReset() {
        val r = JosekiPath.start(root())
        assertFalse(r.canBack)
        assertEquals(0, r.depth)
        assertTrue(r.back() === r)
        assertTrue(r.reset() === r)
        val p = r.push(move(1, 15, 3)).push(move(2, 16, 5))
        assertEquals(2, p.depth)
        assertTrue(p.canBack)
        assertEquals("n2", p.current.id)
        assertEquals("n1", p.back().current.id)
        assertEquals(0, p.reset().depth)
        assertEquals("n3", p.replaceCurrent(move(3, 16, 5)).current.id)
        assertEquals(2, p.replaceCurrent(move(3, 16, 5)).depth)
        assertEquals(listOf("Q16", "R14"), p.moveTexts())
    }

    @Test fun childAtFindsNextMoveByPoint() {
        val node = JosekiNode(
            JosekiSource.OGS, "root", true, -1, -1, null, JosekiCategory.IDEAL,
            children = listOf(
                JosekiChild("a", 15, 3, JosekiCategory.IDEAL),
                JosekiChild("b", -1, -1, JosekiCategory.GOOD),
            ),
        )
        val p = JosekiPath.start(node)
        assertEquals("a", p.childAt(15, 3)?.id)
        assertNull(p.childAt(16, 3))
        assertNull(p.childAt(-1, -1)) // пас точкой не выбирается
    }

    @Test fun replayCapturesAndNumbers() {
        // чёрные S19, белые T19 (угол), чёрные T18: угловой белый камень снят
        val p = JosekiPath.start(root()).push(move(1, 17, 0)).push(move(2, 18, 0)).push(move(3, 18, 1))
        val pos = p.position()
        assertEquals(1, pos.cells[0 * 19 + 17])
        assertEquals(0, pos.cells[0 * 19 + 18])
        assertEquals(1, pos.cells[1 * 19 + 18])
        assertEquals(1, pos.numbers[17])
        assertEquals(0, pos.numbers[18])
        assertEquals(3, pos.numbers[19 + 18])
        assertEquals(19 + 18, pos.lastIndex)
        assertEquals(3, pos.moveCount)
        assertEquals(Stone.WHITE, pos.toPlay)
        assertEquals(listOf("S19", "T19", "T18"), p.moveTexts())
    }

    @Test fun passesCountAsMovesForTurnOrder() {
        val pass = JosekiNode(JosekiSource.OGS, "p", false, -1, -1, null, JosekiCategory.GOOD)
        val p = JosekiPath.start(root()).push(move(1, 15, 3)).push(pass).push(move(3, 14, 2))
        val pos = p.position()
        assertEquals(1, pos.cells[3 * 19 + 15])
        assertEquals(1, pos.cells[2 * 19 + 14]) // после паса белых снова ходят чёрные
        assertEquals(Stone.WHITE, pos.toPlay)
        assertEquals(3, pos.moveCount)
        assertEquals(listOf("Q16", "пас", "P17"), p.moveTexts())
        // после пасов последний ход не отмечается
        val after = p.push(pass).position()
        assertEquals(-1, after.lastIndex)
        assertEquals(Stone.BLACK, after.toPlay)
    }

    @Test fun josekipediaUsesColorsFromTheData() {
        val source = JosekiSource.JOSEKIPEDIA
        val rootWithKids = JosekiNode(
            source, "1", true, -1, -1, null, JosekiCategory.IDEAL,
            children = listOf(JosekiChild("39", 16, 3, JosekiCategory.IDEAL, Stone.BLACK)),
        )
        assertEquals(Stone.BLACK, JosekiPath.start(rootWithKids).toPlay())
        // первым ходит белый (например, после форы): цвет берётся у детей
        val whiteFirst = rootWithKids.copy(children = listOf(JosekiChild("x", 16, 3, JosekiCategory.GOOD, Stone.WHITE)))
        assertEquals(Stone.WHITE, JosekiPath.start(whiteFirst).toPlay())
        val p = JosekiPath.start(root(source))
            .push(move(1, 15, 3, Stone.WHITE, source))
            .push(move(2, 14, 2, Stone.BLACK, source))
        val pos = p.position()
        assertEquals(2, pos.cells[3 * 19 + 15])
        assertEquals(1, pos.cells[2 * 19 + 14])
        assertEquals(Stone.WHITE, pos.toPlay)
        assertEquals(Stone.WHITE, p.colorAt(1))
    }

    @Test fun emptyPositionIsBlackToMove() {
        val pos = JosekiPath.start(root()).position()
        assertEquals(Stone.BLACK, pos.toPlay)
        assertEquals(0, pos.moveCount)
        assertEquals(-1, pos.lastIndex)
        assertTrue(pos.cells.all { it == 0 })
    }

    // ---------------------------------------------------------------- масштаб угла

    @Test fun viewportStartsAtThirteenLinesAndGrowsWhenNeeded() {
        val r = JosekiPath.start(root())
        assertEquals(13, JosekiViewport.lines(r.position(), r.current, full = false))
        assertEquals(19, JosekiViewport.lines(r.position(), r.current, full = true))

        // камень на 12-й линии от края помещается в 13
        val near = r.push(move(1, 8, 3))
        assertEquals(13, JosekiViewport.lines(near.position(), near.current, false))
        // дальше — окно растёт и оставляет одну свободную линию
        val far = r.push(move(1, 5, 3))
        assertEquals(15, JosekiViewport.lines(far.position(), far.current, false))
        val low = r.push(move(1, 15, 13))
        assertEquals(15, JosekiViewport.lines(low.position(), low.current, false))
        val corner = r.push(move(1, 0, 18))
        assertEquals(19, JosekiViewport.lines(corner.position(), corner.current, false))
        // сохранённый размер не уменьшается
        assertEquals(16, JosekiViewport.lines(r.position(), r.current, false, atLeast = 16))
    }

    @Test fun viewportCountsNextMovesAndMarks() {
        val withChild = JosekiNode(
            JosekiSource.OGS, "root", true, -1, -1, null, JosekiCategory.IDEAL,
            children = listOf(JosekiChild("a", 15, 3, JosekiCategory.IDEAL), JosekiChild("b", 4, 4, JosekiCategory.GOOD)),
        )
        val p = JosekiPath.start(withChild)
        assertEquals(16, JosekiViewport.lines(p.position(), p.current, false))
        val withMark = withChild.copy(children = emptyList(), marks = listOf(JosekiMark("A", 15, 14)))
        val q = JosekiPath.start(withMark)
        assertEquals(16, JosekiViewport.lines(q.position(), q.current, false))
    }

    // ---------------------------------------------------------------- адреса и заготовки

    @Test fun urlsAndStubs() {
        assertEquals("https://online-go.com/oje/position?id=root&mode=0", Joseki.nodeUrl(JosekiSource.OGS, "root"))
        assertEquals("https://www.josekipedia.com/db/node.php?id=39&pid=0", Joseki.nodeUrl(JosekiSource.JOSEKIPEDIA, "39"))
        assertEquals("https://online-go.com/oje/position?id=a%26b&mode=0", Joseki.nodeUrl(JosekiSource.OGS, "a&b"))
        assertEquals("root", Joseki.rootId(JosekiSource.OGS))
        assertEquals("1", Joseki.rootId(JosekiSource.JOSEKIPEDIA))
        val n = Joseki.parseOgs(Wire.parseJson(ogsPosition))!!
        assertEquals("https://online-go.com/joseki/15090", Joseki.pageUrl(JosekiSource.OGS, n))
        assertEquals("https://online-go.com/joseki", Joseki.pageUrl(JosekiSource.OGS, root()))

        val child = JosekiChild("15082", 15, 3, JosekiCategory.IDEAL, null, "1", "text")
        val s = Joseki.stub(JosekiSource.OGS, child)
        assertFalse(s.loaded)
        assertEquals("15082", s.id)
        assertEquals(15, s.x)
        assertEquals(3, s.y)
        assertEquals("1", s.label)
        assertEquals("text", s.description)
        assertTrue(s.children.isEmpty())
        assertTrue(Joseki.stub(JosekiSource.OGS, JosekiChild("p", -1, -1, JosekiCategory.GOOD)).isPass)
    }
}
