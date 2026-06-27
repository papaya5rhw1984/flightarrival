package io.github.papaya5rhw1984.flightarrival.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** 공항 출도착 다크 테마 — 스카이/틸 포인트(공항 전광판 느낌) */
object Brand {
    val Accent = Color(0xFF35C6D6)
    val AccentSoft = Color(0xFF8FE3EC)
    val Bg = Color(0xFF0C1116)
    val Surface = Color(0xFF161C24)
    val SurfaceHi = Color(0xFF212935)
    val Divider = Color(0xFF2A323E)
    val Ok = Color(0xFF2EB872)      // 도착/출발 완료(초록)
    val Delay = Color(0xFFE0A53C)   // 지연(앰버)
    val Cancel = Color(0xFFE0574D)  // 결항(빨강)
    val Board = Color(0xFF6FD0FB)   // 탑승/수속(하늘)
    val Flat = Color(0xFF8A8F98)    // 예정/기타
    val Live = Color(0xFF2EB872)
    val Saved = Color(0xFFE0A53C)
}

private val DarkScheme = darkColorScheme(
    primary = Brand.Accent,
    background = Brand.Bg,
    surface = Brand.Surface,
    surfaceVariant = Brand.SurfaceHi,
    onBackground = Color(0xFFEDF2F7),
    onSurface = Color(0xFFEDF2F7),
    onSurfaceVariant = Color(0xFF9AA4B0),
    outline = Brand.Divider
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkScheme, content = content)
}
