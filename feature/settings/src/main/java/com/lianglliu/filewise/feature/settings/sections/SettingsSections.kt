package com.lianglliu.filewise.feature.settings.sections

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.model.AppLanguage
import com.lianglliu.filewise.core.model.IndentStyle
import com.lianglliu.filewise.core.model.ThemeMode
import com.lianglliu.filewise.core.model.UserPreferences
import com.lianglliu.filewise.feature.settings.components.SettingsClickableItem
import com.lianglliu.filewise.feature.settings.components.SettingsSectionHeader

fun LazyListScope.appearanceSection(
    themeMode: ThemeMode,
    language: AppLanguage,
    onOpenThemeDialog: () -> Unit,
    onOpenLanguageDialog: () -> Unit
) {
    item {
        SettingsSectionHeader(stringResource(R.string.settings_section_appearance))
    }
    item {
        val themeDesc = when (themeMode) {
            ThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system)
            ThemeMode.LIGHT -> stringResource(R.string.settings_theme_light)
            ThemeMode.DARK -> stringResource(R.string.settings_theme_dark)
        }
        SettingsClickableItem(
            headline = stringResource(R.string.settings_theme),
            supporting = themeDesc,
            icon = Icons.Default.DarkMode,
            onClick = onOpenThemeDialog
        )
    }
    item {
        val languageDesc = when (language) {
            AppLanguage.SYSTEM -> stringResource(R.string.settings_language_system)
            AppLanguage.ENGLISH -> stringResource(R.string.settings_language_en)
            AppLanguage.CHINESE -> stringResource(R.string.settings_language_zh)
        }
        SettingsClickableItem(
            headline = stringResource(R.string.settings_language),
            supporting = languageDesc,
            icon = Icons.Default.Language,
            onClick = onOpenLanguageDialog
        )
    }
}

fun LazyListScope.viewersSection(
    userPreferences: UserPreferences,
    onOpenTextSettings: () -> Unit
) {
    item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
    item {
        SettingsSectionHeader(stringResource(R.string.settings_section_viewers))
    }
    item {
        val lineNumbersText = if (userPreferences.showLineNumbers) {
            stringResource(R.string.settings_line_numbers)
        } else null
        val wrapText = if (userPreferences.wrapLines) {
            stringResource(R.string.settings_wrap_lines)
        } else null
        val indentDesc = when (userPreferences.formatting.indentStyle) {
            IndentStyle.SPACES -> stringResource(R.string.formatting_tab_size_desc, userPreferences.formatting.tabSize)
            IndentStyle.TABS -> stringResource(R.string.formatting_indent_style_tabs)
        }
        val summary = listOfNotNull(lineNumbersText, wrapText, indentDesc).joinToString(" · ")

        SettingsClickableItem(
            headline = stringResource(R.string.settings_viewer_text_title),
            supporting = summary.ifBlank { stringResource(R.string.settings_viewer_text_desc) },
            icon = Icons.Default.Code,
            trailingIcon = Icons.AutoMirrored.Filled.ArrowForward,
            onClick = onOpenTextSettings
        )
    }
}

fun LazyListScope.privacySection(
    onOpenClearDialog: () -> Unit
) {
    item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
    item {
        SettingsSectionHeader(stringResource(R.string.settings_section_privacy))
    }
    item {
        SettingsClickableItem(
            headline = stringResource(R.string.settings_clear_recent),
            supporting = stringResource(R.string.settings_clear_recent_desc),
            icon = Icons.Default.DeleteOutline,
            onClick = onOpenClearDialog
        )
    }
}

fun LazyListScope.aboutSection(
    uriHandler: UriHandler
) {
    item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
    item {
        SettingsSectionHeader(stringResource(R.string.settings_section_about))
    }
    item {
        SettingsClickableItem(
            headline = stringResource(R.string.app_name),
            supporting = stringResource(R.string.settings_about_desc),
            icon = Icons.Default.Info,
            onClick = {}
        )
    }
    item {
        SettingsClickableItem(
            headline = stringResource(R.string.settings_github),
            supporting = stringResource(R.string.settings_github_desc),
            icon = Icons.Default.Code,
            onClick = { runCatching { uriHandler.openUri("https://github.com/LiangLliu/FileWise") } }
        )
    }
    item {
        SettingsClickableItem(
            headline = stringResource(R.string.settings_privacy_policy),
            supporting = stringResource(R.string.settings_privacy_policy_desc),
            icon = Icons.Default.Security,
            onClick = { runCatching { uriHandler.openUri("https://lianglliu.github.io/FileWise/privacy-policy.html") } }
        )
    }
    item {
        SettingsClickableItem(
            headline = stringResource(R.string.settings_license),
            supporting = stringResource(R.string.settings_license_desc),
            icon = Icons.Default.Description,
            onClick = { runCatching { uriHandler.openUri("https://github.com/LiangLliu/FileWise/blob/master/LICENSE") } }
        )
    }
}
