package com.lianglliu.filewise.feature.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lianglliu.filewise.core.data.recent.RecentFilesRepository
import com.lianglliu.filewise.core.data.settings.UserPreferencesRepository
import com.lianglliu.filewise.core.model.AppLanguage
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.model.ThemeMode
import com.lianglliu.filewise.core.model.UserPreferences
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val recentFilesRepository: RecentFilesRepository
) : ViewModel() {

    val userPreferences: StateFlow<UserPreferences> = userPreferencesRepository.userPreferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            runCatching { userPreferencesRepository.setThemeMode(mode) }
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            runCatching {
                userPreferencesRepository.setLanguage(language)
                val locales = if (language.tag.isEmpty()) {
                    LocaleListCompat.getEmptyLocaleList()
                } else {
                    LocaleListCompat.forLanguageTags(language.tag)
                }
                AppCompatDelegate.setApplicationLocales(locales)
            }
        }
    }

    fun setWrapLines(wrap: Boolean) {
        viewModelScope.launch {
            runCatching { userPreferencesRepository.setWrapLines(wrap) }
        }
    }

    fun setTabSize(tabSize: Int) {
        viewModelScope.launch {
            runCatching { userPreferencesRepository.setTabSize(tabSize) }
        }
    }

    fun setShowLineNumbers(show: Boolean) {
        viewModelScope.launch {
            runCatching { userPreferencesRepository.setShowLineNumbers(show) }
        }
    }

    fun setFormattingPreferences(formatting: FormattingPreferences) {
        viewModelScope.launch {
            runCatching { userPreferencesRepository.setFormattingPreferences(formatting) }
        }
    }

    fun clearRecentFiles() {
        viewModelScope.launch {
            runCatching { recentFilesRepository.clearAll() }
        }
    }

    companion object {
        fun provideFactory(
            userPreferencesRepository: UserPreferencesRepository,
            recentFilesRepository: RecentFilesRepository
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return SettingsViewModel(userPreferencesRepository, recentFilesRepository) as T
            }
        }
    }
}
