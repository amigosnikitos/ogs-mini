package com.example.ogsmini.net

import com.example.ogsmini.Store
import com.example.ogsmini.core.Auth
import com.example.ogsmini.core.Tokens
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/**
 * Продление входа. Токен OGS живёт около месяца; пока у нас есть refresh-токен, приложение продлевает вход само,
 * и человека не выбрасывает на экран входа. При продлении сервер выдаёт новый refresh-токен, а старый отзывает,
 * поэтому продление идёт под замком (два запроса не продлевают одновременно), а результат сразу пишется на диск.
 *
 * [refreshCall] — сетевой вызов продления (client_id, refresh-токен → новые токены); блокирующий.
 */
class TokenManager(
    private val store: Store,
    private val refreshCall: (String, String) -> Tokens,
) {
    private val lock = Any()

    /**
     * Возвращает токен, с которым теперь можно ходить в API. [used] — токен, с которым запрос не прошёл или который
     * просрочен: если за это время его уже заменил другой запрос, вернётся новый без обращения к серверу.
     * null — продлить нечем (нет refresh-токена или сервер его не принял), тогда вход придётся повторить.
     * Сбой сети или сервера — IOException: вход при этом не сбрасываем, повторится при следующем запросе.
     */
    fun renew(used: String?): String? = synchronized(lock) { renewLocked(used) }

    private fun renewLocked(used: String?): String? {
        val current = store.accessToken ?: return null
        if (used != null && current != used) return current
        val refresh = store.refreshToken ?: return null
        val tokens = try {
            refreshCall(store.clientId, refresh)
        } catch (e: ApiException) {
            if (e.code == 400 || e.code == 401) {
                // refresh-токен отозван или просрочен: продлевать больше нечем
                store.refreshToken = null
                return null
            }
            throw IOException("Сервер авторизации ответил HTTP ${e.code}")
        }
        // Пока шёл запрос, могли выйти из аккаунта: тогда новые токены не сохраняем
        if (store.accessToken != current) return null
        store.saveTokens(tokens, System.currentTimeMillis())
        return tokens.access
    }
}

/**
 * Следит за токеном во всех запросах к API OGS: если срок вышел, продлевает до отправки; если сервер всё же
 * ответил 401, продлевает один раз и повторяет запрос. Запросы входа и продления (`/oauth2/`) и запросы без
 * токена не трогает.
 */
class TokenInterceptor(
    private val store: Store,
    private val manager: TokenManager,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val sent = original.header("Authorization")?.removePrefix("Bearer ")?.trim().orEmpty()
        if (sent.isEmpty() || original.url.encodedPath.startsWith("/oauth2/")) return chain.proceed(original)

        // Берём самый свежий токен: его могли продлить, пока вызывающий код готовил запрос
        var token: String = store.accessToken ?: sent
        if (Auth.isExpired(store.tokenExpiresAtMs, System.currentTimeMillis())) {
            val fresh = manager.renew(token)
            if (fresh != null) token = fresh
        }

        val response = chain.proceed(withToken(original, token))
        if (response.code != 401) return response

        val current = store.accessToken
        val renewed: String? = when {
            current == null -> null
            current != token -> current // вход уже продлил другой запрос
            Auth.canRenewAfter401(store.tokenSavedAtMs, System.currentTimeMillis()) -> manager.renew(token)
            else -> null
        }
        if (renewed == null || renewed == token) return response
        response.close()
        return chain.proceed(withToken(original, renewed))
    }

    private fun withToken(request: Request, token: String): Request =
        request.newBuilder().header("Authorization", "Bearer $token").build()
}
