package com.example.ogsmini.core

/**
 * Чистая логика входа: какой Client ID использовать и когда продлевать токен.
 * Время передаётся параметром, чтобы это можно было проверить тестами.
 */
object Auth {
    const val DAY_MS: Long = 24L * 60 * 60 * 1000

    /** Больше десяти лет срок токена не считаем: защита от переполнения при странном ответе сервера. */
    private const val MAX_EXPIRES_SEC: Long = 10L * 365 * 24 * 60 * 60

    /** Свой Client ID из «Дополнительно». Пусто, если ничего не введено или введён тот же, что встроен. */
    fun ownClientId(custom: String, builtIn: String): String {
        val own = custom.trim()
        return if (own == builtIn.trim()) "" else own
    }

    /** Client ID, с которым приложение входит на OGS: свой, если он задан, иначе встроенный. */
    fun effectiveClientId(custom: String, builtIn: String): String {
        val own = ownClientId(custom, builtIn)
        return if (own.isNotEmpty()) own else builtIn.trim()
    }

    /** Момент (мс), когда токен перестанет действовать; 0 — срок неизвестен. */
    fun expiresAt(nowMs: Long, expiresInSec: Long?): Long {
        if (expiresInSec == null || expiresInSec <= 0L) return 0L
        return nowMs + minOf(expiresInSec, MAX_EXPIRES_SEC) * 1000L
    }

    /** Токен просрочен или вот-вот просрочится (запас [skewMs] на расхождение часов): с ним запрос слать уже нельзя. */
    fun isExpired(expiresAtMs: Long, nowMs: Long, skewMs: Long = 60_000L): Boolean =
        expiresAtMs > 0L && nowMs >= expiresAtMs - skewMs

    /** При запуске пора продлить заранее: до конца срока осталось меньше [leadMs] (по умолчанию неделя). */
    fun shouldRenewEarly(expiresAtMs: Long, nowMs: Long, leadMs: Long = 7 * DAY_MS): Boolean =
        expiresAtMs > 0L && nowMs >= expiresAtMs - leadMs

    /**
     * Можно ли продлевать вход после ответа 401. Если токен получен меньше [minAgeMs] назад, 401 — не из-за срока,
     * и продление зря потратило бы refresh-токен (сервер при каждом продлении выдаёт новый, а старый отзывает).
     */
    fun canRenewAfter401(savedAtMs: Long, nowMs: Long, minAgeMs: Long = 60_000L): Boolean {
        if (savedAtMs <= 0L) return true
        val age = nowMs - savedAtMs
        return age < 0L || age >= minAgeMs
    }
}
