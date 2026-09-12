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
    val language: AppLanguage = AppLanguage.SYSTEM,
    val wrapLines: Boolean = true,
    val tabSize: Int = 2,
    val showLineNumbers: Boolean = true,
    val formatting: FormattingPreferences = FormattingPreferences(tabSize = tabSize)
)

