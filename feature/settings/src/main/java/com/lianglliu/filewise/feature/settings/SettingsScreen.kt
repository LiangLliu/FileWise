package com.lianglliu.filewise.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.model.AppLanguage
import com.lianglliu.filewise.core.model.ThemeMode
import com.lianglliu.filewise.core.model.UserPreferences
import com.lianglliu.filewise.feature.settings.components.DefaultOpenerGuideSheet
import com.lianglliu.filewise.feature.settings.components.SettingsConfirmDialog
import com.lianglliu.filewise.feature.settings.components.SingleChoiceBottomSheet
import com.lianglliu.filewise.feature.settings.sections.aboutSection
import com.lianglliu.filewise.feature.settings.sections.appearanceSection
import com.lianglliu.filewise.feature.settings.sections.readingSection
import com.lianglliu.filewise.feature.settings.sections.tipsAndPrivacySection
import kotlinx.coroutines.launch

/**
 * 扁平化后的根设置页（Level 1）：
 * - Material 3 分组圆角卡片 + 内联主题分段选择 + 动态取色开关 + 实时代码字号步进器；
 * - 将原 3 层设置精简为 2 层（根设置 -> 代码格式化规则），由宿主通过 Shared-Axis X + 预测性返回驱动跳转。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    userPreferences: UserPreferences,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetEditorFontSizeSp: (Int) -> Unit,
    onSetWrapLines: (Boolean) -> Unit,
    onSetShowLineNumbers: (Boolean) -> Unit,
    onOpenFormatting: () -> Unit,
    onClearRecentFiles: (onComplete: () -> Unit) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current

    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    var showLanguageSheet by rememberSaveable { mutableStateOf(false) }
    var showGuideSheet by rememberSaveable { mutableStateOf(false) }

    val recentClearedMsg = stringResource(R.string.toast_recent_cleared)
    val appVersionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty().ifBlank { "1.0.0" }
    }

    if (showLanguageSheet) {
        SingleChoiceBottomSheet(
            title = stringResource(R.string.settings_language),
            options = listOf(
                AppLanguage.SYSTEM to stringResource(R.string.settings_language_system),
                AppLanguage.ENGLISH to stringResource(R.string.settings_language_en),
                AppLanguage.CHINESE to stringResource(R.string.settings_language_zh)
            ),
            selectedOption = userPreferences.language,
            onOptionSelected = {
                onSetLanguage(it)
                showLanguageSheet = false
            },
            onDismiss = { showLanguageSheet = false }
        )
    }

    if (showGuideSheet) {
        DefaultOpenerGuideSheet(onDismiss = { showGuideSheet = false })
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
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(recentClearedMsg)
                    }
                }
            },
            onDismiss = { showClearDialog = false }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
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
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
            ) {
                appearanceSection(
                    themeMode = userPreferences.themeMode,
                    dynamicColor = userPreferences.dynamicColor,
                    language = userPreferences.language,
                    onSetThemeMode = onSetThemeMode,
                    onSetDynamicColor = onSetDynamicColor,
                    onOpenLanguageSheet = { showLanguageSheet = true }
                )
                readingSection(
                    userPreferences = userPreferences,
                    onSetEditorFontSizeSp = onSetEditorFontSizeSp,
                    onSetShowLineNumbers = onSetShowLineNumbers,
                    onSetWrapLines = onSetWrapLines,
                    onOpenFormatting = onOpenFormatting
                )
                tipsAndPrivacySection(
                    onOpenDefaultOpenerGuide = { showGuideSheet = true },
                    onOpenClearDialog = { showClearDialog = true }
                )
                aboutSection(
                    versionName = appVersionName,
                    uriHandler = uriHandler
                )
            }
        }
    }
}
