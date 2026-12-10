plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Пароль закрытого ключа подписи даёт переменная окружения OGSMINI_KEY_PASSWORD (в GitHub Actions это секрет
// репозитория с таким же именем). Файл ключа app/release.p12 лежит в репозитории, но без пароля он бесполезен.
// Пароля нет (локальная сборка, чужой форк) — подпись общим открытым ключом debug.keystore: так сборка всё равно ставится.
val releaseKeyPassword: String? = System.getenv("OGSMINI_KEY_PASSWORD")?.trim()?.takeIf { it.isNotEmpty() }

android {
    namespace = "com.example.ogsmini"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.ogsmini"
        minSdk = 26
        targetSdk = 35
        versionCode = 9
        versionName = "0.8.1"
    }

    // Постоянный ключ подписи: GitHub собирает приложение на новой машине каждый раз, и без общего ключа
    // Android не даёт поставить новую сборку поверх старой. Закрытый ключ (release) защищает пользователей от
    // чужих «обновлений»; открытый debug.keystore — запасной вариант для сборок без пароля.
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (releaseKeyPassword != null) {
            create("release") {
                storeFile = file("release.p12")
                storeType = "pkcs12"
                storePassword = releaseKeyPassword
                keyAlias = "ogsmini"
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (releaseKeyPassword != null) "release" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":core"))

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
}
