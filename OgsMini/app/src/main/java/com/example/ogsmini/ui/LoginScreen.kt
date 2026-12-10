package com.example.ogsmini.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ogsmini.LoginUi

/**
 * Экран входа: одна кнопка. Client ID встроен в приложение, поэтому регистрировать своё приложение на OGS не нужно.
 * Свой Client ID и вход по паролю спрятаны в «Дополнительно» — они для тех, кто делает свою сборку.
 */
@Composable
fun LoginScreen(
    state: LoginUi,
    customClientId: String,
    version: String,
    onBrowserLogin: (customClientId: String) -> Unit,
    onPasswordLogin: (customClientId: String, user: String, password: String) -> Unit,
) {
    var clientId by remember { mutableStateOf(customClientId) }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    // «Дополнительно» раскрыто сразу, если раньше был введён свой Client ID
    var advanced by remember { mutableStateOf(customClientId.isNotBlank()) }

    Surface(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("OGS Mini", style = MaterialTheme.typography.headlineMedium)
            Text("Неофициальный клиент для online-go.com", style = MaterialTheme.typography.bodyLarge)

            Button(
                onClick = { onBrowserLogin(clientId) },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Войти через OGS") }
            Text(
                "Откроется сайт OGS. Войдите там (если ещё не вошли) и нажмите «Разрешить»: " +
                    "приложение откроется само. Пароль приложение не видит.",
                style = MaterialTheme.typography.bodyMedium,
            )

            if (state.busy) CircularProgressIndicator()
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            TextButton(onClick = { advanced = !advanced }) {
                Text(if (advanced) "Дополнительно ▴" else "Дополнительно ▾")
            }
            if (advanced) {
                Text(
                    "Свой Client ID нужен, только если вы зарегистрировали собственное приложение на " +
                        "online-go.com/oauth2/applications. Пусто — используется встроенный.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = clientId,
                    onValueChange = { clientId = it },
                    label = { Text("Свой Client ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "Вход по паролю работает, только если ваше приложение на OGS зарегистрировано с типом входа " +
                        "«password». Со встроенным Client ID его нет: используйте кнопку выше.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = user,
                    onValueChange = { user = it },
                    label = { Text("Имя пользователя") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("Пароль") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = { onPasswordLogin(clientId, user, pass) },
                    enabled = !state.busy,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Войти по паролю") }
            }

            Text("Версия $version", style = MaterialTheme.typography.bodySmall)
        }
    }
}
