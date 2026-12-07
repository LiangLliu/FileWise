package com.lianglliu.filewise.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 代码/JSON 语法高亮色板：随应用主题（浅/深）切换。
 * 之前的硬编码浅色板在深色模式对比度不足（docs/04 §4.4 要求 AA 4.5:1）。
 */
@Immutable
data class FwSyntaxColors(
    val string: Color,
    val number: Color,
    val boolean: Color,
    val nullValue: Color
)

internal val LightSyntaxColors = FwSyntaxColors(
    string = Color(0xFF2E7D32),
    number = Color(0xFFC62828),
    boolean = Color(0xFF6A1B9A),
    nullValue = Color(0xFF616161)
)

internal val DarkSyntaxColors = FwSyntaxColors(
    string = Color(0xFF81C784),
    number = Color(0xFFEF9A9A),
    boolean = Color(0xFFCE93D8),
    nullValue = Color(0xFFBDBDBD)
)

val LocalFwSyntaxColors = staticCompositionLocalOf { LightSyntaxColors }
