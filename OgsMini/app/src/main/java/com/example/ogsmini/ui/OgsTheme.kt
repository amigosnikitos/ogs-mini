package com.example.ogsmini.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Цвета сайта online-go.com. Названия shade0…shade5 взяты оттуда же: shade0 — самый контрастный к фону
 * (в светлой теме тёмно-серый, в тёмной светло-серый), shade5 — самый близкий к фону.
 */
@Immutable
class OgsColors(
    val dark: Boolean,
    val bg: Color,
    val fg: Color,
    val dimmed: Color,
    val card: Color,
    val shade0: Color,
    val shade1: Color,
    val shade2: Color,
    val shade3: Color,
    val shade4: Color,
    val shade5: Color,
    val button: Color,
    val primary: Color,
    val onPrimary: Color,
    val success: Color,
    val reject: Color,
    val info: Color,
    val navbar: Color,
)

val OgsLight = OgsColors(
    dark = false,
    bg = Color(0xFFFFFFFF),
    fg = Color(0xFF202020),
    dimmed = Color(0xFF868686),
    card = Color(0xFFF7F7F7),
    shade0 = Color(0xFF535353),
    shade1 = Color(0xFF868686),
    shade2 = Color(0xFFB9B9B9),
    shade3 = Color(0xFFD9D9D9),
    shade4 = Color(0xFFECECEC),
    shade5 = Color(0xFFF5F5F5),
    button = Color(0xFFE6E6E0),
    primary = Color(0xFF2480FF),
    onPrimary = Color(0xFFFFFFFF),
    success = Color(0xFF32C738),
    reject = Color(0xFFFF410F),
    info = Color(0xFFC376FE),
    navbar = Color(0xFFFFFFFF),
)

val OgsDark = OgsColors(
    dark = true,
    bg = Color(0xFF1A1A1A),
    fg = Color(0xFFBBBBBB),
    dimmed = Color(0xFF8C8C8C),
    card = Color(0xFF2A2A2A),
    shade0 = Color(0xFFC4C4C4),
    shade1 = Color(0xFF9A9A9A),
    shade2 = Color(0xFF6D6D6D),
    shade3 = Color(0xFF545454),
    shade4 = Color(0xFF3A3A3A),
    shade5 = Color(0xFF2A2A2A),
    button = Color(0xFF474747),
    primary = Color(0xFF1D66CC),
    onPrimary = Color(0xFFEEEEEE),
    success = Color(0xFF289F2D),
    reject = Color(0xFFA62705),
    info = Color(0xFF9C5FCC),
    navbar = Color(0xFF262626),
)

val LocalOgsColors = staticCompositionLocalOf { OgsLight }

/** Тема приложения: палитра сайта OGS в обоих вариантах (светлом и тёмном). */
@Composable
fun OgsTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) OgsDark else OgsLight
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.primary,
            onPrimary = c.onPrimary,
            primaryContainer = Color(0xFF1F3D6B),
            onPrimaryContainer = c.fg,
            secondary = c.shade1,
            onSecondary = c.bg,
            secondaryContainer = Color(0xFF2B3D57),
            onSecondaryContainer = c.fg,
            tertiary = c.info,
            onTertiary = Color(0xFFFFFFFF),
            background = c.bg,
            onBackground = c.fg,
            surface = c.bg,
            onSurface = c.fg,
            surfaceVariant = c.shade4,
            onSurfaceVariant = c.shade1,
            outline = c.shade2,
            outlineVariant = c.shade3,
            surfaceContainerLow = c.card,
            surfaceContainer = c.card,
            surfaceContainerHigh = c.card,
            surfaceContainerHighest = c.shade4,
        )
    } else {
        lightColorScheme(
            primary = c.primary,
            onPrimary = c.onPrimary,
            primaryContainer = Color(0xFFD3E4FF),
            onPrimaryContainer = c.fg,
            secondary = c.shade1,
            onSecondary = c.bg,
            secondaryContainer = Color(0xFFD3E4FF),
            onSecondaryContainer = c.fg,
            tertiary = c.info,
            onTertiary = Color(0xFFFFFFFF),
            background = c.bg,
            onBackground = c.fg,
            surface = c.bg,
            onSurface = c.fg,
            surfaceVariant = c.shade4,
            onSurfaceVariant = c.shade0,
            outline = c.shade2,
            outlineVariant = c.shade3,
            surfaceContainerLow = c.card,
            surfaceContainer = c.card,
            surfaceContainerHigh = c.card,
            surfaceContainerHighest = c.shade4,
        )
    }
    CompositionLocalProvider(LocalOgsColors provides c) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
