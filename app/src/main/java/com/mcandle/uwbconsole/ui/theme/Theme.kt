package com.mcandle.uwbconsole.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

// design.md §1/§6 — 다크 고정. 라이트 테마·동적 색상(dynamicColor) 코드 경로 자체를 두지 않는다.

private val ConsoleColorScheme = darkColorScheme(
    primary = AccentRadar,
    onPrimary = BgPrimary,
    secondary = AccentInfo,
    onSecondary = BgPrimary,
    tertiary = AccentWarn,
    onTertiary = BgPrimary,
    error = AccentError,
    onError = BgPrimary,
    background = BgPrimary,
    onBackground = TextPrimary,
    surface = BgSurface,
    onSurface = TextPrimary,
    surfaceVariant = BgSurface,
    onSurfaceVariant = TextDim,
    outline = GridLine,
)

@Composable
fun UwbConsoleTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ConsoleColorScheme,
        typography = Typography,
        content = content,
    )
}
