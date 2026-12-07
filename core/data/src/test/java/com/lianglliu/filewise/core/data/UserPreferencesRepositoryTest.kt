package com.lianglliu.filewise.core.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.data.settings.DefaultUserPreferencesRepository
import com.lianglliu.filewise.core.model.AppLanguage
import com.lianglliu.filewise.core.model.ThemeMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class UserPreferencesRepositoryTest {

    @get:Rule
    val tmpFolder = TemporaryFolder()

    private fun createRepository(testScope: TestScope, dispatcher: CoroutineDispatcher): DefaultUserPreferencesRepository {
        val testFile = tmpFolder.newFile("test_user_prefs.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { testFile }
        )
        val testDispatchers = object : DispatcherProvider {
            override val default = dispatcher
            override val io = dispatcher
            override val main = dispatcher
        }
        return DefaultUserPreferencesRepository(dataStore, testDispatchers)
    }

    @Test
    fun defaultPreferences_whenEmpty_hasExpectedDefaults() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = createRepository(this, dispatcher)

        val prefs = repo.userPreferences.first()
        assertEquals(ThemeMode.SYSTEM, prefs.themeMode)
        assertTrue(prefs.dynamicColor)
        assertEquals(AppLanguage.SYSTEM, prefs.language)
        assertEquals(13, prefs.editorFontSizeSp)
        assertTrue(prefs.wrapLines)
        assertEquals(2, prefs.tabSize)
        assertTrue(prefs.showLineNumbers)
        assertFalse(prefs.homeGuideDismissed)
    }

    @Test
    fun setDisplayAndGuidePreferences_persistAndClampCorrectly() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = createRepository(this, dispatcher)

        repo.setDynamicColor(false)
        assertFalse(repo.userPreferences.first().dynamicColor)

        repo.setEditorFontSizeSp(16)
        assertEquals(16, repo.userPreferences.first().editorFontSizeSp)

        repo.setEditorFontSizeSp(99)
        assertEquals(18, repo.userPreferences.first().editorFontSizeSp)

        repo.setEditorFontSizeSp(4)
        assertEquals(11, repo.userPreferences.first().editorFontSizeSp)

        repo.setHomeGuideDismissed(true)
        assertTrue(repo.userPreferences.first().homeGuideDismissed)
    }

    @Test
    fun setThemeMode_persistsAndEmitsNewValue() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = createRepository(this, dispatcher)

        repo.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, repo.userPreferences.first().themeMode)

        repo.setThemeMode(ThemeMode.LIGHT)
        assertEquals(ThemeMode.LIGHT, repo.userPreferences.first().themeMode)
    }

    @Test
    fun setLanguage_persistsAndEmitsNewValue() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = createRepository(this, dispatcher)

        repo.setLanguage(AppLanguage.CHINESE)
        assertEquals(AppLanguage.CHINESE, repo.userPreferences.first().language)

        repo.setLanguage(AppLanguage.ENGLISH)
        assertEquals(AppLanguage.ENGLISH, repo.userPreferences.first().language)
    }

    @Test
    fun setWrapLines_persistsAndEmitsNewValue() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = createRepository(this, dispatcher)

        repo.setWrapLines(false)
        assertFalse(repo.userPreferences.first().wrapLines)

        repo.setWrapLines(true)
        assertTrue(repo.userPreferences.first().wrapLines)
    }

    @Test
    fun setTabSize_clampsBetweenOneAndEight() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = createRepository(this, dispatcher)

        repo.setTabSize(4)
        assertEquals(4, repo.userPreferences.first().tabSize)

        repo.setTabSize(8)
        assertEquals(8, repo.userPreferences.first().tabSize)

        repo.setTabSize(16) // Should be clamped to 8
        assertEquals(8, repo.userPreferences.first().tabSize)

        repo.setTabSize(0) // Should be clamped to 1
        assertEquals(1, repo.userPreferences.first().tabSize)
    }

    @Test
    fun setShowLineNumbers_persistsAndEmitsNewValue() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = createRepository(this, dispatcher)

        repo.setShowLineNumbers(false)
        assertFalse(repo.userPreferences.first().showLineNumbers)

        repo.setShowLineNumbers(true)
        assertTrue(repo.userPreferences.first().showLineNumbers)
    }

    @Test
    fun corruptedEnumStrings_fallBackToDefaultsSafely() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val testFile = tmpFolder.newFile("corrupt_user_prefs.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = this,
            produceFile = { testFile }
        )
        val testDispatchers = object : DispatcherProvider {
            override val default = dispatcher
            override val io = dispatcher
            override val main = dispatcher
        }

        // Manually write unrecognized enum values and out-of-range numeric values into dataStore
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("pref_theme_mode")] = "NON_EXISTENT_MODE"
            prefs[stringPreferencesKey("pref_language")] = "NON_EXISTENT_LANG"
            prefs[stringPreferencesKey("pref_format_indent_style")] = "BAD_INDENT"
            prefs[stringPreferencesKey("pref_format_end_of_line")] = "BAD_EOL"
            prefs[stringPreferencesKey("pref_format_brace_style")] = "BAD_BRACE"
            prefs[stringPreferencesKey("pref_format_sql_keyword_case")] = "BAD_SQL"
            prefs[intPreferencesKey("pref_editor_font_size_sp")] = 999
            prefs[intPreferencesKey("pref_tab_size")] = -5
        }

        val repo = DefaultUserPreferencesRepository(dataStore, testDispatchers)
        val prefs = repo.userPreferences.first()

        assertEquals(ThemeMode.SYSTEM, prefs.themeMode)
        assertEquals(AppLanguage.SYSTEM, prefs.language)
        assertEquals(com.lianglliu.filewise.core.model.IndentStyle.SPACES, prefs.formatting.indentStyle)
        assertEquals(com.lianglliu.filewise.core.model.EndOfLine.LF, prefs.formatting.endOfLine)
        assertEquals(com.lianglliu.filewise.core.model.BraceStyle.SAME_LINE, prefs.formatting.braceStyle)
        assertEquals(com.lianglliu.filewise.core.model.SqlKeywordCase.UPPERCASE, prefs.formatting.sqlKeywordCase)
        assertEquals(18, prefs.editorFontSizeSp)
        assertEquals(1, prefs.tabSize)
        assertEquals(1, prefs.formatting.tabSize)
    }

    @Test
    fun updateFormattingPreferences_appliesAtomicTransformsWithoutClobbering() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = createRepository(this, dispatcher)

        repo.updateFormattingPreferences { it.copy(sortJsonKeys = true) }
        repo.updateFormattingPreferences { it.copy(formatOnSave = true, tabSize = 99) }

        val formatting = repo.userPreferences.first().formatting
        assertTrue(formatting.sortJsonKeys)
        assertTrue(formatting.formatOnSave)
        assertEquals(8, formatting.tabSize)
    }

    @Test
    fun setFormattingPreferences_persistsAndEmitsNewValues() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repo = createRepository(this, dispatcher)

        val updated = com.lianglliu.filewise.core.model.FormattingPreferences(
            indentStyle = com.lianglliu.filewise.core.model.IndentStyle.TABS,
            tabSize = 4,
            endOfLine = com.lianglliu.filewise.core.model.EndOfLine.CRLF,
            trimTrailingWhitespace = false,
            insertFinalNewline = true,
            collapseEmptyLines = false,
            bracketSpacing = false,
            braceStyle = com.lianglliu.filewise.core.model.BraceStyle.NEW_LINE,
            sortJsonKeys = true,
            sqlKeywordCase = com.lianglliu.filewise.core.model.SqlKeywordCase.LOWERCASE,
            xmlSpaceBeforeSelfClose = false,
            formatOnSave = true
        )
        repo.setFormattingPreferences(updated)

        val result = repo.userPreferences.first().formatting
        assertEquals(com.lianglliu.filewise.core.model.IndentStyle.TABS, result.indentStyle)
        assertEquals(4, result.tabSize)
        assertEquals(com.lianglliu.filewise.core.model.EndOfLine.CRLF, result.endOfLine)
        assertFalse(result.trimTrailingWhitespace)
        assertTrue(result.insertFinalNewline)
        assertFalse(result.collapseEmptyLines)
        assertFalse(result.bracketSpacing)
        assertEquals(com.lianglliu.filewise.core.model.BraceStyle.NEW_LINE, result.braceStyle)
        assertTrue(result.sortJsonKeys)
        assertEquals(com.lianglliu.filewise.core.model.SqlKeywordCase.LOWERCASE, result.sqlKeywordCase)
        assertFalse(result.xmlSpaceBeforeSelfClose)
        assertTrue(result.formatOnSave)
        assertEquals(4, repo.userPreferences.first().tabSize)
    }
}
