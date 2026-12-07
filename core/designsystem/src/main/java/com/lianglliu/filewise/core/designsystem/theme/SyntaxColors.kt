package com.lianglliu.filewise.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 代码/JSON/日志语法高亮与搜索高亮色板：随应用主题（浅/深）切换。
 * 所有前景色均满足 docs/engineering/i18n-and-a11y.md §4.4 WCAG 2.1 AA 4.5:1 对比度要求。
 */
@Immutable
data class FwSyntaxColors(
    val keyword: Color,
    val string: Color,
    val number: Color,
    val boolean: Color,
    val nullValue: Color,
    val logError: Color,
    val logWarn: Color,
    val searchMatchBg: Color,
    val searchMatchFg: Color,
    val activeMatchBg: Color,
    val activeMatchFg: Color
)

internal val LightSyntaxColors = FwSyntaxColors(
    keyword = Color(0xFF1E40AF),
    string = Color(0xFF166534),
    number = Color(0xFFB91C1C),
    boolean = Color(0xFF6D28D9),
    nullValue = Color(0xFF57606A),
    logError = Color(0xFFB91C1C),
    logWarn = Color(0xFF9A3412),
    searchMatchBg = Color(0xFFFEF08A),
    searchMatchFg = Color(0xFF111827),
    activeMatchBg = Color(0xFFF59E0B),
    activeMatchFg = Color(0xFF111827)
)

internal val DarkSyntaxColors = FwSyntaxColors(
    keyword = Color(0xFF93B4FF),
    string = Color(0xFF7EE787),
    number = Color(0xFFFFA198),
    boolean = Color(0xFFD2A8FF),
    nullValue = Color(0xFF8B949E),
    logError = Color(0xFFF87171),
    logWarn = Color(0xFFFBBF24),
    searchMatchBg = Color(0xFF614A06),
    searchMatchFg = Color(0xFFFEF9C3),
    activeMatchBg = Color(0xFFF59E0B),
    activeMatchFg = Color(0xFF111827)
)

@Immutable
data class FwBadgePalette(
    val container: Color,
    val content: Color
)

/** 7 类文件语义化角标色板，提供清晰类型辨识度同时保持界面克制。 */
@Immutable
data class FwFileTypeColors(
    val json: FwBadgePalette,
    val code: FwBadgePalette,
    val markdown: FwBadgePalette,
    val csv: FwBadgePalette,
    val text: FwBadgePalette,
    val image: FwBadgePalette,
    val hex: FwBadgePalette
)

internal val LightFileTypeColors = FwFileTypeColors(
    json = FwBadgePalette(container = Color(0xFFE3E9FF), content = Color(0xFF2B4ACB)),
    code = FwBadgePalette(container = Color(0xFFD6F3EF), content = Color(0xFF0F766E)),
    markdown = FwBadgePalette(container = Color(0xFFDBEAFE), content = Color(0xFF1D4ED8)),
    csv = FwBadgePalette(container = Color(0xFFDCFCE7), content = Color(0xFF15803D)),
    text = FwBadgePalette(container = Color(0xFFE2E8F0), content = Color(0xFF475569)),
    image = FwBadgePalette(container = Color(0xFFFEF3C7), content = Color(0xFFB45309)),
    hex = FwBadgePalette(container = Color(0xFFF3E8FF), content = Color(0xFF7E22CE))
)

internal val DarkFileTypeColors = FwFileTypeColors(
    json = FwBadgePalette(container = Color(0xFF1D2B53), content = Color(0xFFA8BDFF)),
    code = FwBadgePalette(container = Color(0xFF113230), content = Color(0xFF5EEAD4)),
    markdown = FwBadgePalette(container = Color(0xFF172B4D), content = Color(0xFF93C5FD)),
    csv = FwBadgePalette(container = Color(0xFF133322), content = Color(0xFF86EFAC)),
    text = FwBadgePalette(container = Color(0xFF262F3D), content = Color(0xFFCBD5E1)),
    image = FwBadgePalette(container = Color(0xFF3B280D), content = Color(0xFFFCD34D)),
    hex = FwBadgePalette(container = Color(0xFF2E1A47), content = Color(0xFFD8B4FE))
)

val LocalFwSyntaxColors = staticCompositionLocalOf { LightSyntaxColors }
val LocalFwFileTypeColors = staticCompositionLocalOf { LightFileTypeColors }
