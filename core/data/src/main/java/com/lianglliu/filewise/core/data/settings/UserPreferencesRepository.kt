package com.lianglliu.filewise.core.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.lianglliu.filewise.core.common.DefaultDispatcherProvider
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.data.recent.fileWiseDataStore
import com.lianglliu.filewise.core.model.AppLanguage
import com.lianglliu.filewise.core.model.BraceStyle
import com.lianglliu.filewise.core.model.EndOfLine
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.model.IndentStyle
import com.lianglliu.filewise.core.model.SqlKeywordCase
import com.lianglliu.filewise.core.model.ThemeMode
import com.lianglliu.filewise.core.model.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException

interface UserPreferencesRepository {
    val userPreferences: Flow<UserPreferences>
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setDynamicColor(enabled: Boolean)
    suspend fun setLanguage(language: AppLanguage)
    suspend fun setEditorFontSizeSp(sizeSp: Int)
    suspend fun setWrapLines(wrap: Boolean)
    suspend fun setTabSize(tabSize: Int)
    suspend fun setShowLineNumbers(show: Boolean)
    suspend fun setHomeGuideDismissed(dismissed: Boolean)
    suspend fun setFormattingPreferences(formatting: FormattingPreferences)
    suspend fun updateFormattingPreferences(transform: (FormattingPreferences) -> FormattingPreferences) {
        setFormattingPreferences(transform(userPreferences.first().formatting))
    }
}

