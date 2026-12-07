package com.lianglliu.filewise.core.model

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    ENGLISH("en"),
    CHINESE("zh-CN")
}

enum class IndentStyle {
    SPACES,
    TABS
}

enum class EndOfLine(val symbol: String) {
    LF("\n"),
    CRLF("\r\n"),
    PRESERVE("")
}

enum class BraceStyle {
    SAME_LINE,
    NEW_LINE
}

enum class SqlKeywordCase {
    UPPERCASE,
    LOWERCASE,
    PRESERVE
}

data class FormattingPreferences(
    val indentStyle: IndentStyle = IndentStyle.SPACES,
    val tabSize: Int = 2,
    val endOfLine: EndOfLine = EndOfLine.LF,
    val trimTrailingWhitespace: Boolean = true,
    val insertFinalNewline: Boolean = false,
    val collapseEmptyLines: Boolean = true,
    val bracketSpacing: Boolean = true,
    val braceStyle: BraceStyle = BraceStyle.SAME_LINE,
    val sortJsonKeys: Boolean = false,
    val sqlKeywordCase: SqlKeywordCase = SqlKeywordCase.UPPERCASE,
    val xmlSpaceBeforeSelfClose: Boolean = true,
    val formatOnSave: Boolean = false
)

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val editorFontSizeSp: Int = DEFAULT_EDITOR_FONT_SIZE_SP,
    val wrapLines: Boolean = true,
    val tabSize: Int = 2,
    val showLineNumbers: Boolean = true,
    val homeGuideDismissed: Boolean = false,
    val formatting: FormattingPreferences = FormattingPreferences(tabSize = tabSize)
) {
    companion object {
        const val MIN_EDITOR_FONT_SIZE_SP = 11
        const val MAX_EDITOR_FONT_SIZE_SP = 18
        const val DEFAULT_EDITOR_FONT_SIZE_SP = 13
        val EDITOR_FONT_SIZE_STOPS = listOf(11, 12, 13, 14, 16, 18)
    }
}
