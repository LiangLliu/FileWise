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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val recentFilesRepository: RecentFilesRepository
) : ViewModel() {

    val userPreferences: StateFlow<UserPreferences> = userPreferencesRepository.userPreferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    /**
     * 与 Android 13+ 系统“每应用语言”设置对齐：若用户在系统设置中更改了 FileWise 语言，
     * 同步回 DataStore，避免设置页仍显示旧选项。
     */
    fun syncSystemLanguage() {
        viewModelScope.launch {
            try {
                val appLocales = AppCompatDelegate.getApplicationLocales()
                val detected = if (appLocales.isEmpty) {
                    AppLanguage.SYSTEM
                } else {
                    val tag = appLocales.toLanguageTags()
                    when {
                        tag.startsWith("zh", ignoreCase = true) -> AppLanguage.CHINESE
                        tag.startsWith("en", ignoreCase = true) -> AppLanguage.ENGLISH
                        else -> AppLanguage.SYSTEM
                    }
                }
                val stored = userPreferencesRepository.userPreferences.first().language
                if (stored != detected) {
                    userPreferencesRepository.setLanguage(detected)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // JVM 单测环境下 AppCompatDelegate 不可用，忽略同步
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            safeLaunch { userPreferencesRepository.setThemeMode(mode) }
        }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            safeLaunch { userPreferencesRepository.setDynamicColor(enabled) }
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch {
            safeLaunch {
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

    fun setEditorFontSizeSp(sizeSp: Int) {
        viewModelScope.launch {
            safeLaunch { userPreferencesRepository.setEditorFontSizeSp(sizeSp) }
        }
    }

    fun setWrapLines(wrap: Boolean) {
        viewModelScope.launch {
            safeLaunch { userPreferencesRepository.setWrapLines(wrap) }
        }
    }

    fun setTabSize(tabSize: Int) {
        viewModelScope.launch {
            safeLaunch { userPreferencesRepository.setTabSize(tabSize) }
        }
    }

    fun setShowLineNumbers(show: Boolean) {
        viewModelScope.launch {
            safeLaunch { userPreferencesRepository.setShowLineNumbers(show) }
        }
    }

    fun setHomeGuideDismissed(dismissed: Boolean) {
        viewModelScope.launch {
            safeLaunch { userPreferencesRepository.setHomeGuideDismissed(dismissed) }
        }
    }

    fun setFormattingPreferences(formatting: FormattingPreferences) {
        viewModelScope.launch {
            safeLaunch { userPreferencesRepository.setFormattingPreferences(formatting) }
        }
    }

    fun updateFormattingPreferences(transform: (FormattingPreferences) -> FormattingPreferences) {
        viewModelScope.launch {
            safeLaunch { userPreferencesRepository.updateFormattingPreferences(transform) }
        }
    }

    fun clearRecentFiles(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            safeLaunch {
                recentFilesRepository.clearAll()
                onComplete()
            }
        }
    }

    private suspend inline fun safeLaunch(block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
    }

    companion object {
        fun provideFactory(
            userPreferencesRepository: UserPreferencesRepository,
            recentFilesRepository: RecentFilesRepository
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(SettingsViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return SettingsViewModel(userPreferencesRepository, recentFilesRepository) as T
            }
        }
    }
}
