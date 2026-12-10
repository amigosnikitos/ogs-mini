package com.example.ogsmini

import android.content.Context
import com.example.ogsmini.core.Auth
import com.example.ogsmini.core.ChallengeFilter
import com.example.ogsmini.core.Tokens
import java.util.UUID

/** Настройки и токены в SharedPreferences (резервное копирование отключено в манифесте). */
class Store(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ogs_mini", Context.MODE_PRIVATE)

    private fun read(key: String): String? = prefs.getString(key, null)

    private fun write(key: String, value: String?) {
        val e = prefs.edit()
        if (value == null) e.remove(key) else e.putString(key, value)
        e.apply()
    }

    /** Свой Client ID, введённый в «Дополнительно». Пусто — работает встроенный (AppConfig.CLIENT_ID). */
    var customClientId: String
        get() = Auth.ownClientId(read("client_id").orEmpty(), AppConfig.CLIENT_ID)
        set(v) = write("client_id", Auth.ownClientId(v, AppConfig.CLIENT_ID))

    /** Client ID, с которым приложение входит на OGS: свой, если задан, иначе встроенный. */
    val clientId: String
        get() = Auth.effectiveClientId(customClientId, AppConfig.CLIENT_ID)

    var accessToken: String?
        get() = read("access_token")
        set(v) = write("access_token", v)

    /** Токен для продления входа: выдаётся вместе с токеном доступа и позволяет получить новый без пароля. */
    var refreshToken: String?
        get() = read("refresh_token")
        set(v) = write("refresh_token", v)

    /** Когда токен доступа перестанет действовать (мс, как System.currentTimeMillis); 0 — неизвестно. */
    var tokenExpiresAtMs: Long
        get() = prefs.getLong("token_expires_at", 0L)
        set(v) {
            prefs.edit().putLong("token_expires_at", v).apply()
        }

    /** Когда токены сохранены в последний раз (мс); 0 — неизвестно. */
    var tokenSavedAtMs: Long
        get() = prefs.getLong("token_saved_at", 0L)
        set(v) {
            prefs.edit().putLong("token_saved_at", v).apply()
        }

    /**
     * Сохраняет всю тройку разом: токен доступа, токен продления (если сервер новый не прислал, остаётся прежний)
     * и срок действия. Запись синхронная: при продлении сервер отзывает старый refresh-токен, и новый нельзя потерять.
     */
    fun saveTokens(t: Tokens, nowMs: Long) {
        val keepRefresh = t.refresh ?: refreshToken
        val e = prefs.edit()
        e.putString("access_token", t.access)
        if (keepRefresh == null) e.remove("refresh_token") else e.putString("refresh_token", keepRefresh)
        e.putLong("token_expires_at", Auth.expiresAt(nowMs, t.expiresInSec))
        e.putLong("token_saved_at", nowMs)
        e.commit()
    }

    var userId: Long
        get() = prefs.getLong("user_id", 0L)
        set(v) {
            prefs.edit().putLong("user_id", v).apply()
        }

    var username: String
        get() = read("username").orEmpty()
        set(v) = write("username", v)

    /** Секретные значения одного захода через браузер (Activity может пересоздаться, пока открыт браузер). */
    var pkceVerifier: String?
        get() = read("pkce_verifier")
        set(v) = write("pkce_verifier", v)

    var pkceState: String?
        get() = read("pkce_state")
        set(v) = write("pkce_state", v)

    /** Ранг игрока по шкале сайта; нужен, чтобы понимать, какие вызовы вам доступны. */
    var userRank: Int
        get() = prefs.getInt("user_rank", 18)
        set(v) {
            prefs.edit().putInt("user_rank", v).apply()
        }

    /** Выбранные фильтры списка вызовов (битовая маска, см. ChallengeFilter). */
    var challengeFilterBits: Int
        get() = prefs.getInt("challenge_filter", ChallengeFilter().toBits())
        set(v) {
            prefs.edit().putInt("challenge_filter", v).apply()
        }

    /** Открытая вкладка списка вызовов: 0 — быстрые, 1 — заочные. */
    var challengeTab: Int
        get() = prefs.getInt("challenge_tab", 0)
        set(v) {
            prefs.edit().putInt("challenge_tab", v).apply()
        }

    /** Последняя использованная форма «Создать вызов» (JSON). */
    var challengeForm: String?
        get() = read("challenge_form")
        set(v) = write("challenge_form", v)

    /** Тёмная тема: null — как в системе (пока пользователь сам не переключил), иначе его выбор. */
    var darkTheme: Boolean?
        get() = if (prefs.contains("dark_theme")) prefs.getBoolean("dark_theme", false) else null
        set(v) {
            val e = prefs.edit()
            if (v == null) e.remove("dark_theme") else e.putBoolean("dark_theme", v)
            e.apply()
        }

    /** Листание под доской: false — кнопки «в начало, −10, +10, в конец», true — ползунок. */
    var sliderMode: Boolean
        get() = prefs.getBoolean("slider_mode", false)
        set(v) {
            prefs.edit().putBoolean("slider_mode", v).apply()
        }

    /** Раздел «Джосеки»: последний выбранный источник (имя из JosekiSource). */
    var josekiSource: String
        get() = read("joseki_source").orEmpty()
        set(v) = write("joseki_source", v)

    /** Номера ходов на камнях в разделе «Джосеки». */
    var josekiNumbers: Boolean
        get() = prefs.getBoolean("joseki_numbers", true)
        set(v) {
            prefs.edit().putBoolean("joseki_numbers", v).apply()
        }

    /** В разделе «Джосеки» показывать всю доску, а не угол. */
    var josekiFullBoard: Boolean
        get() = prefs.getBoolean("joseki_full", false)
        set(v) {
            prefs.edit().putBoolean("joseki_full", v).apply()
        }

    val deviceId: String
        get() = read("device_id") ?: UUID.randomUUID().toString().also { write("device_id", it) }

    fun clearSession() {
        accessToken = null
        refreshToken = null
        tokenExpiresAtMs = 0L
        tokenSavedAtMs = 0L
        userId = 0L
        username = ""
    }
}
