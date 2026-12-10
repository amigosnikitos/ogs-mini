package com.example.ogsmini

/** Постоянные настройки сборки. */
object AppConfig {
    /**
     * Client ID приложения OGS Mini на online-go.com/oauth2/applications
     * (Public, Authorization code, redirect `gobo://callback`).
     *
     * Это не секрет: у публичного клиента с PKCE он виден в адресе страницы входа. Благодаря ему никому не нужно
     * регистрировать своё приложение на OGS. Если делаете свою сборку, зарегистрируйте своё приложение и впишите
     * сюда его Client ID (или вводите его на экране входа в «Дополнительно»).
     */
    const val CLIENT_ID = "pmXySPOZ8WraQf4SBSsLxGZ3ZEYcUPjZVxGWiSlF"
}
