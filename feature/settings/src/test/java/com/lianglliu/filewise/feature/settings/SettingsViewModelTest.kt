package com.lianglliu.filewise.feature.settings

import com.lianglliu.filewise.core.data.recent.RecentFilesRepository
import com.lianglliu.filewise.core.data.settings.UserPreferencesRepository
import com.lianglliu.filewise.core.model.RecentFileItem
import com.lianglliu.filewise.core.model.ThemeMode
import com.lianglliu.filewise.core.model.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class FakeUserPreferencesRepository : UserPreferencesRepository {
    private val _prefs = MutableStateFlow(UserPreferences())
    override val userPreferences: Flow<UserPreferences> = _prefs

    override suspend fun setThemeMode(mode: ThemeMode) {
        _prefs.value = _prefs.value.copy(themeMode = mode)
    }

    override suspend fun setDynamicColor(enabled: Boolean) {
        _prefs.value = _prefs.value.copy(dynamicColor = enabled)
    }

    override suspend fun setLanguage(language: com.lianglliu.filewise.core.model.AppLanguage) {
        _prefs.value = _prefs.value.copy(language = language)
    }

    override suspend fun setEditorFontSizeSp(sizeSp: Int) {
        _prefs.value = _prefs.value.copy(editorFontSizeSp = sizeSp)
    }

    override suspend fun setWrapLines(wrap: Boolean) {
        _prefs.value = _prefs.value.copy(wrapLines = wrap)
    }

    override suspend fun setTabSize(tabSize: Int) {
        _prefs.value = _prefs.value.copy(tabSize = tabSize)
    }

    override suspend fun setShowLineNumbers(show: Boolean) {
        _prefs.value = _prefs.value.copy(showLineNumbers = show)
    }

    override suspend fun setHomeGuideDismissed(dismissed: Boolean) {
        _prefs.value = _prefs.value.copy(homeGuideDismissed = dismissed)
    }

    override suspend fun setFormattingPreferences(formatting: com.lianglliu.filewise.core.model.FormattingPreferences) {
        _prefs.value = _prefs.value.copy(formatting = formatting, tabSize = formatting.tabSize)
    }
}

class FakeRecentFilesRepository : RecentFilesRepository {
    private val _files = MutableStateFlow<List<RecentFileItem>>(emptyList())
    override val recentFiles: Flow<List<RecentFileItem>> = _files
    var clearAllCalled = false

    override suspend fun addRecent(item: RecentFileItem) {}
    override suspend fun removeRecent(uriString: String) {}
    override suspend fun clearAll() {
        clearAllCalled = true
        _files.value = emptyList()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun setThemeMode_updatesState() = runTest(testDispatcher) {
        val fakePrefs = FakeUserPreferencesRepository()
        val fakeRecent = FakeRecentFilesRepository()

        val vm = SettingsViewModel(fakePrefs, fakeRecent)
        val job = backgroundScope.launch(testDispatcher) {
            vm.userPreferences.collect()
        }

        advanceUntilIdle()
        assertEquals(ThemeMode.SYSTEM, vm.userPreferences.value.themeMode)

        vm.setThemeMode(ThemeMode.DARK)
        advanceUntilIdle()

        assertEquals(ThemeMode.DARK, vm.userPreferences.value.themeMode)
        job.cancel()
    }

    @Test
    fun setLanguage_updatesPreference() = runTest(testDispatcher) {
        val fakePrefs = FakeUserPreferencesRepository()
        val fakeRecent = FakeRecentFilesRepository()

        val vm = SettingsViewModel(fakePrefs, fakeRecent)
        val job = backgroundScope.launch(testDispatcher) {
            vm.userPreferences.collect()
        }

        advanceUntilIdle()
        assertEquals(com.lianglliu.filewise.core.model.AppLanguage.SYSTEM, vm.userPreferences.value.language)

        vm.setLanguage(com.lianglliu.filewise.core.model.AppLanguage.CHINESE)
        advanceUntilIdle()

        assertEquals(com.lianglliu.filewise.core.model.AppLanguage.CHINESE, vm.userPreferences.value.language)
        job.cancel()
    }

    @Test
    fun setEditorPreferences_updatesState() = runTest(testDispatcher) {
        val fakePrefs = FakeUserPreferencesRepository()
        val fakeRecent = FakeRecentFilesRepository()

        val vm = SettingsViewModel(fakePrefs, fakeRecent)
        val job = backgroundScope.launch(testDispatcher) {
            vm.userPreferences.collect()
        }

        advanceUntilIdle()
        assertEquals(true, vm.userPreferences.value.showLineNumbers)
        assertEquals(true, vm.userPreferences.value.wrapLines)
        assertEquals(2, vm.userPreferences.value.tabSize)

        vm.setShowLineNumbers(false)
        vm.setWrapLines(false)
        vm.setTabSize(4)
        vm.setDynamicColor(false)
        vm.setEditorFontSizeSp(16)
        vm.setHomeGuideDismissed(true)
        advanceUntilIdle()

        assertEquals(false, vm.userPreferences.value.showLineNumbers)
        assertEquals(false, vm.userPreferences.value.wrapLines)
        assertEquals(4, vm.userPreferences.value.tabSize)
        assertEquals(false, vm.userPreferences.value.dynamicColor)
        assertEquals(16, vm.userPreferences.value.editorFontSizeSp)
        assertEquals(true, vm.userPreferences.value.homeGuideDismissed)
        job.cancel()
    }

    @Test
    fun clearRecentFiles_callsRepositoryClearAll() = runTest(testDispatcher) {
        val fakePrefs = FakeUserPreferencesRepository()
        val fakeRecent = FakeRecentFilesRepository()

        val vm = SettingsViewModel(fakePrefs, fakeRecent)
        vm.clearRecentFiles()
        advanceUntilIdle()

        assertEquals(true, fakeRecent.clearAllCalled)
    }

    @Test
    fun setFormattingPreferences_updatesState() = runTest(testDispatcher) {
        val fakePrefs = FakeUserPreferencesRepository()
        val fakeRecent = FakeRecentFilesRepository()

        val vm = SettingsViewModel(fakePrefs, fakeRecent)
        val job = backgroundScope.launch(testDispatcher) {
            vm.userPreferences.collect()
        }

        advanceUntilIdle()
        assertEquals(com.lianglliu.filewise.core.model.IndentStyle.SPACES, vm.userPreferences.value.formatting.indentStyle)

        val updated = com.lianglliu.filewise.core.model.FormattingPreferences(
            indentStyle = com.lianglliu.filewise.core.model.IndentStyle.TABS,
            tabSize = 4,
            sortJsonKeys = true
        )
        vm.setFormattingPreferences(updated)
        advanceUntilIdle()

        assertEquals(com.lianglliu.filewise.core.model.IndentStyle.TABS, vm.userPreferences.value.formatting.indentStyle)
        assertEquals(4, vm.userPreferences.value.formatting.tabSize)
        assertEquals(true, vm.userPreferences.value.formatting.sortJsonKeys)
        job.cancel()
    }
}