class DefaultUserPreferencesRepository(
    private val dataStore: DataStore<Preferences>,
    private val dispatchers: DispatcherProvider = DefaultDispatcherProvider()
) : UserPreferencesRepository {

    override val userPreferences: Flow<UserPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val themeModeName = preferences[KEY_THEME_MODE] ?: ThemeMode.SYSTEM.name
            val themeMode = try { ThemeMode.valueOf(themeModeName) } catch (_: IllegalArgumentException) { ThemeMode.SYSTEM }
            val dynamicColor = preferences[KEY_DYNAMIC_COLOR] ?: true
            val languageName = preferences[KEY_LANGUAGE] ?: AppLanguage.SYSTEM.name
            val language = try { AppLanguage.valueOf(languageName) } catch (_: IllegalArgumentException) { AppLanguage.SYSTEM }
            val editorFontSizeSp = (preferences[KEY_EDITOR_FONT_SIZE_SP] ?: UserPreferences.DEFAULT_EDITOR_FONT_SIZE_SP)
                .coerceIn(UserPreferences.MIN_EDITOR_FONT_SIZE_SP, UserPreferences.MAX_EDITOR_FONT_SIZE_SP)
            val wrapLines = preferences[KEY_WRAP_LINES] ?: true
            val tabSize = preferences[KEY_TAB_SIZE]?.coerceIn(1, 8) ?: 2
            val showLineNumbers = preferences[KEY_SHOW_LINE_NUMBERS] ?: true
            val homeGuideDismissed = preferences[KEY_HOME_GUIDE_DISMISSED] ?: false

            val formatting = extractFormattingPreferences(preferences)

            UserPreferences(
                themeMode = themeMode,
                dynamicColor = dynamicColor,
                language = language,
                editorFontSizeSp = editorFontSizeSp,
                wrapLines = wrapLines,
                tabSize = tabSize,
                showLineNumbers = showLineNumbers,
                homeGuideDismissed = homeGuideDismissed,
                formatting = formatting
            )
        }
        .flowOn(dispatchers.io)

    private suspend fun safeEdit(transform: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        try {
            dataStore.edit(transform)
        } catch (_: IOException) {
            // 磁盘空间不足等瞬态 IO 错误不导致界面崩溃
        }
    }

    override suspend fun setThemeMode(mode: ThemeMode): Unit = withContext(dispatchers.io) {
        safeEdit { preferences ->
            preferences[KEY_THEME_MODE] = mode.name
        }
    }

    override suspend fun setDynamicColor(enabled: Boolean): Unit = withContext(dispatchers.io) {
        safeEdit { preferences ->
            preferences[KEY_DYNAMIC_COLOR] = enabled
        }
    }

    override suspend fun setLanguage(language: AppLanguage): Unit = withContext(dispatchers.io) {
        safeEdit { preferences ->
            preferences[KEY_LANGUAGE] = language.name
        }
    }

    override suspend fun setEditorFontSizeSp(sizeSp: Int): Unit = withContext(dispatchers.io) {
        safeEdit { preferences ->
            preferences[KEY_EDITOR_FONT_SIZE_SP] = sizeSp.coerceIn(
                UserPreferences.MIN_EDITOR_FONT_SIZE_SP,
                UserPreferences.MAX_EDITOR_FONT_SIZE_SP
            )
        }
    }

    override suspend fun setWrapLines(wrap: Boolean): Unit = withContext(dispatchers.io) {
        safeEdit { preferences ->
            preferences[KEY_WRAP_LINES] = wrap
        }
    }

    override suspend fun setTabSize(tabSize: Int): Unit = withContext(dispatchers.io) {
        safeEdit { preferences ->
            preferences[KEY_TAB_SIZE] = tabSize.coerceIn(1, 8)
        }
    }

    override suspend fun setShowLineNumbers(show: Boolean): Unit = withContext(dispatchers.io) {
        safeEdit { preferences ->
            preferences[KEY_SHOW_LINE_NUMBERS] = show
        }
    }

    override suspend fun setHomeGuideDismissed(dismissed: Boolean): Unit = withContext(dispatchers.io) {
        safeEdit { preferences ->
            preferences[KEY_HOME_GUIDE_DISMISSED] = dismissed
        }
    }

    override suspend fun setFormattingPreferences(formatting: FormattingPreferences): Unit = withContext(dispatchers.io) {
        safeEdit { preferences ->
            writeFormattingPreferences(preferences, formatting)
        }
    }

    override suspend fun updateFormattingPreferences(
        transform: (FormattingPreferences) -> FormattingPreferences
    ): Unit = withContext(dispatchers.io) {
        safeEdit { preferences ->
            val current = extractFormattingPreferences(preferences)
            writeFormattingPreferences(preferences, transform(current))
        }
    }

    private fun extractFormattingPreferences(preferences: Preferences): FormattingPreferences {
        val tabSize = preferences[KEY_TAB_SIZE]?.coerceIn(1, 8) ?: 2
        val indentStyle = try {
            preferences[KEY_FORMAT_INDENT_STYLE]?.let { IndentStyle.valueOf(it) } ?: IndentStyle.SPACES
        } catch (_: IllegalArgumentException) { IndentStyle.SPACES }
        val endOfLine = try {
            preferences[KEY_FORMAT_END_OF_LINE]?.let { EndOfLine.valueOf(it) } ?: EndOfLine.LF
        } catch (_: IllegalArgumentException) { EndOfLine.LF }
        val braceStyle = try {
            preferences[KEY_FORMAT_BRACE_STYLE]?.let { BraceStyle.valueOf(it) } ?: BraceStyle.SAME_LINE
        } catch (_: IllegalArgumentException) { BraceStyle.SAME_LINE }
        val sqlKeywordCase = try {
            preferences[KEY_FORMAT_SQL_KEYWORD_CASE]?.let { SqlKeywordCase.valueOf(it) } ?: SqlKeywordCase.UPPERCASE
        } catch (_: IllegalArgumentException) { SqlKeywordCase.UPPERCASE }

        return FormattingPreferences(
            indentStyle = indentStyle,
            tabSize = tabSize,
            endOfLine = endOfLine,
            trimTrailingWhitespace = preferences[KEY_FORMAT_TRIM_TRAILING_WHITESPACE] ?: true,
            insertFinalNewline = preferences[KEY_FORMAT_INSERT_FINAL_NEWLINE] ?: false,
            collapseEmptyLines = preferences[KEY_FORMAT_COLLAPSE_EMPTY_LINES] ?: true,
            bracketSpacing = preferences[KEY_FORMAT_BRACKET_SPACING] ?: true,
            braceStyle = braceStyle,
            sortJsonKeys = preferences[KEY_FORMAT_SORT_JSON_KEYS] ?: false,
            sqlKeywordCase = sqlKeywordCase,
            xmlSpaceBeforeSelfClose = preferences[KEY_FORMAT_XML_SPACE_BEFORE_SELF_CLOSE] ?: true,
            formatOnSave = preferences[KEY_FORMAT_ON_SAVE] ?: false
        )
    }

    private fun writeFormattingPreferences(
        preferences: androidx.datastore.preferences.core.MutablePreferences,
        formatting: FormattingPreferences
    ) {
        preferences[KEY_TAB_SIZE] = formatting.tabSize.coerceIn(1, 8)
        preferences[KEY_FORMAT_INDENT_STYLE] = formatting.indentStyle.name
        preferences[KEY_FORMAT_END_OF_LINE] = formatting.endOfLine.name
        preferences[KEY_FORMAT_TRIM_TRAILING_WHITESPACE] = formatting.trimTrailingWhitespace
        preferences[KEY_FORMAT_INSERT_FINAL_NEWLINE] = formatting.insertFinalNewline
        preferences[KEY_FORMAT_COLLAPSE_EMPTY_LINES] = formatting.collapseEmptyLines
        preferences[KEY_FORMAT_BRACKET_SPACING] = formatting.bracketSpacing
        preferences[KEY_FORMAT_BRACE_STYLE] = formatting.braceStyle.name
        preferences[KEY_FORMAT_SORT_JSON_KEYS] = formatting.sortJsonKeys
        preferences[KEY_FORMAT_SQL_KEYWORD_CASE] = formatting.sqlKeywordCase.name
        preferences[KEY_FORMAT_XML_SPACE_BEFORE_SELF_CLOSE] = formatting.xmlSpaceBeforeSelfClose
        preferences[KEY_FORMAT_ON_SAVE] = formatting.formatOnSave
    }

    companion object {
        private val KEY_THEME_MODE = stringPreferencesKey("pref_theme_mode")
        private val KEY_DYNAMIC_COLOR = booleanPreferencesKey("pref_dynamic_color")
        private val KEY_LANGUAGE = stringPreferencesKey("pref_language")
        private val KEY_EDITOR_FONT_SIZE_SP = intPreferencesKey("pref_editor_font_size_sp")
        private val KEY_WRAP_LINES = booleanPreferencesKey("pref_wrap_lines")
        private val KEY_TAB_SIZE = intPreferencesKey("pref_tab_size")
        private val KEY_SHOW_LINE_NUMBERS = booleanPreferencesKey("pref_show_line_numbers")
        private val KEY_HOME_GUIDE_DISMISSED = booleanPreferencesKey("pref_home_guide_dismissed")
        private val KEY_FORMAT_INDENT_STYLE = stringPreferencesKey("pref_format_indent_style")
        private val KEY_FORMAT_END_OF_LINE = stringPreferencesKey("pref_format_end_of_line")
        private val KEY_FORMAT_TRIM_TRAILING_WHITESPACE = booleanPreferencesKey("pref_format_trim_trailing_whitespace")
        private val KEY_FORMAT_INSERT_FINAL_NEWLINE = booleanPreferencesKey("pref_format_insert_final_newline")
        private val KEY_FORMAT_COLLAPSE_EMPTY_LINES = booleanPreferencesKey("pref_format_collapse_empty_lines")
        private val KEY_FORMAT_BRACKET_SPACING = booleanPreferencesKey("pref_format_bracket_spacing")
        private val KEY_FORMAT_BRACE_STYLE = stringPreferencesKey("pref_format_brace_style")
        private val KEY_FORMAT_SORT_JSON_KEYS = booleanPreferencesKey("pref_format_sort_json_keys")
        private val KEY_FORMAT_SQL_KEYWORD_CASE = stringPreferencesKey("pref_format_sql_keyword_case")
        private val KEY_FORMAT_XML_SPACE_BEFORE_SELF_CLOSE = booleanPreferencesKey("pref_format_xml_space_self_close")
        private val KEY_FORMAT_ON_SAVE = booleanPreferencesKey("pref_format_on_save")
    }
}

fun createUserPreferencesRepository(
    context: Context,
    dispatchers: DispatcherProvider = DefaultDispatcherProvider()
): UserPreferencesRepository = DefaultUserPreferencesRepository(context.fileWiseDataStore, dispatchers)
