package com.example.ogsmini.net

import com.example.ogsmini.core.Joseki
import com.example.ogsmini.core.JosekiNode
import com.example.ogsmini.core.JosekiSource
import com.example.ogsmini.core.Wire
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Позиции джосеки с двух сайтов: Joseki Explorer на online-go.com и Josekipedia.
 * Один запрос — одна позиция. Josekipedia — небольшой сайт на добровольных началах, поэтому всё полученное
 * запоминается: в памяти на время работы и в файлах кэша на несколько недель. Блокирующий — вызывать из Dispatchers.IO.
 */
class JosekiApi(private val http: OkHttpClient, cacheRoot: File?) {

    private val dir: File? = cacheRoot?.let { File(it, "joseki") }
    private val memory = ConcurrentHashMap<String, JosekiNode>()

    fun load(source: JosekiSource, id: String): JosekiNode {
        val key = source.name + ":" + id
        memory[key]?.let { return it }

        val cached = readDisk(source, id, maxAgeMs = ttlMs(source))?.let { Joseki.parse(source, it) }
        if (cached != null) {
            memory[key] = cached
            return cached
        }

        try {
            val text = download(source, id)
            val node = Joseki.parse(source, text)
                ?: throw ApiException(0, "${source.title}: ответ сервера непонятен: ${text.take(160)}")
            memory[key] = node
            writeDisk(source, id, text)
            return node
        } catch (e: Exception) {
            // Сети нет или сайт не отвечает — подойдёт и устаревшая копия
            val old = readDisk(source, id, maxAgeMs = Long.MAX_VALUE)?.let { Joseki.parse(source, it) }
            if (old != null) return old
            throw e
        }
    }

    private fun download(source: JosekiSource, id: String): String {
        val req = Request.Builder()
            .url(Joseki.nodeUrl(source, id))
            .header("Accept", "application/json")
            .header("User-Agent", "OgsMini/0.8.1 (Android)")
            .build()
        http.newCall(req).execute().use { resp ->
            // Всегда UTF-8, как у браузера (fetch): кодировку из заголовка Josekipedia указывает не всегда верно
            val text = String(resp.body?.bytes() ?: ByteArray(0), Charsets.UTF_8).removePrefix("\uFEFF")
            if (!resp.isSuccessful) {
                throw ApiException(resp.code, "${source.title}: ${Wire.describeError(text, resp.code, 200)}")
            }
            if (text.isBlank()) throw ApiException(0, "${source.title}: пустой ответ сервера")
            return text
        }
    }

    // ------------------------------------------------------------------ файловый кэш

    private fun ttlMs(source: JosekiSource): Long = when (source) {
        JosekiSource.OGS -> 3L * DAY_MS
        JosekiSource.JOSEKIPEDIA -> 30L * DAY_MS
    }

    private fun file(source: JosekiSource, id: String): File? {
        val d = dir ?: return null
        val safe = id.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(40)
        if (safe.isEmpty()) return null
        return File(d, source.name.lowercase() + "_" + safe + ".json")
    }

    private fun readDisk(source: JosekiSource, id: String, maxAgeMs: Long): String? {
        return try {
            val f = file(source, id) ?: return null
            if (!f.isFile) return null
            if (maxAgeMs != Long.MAX_VALUE && System.currentTimeMillis() - f.lastModified() > maxAgeMs) return null
            f.readText()
        } catch (e: Exception) {
            null
        }
    }

    private fun writeDisk(source: JosekiSource, id: String, text: String) {
        try {
            val f = file(source, id) ?: return
            f.parentFile?.mkdirs()
            f.writeText(text)
        } catch (e: Exception) {
            // кэш — только ускорение; не вышло — работаем без него
        }
    }

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
    }
}
