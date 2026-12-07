package com.lianglliu.filewise.feature.settings

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.model.AppLanguage
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.model.ThemeMode
import com.lianglliu.filewise.core.model.UserPreferences
import com.lianglliu.filewise.feature.settings.components.SettingsConfirmDialog
import com.lianglliu.filewise.feature.settings.components.SingleChoiceDialog
import com.lianglliu.filewise.feature.settings.sections.aboutSection
import com.lianglliu.filewise.feature.settings.sections.appearanceSection
import com.lianglliu.filewise.feature.settings.sections.privacySection
import com.lianglliu.filewise.feature.settings.sections.viewersSection

/**
 * Main Settings screen coordinating global preferences and multi-level viewer sub-settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    userPreferences: UserPreferences,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetWrapLines: (Boolean) -> Unit,
    onSetTabSize: (Int) -> Unit,
    onSetShowLineNumbers: (Boolean) -> Unit,
    onClearRecentFiles: (onComplete: () -> Unit) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSetFormattingPreferences: (FormattingPreferences) -> Unit = {}
) {
    var currentSubScreen by rememberSaveable { mutableStateOf<String?>(null) }
    val rootListState = rememberLazyListState()

    // Multi-level sub-screen routing (preserving rootListState across sub-screen roundtrips)
    when (currentSubScreen) {
        "text_editor" -> {
            BackHandler { currentSubScreen = null }
            TextEditorSettingsScreen(
                showLineNumbers = userPreferences.showLineNumbers,
                onSetShowLineNumbers = onSetShowLineNumbers,
                wrapLines = userPreferences.wrapLines,
                onSetWrapLines = onSetWrapLines,
                formatting = userPreferences.formatting,
                onOpenFormatting = { currentSubScreen = "formatting" },
                onBack = { currentSubScreen = null },
                modifier = modifier
            )
            return
        }
        "formatting" -> {
            BackHandler { currentSubScreen = "text_editor" }
            FormattingSettingsScreen(
                formatting = userPreferences.formatting,
                onUpdateFormatting = { updated ->
                    // setFormattingPreferences 内部已同步写入 KEY_TAB_SIZE，无需并发双写
                    onSetFormattingPreferences(updated)
                },
                onBack = { currentSubScreen = "text_editor" },
                modifier = modifier
            )
            return
        }
    }

    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    var showThemeDialog by rememberSaveable { mutableStateOf(false) }
    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val recentClearedToast = stringResource(R.string.toast_recent_cleared)
    val appVersionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "1.0.0" }
    }

    if (showThemeDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.settings_theme),
            options = listOf(
                ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                ThemeMode.DARK to stringResource(R.string.settings_theme_dark)
            ),
            selectedOption = userPreferences.themeMode,
            onOptionSelected = {
                onSetThemeMode(it)
                showThemeDialog = false
            },
            onDismiss = { showThemeDialog = false }
        )
    }

    if (showLanguageDialog) {
        SingleChoiceDialog(
            title = stringResource(R.string.settings_language),
            options = listOf(
                AppLanguage.SYSTEM to stringResource(R.string.settings_language_system),
                AppLanguage.ENGLISH to stringResource(R.string.settings_language_en),
                AppLanguage.CHINESE to stringResource(R.string.settings_language_zh)
            ),
            selectedOption = userPreferences.language,
            onOptionSelected = {
                onSetLanguage(it)
                showLanguageDialog = false
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showClearDialog) {
        SettingsConfirmDialog(
            title = stringResource(R.string.settings_clear_dialog_title),
            message = stringResource(R.string.settings_clear_dialog_msg),
            confirmText = stringResource(R.string.settings_clear_dialog_confirm),
            isDestructive = true,
            onConfirm = {
                showClearDialog = false
                onClearRecentFiles {
                    Toast.makeText(context, recentClearedToast, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { showClearDialog = false }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back)
                        )
                    }
                }
            )
        },
        modifier = modifier
    ) { innerPadding ->
        LazyColumn(
            state = rootListState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            appearanceSection(
                themeMode = userPreferences.themeMode,
                language = userPreferences.language,
                onOpenThemeDialog = { showThemeDialog = true },
                onOpenLanguageDialog = { showLanguageDialog = true }
            )
            viewersSection(
                userPreferences = userPreferences,
                onOpenTextSettings = { currentSubScreen = "text_editor" }
            )
            privacySection(
                onOpenClearDialog = { showClearDialog = true }
            )
            aboutSection(
                versionName = appVersionName,
                uriHandler = uriHandler
            )
        }
    }
}
