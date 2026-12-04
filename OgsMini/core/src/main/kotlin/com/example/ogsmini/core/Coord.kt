package com.example.ogsmini.core

/** Кодирование координат в формате OGS: две буквы a..z (как в SGF), пас — "..". */
object Coord {
    private const val LETTERS = "abcdefghijklmnopqrstuvwxyz"
    const val PASS = ".."

    fun encode(x: Int, y: Int): String =
        if (x < 0 || y < 0 || x >= LETTERS.length || y >= LETTERS.length) PASS else "${LETTERS[x]}${LETTERS[y]}"

    /** Разбирает пару символов начиная с позиции [at]. ".." даёт (-1, -1). При ошибке — null. */
    fun decode(s: String, at: Int = 0): Pair<Int, Int>? {
        if (at < 0 || s.length < at + 2) return null
        val a = s[at]
        val b = s[at + 1]
        if (a == '.' && b == '.') return Pair(-1, -1)
        val x = LETTERS.indexOf(a)
        val y = LETTERS.indexOf(b)
        return if (x < 0 || y < 0) null else Pair(x, y)
    }

    private const val BOARD_COLUMNS = "ABCDEFGHJKLMNOPQRSTUVWXYZ" // как на доске: буквы I нет

    /** Подпись столбца на краю доски: A, B, … (без I). */
    fun columnLabel(x: Int): String = if (x in BOARD_COLUMNS.indices) BOARD_COLUMNS[x].toString() else "?"

    /** Название точки как на доске: столбец буквой (без I), строка считается снизу. Пас — «Пас». */
    fun label(x: Int, y: Int, height: Int): String {
        if (x < 0 || y < 0) return "Пас"
        return "${columnLabel(x)}${height - y}"
    }

    /** Обратное к [label]: «Q16» → (15, 3) на доске высотой [height] и шириной [width]. Для всего остального (пас, мусор) — null. */
    fun parseLabel(text: String, height: Int, width: Int = height): Pair<Int, Int>? {
        val s = text.trim()
        if (s.length < 2) return null
        val col = BOARD_COLUMNS.indexOf(s[0].uppercaseChar())
        val row = s.substring(1).toIntOrNull() ?: return null
        if (col < 0 || col >= width || row < 1 || row > height) return null
        return Pair(col, height - row)
    }

    /** Строка вида "aabbcc" → список точек. Нераспознанные пары пропускаются. */
    fun decodeAll(s: String): List<Pair<Int, Int>> {
        val out = ArrayList<Pair<Int, Int>>()
        var i = 0
        while (i + 1 < s.length) {
            val p = decode(s, i)
            if (p != null) out.add(p)
            i += 2
        }
        return out
    }
}
