package com.lianglliu.filewise.feature.settings.sections

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.components.FwCardDivider
import com.lianglliu.filewise.core.designsystem.components.FwGroupedCard
import com.lianglliu.filewise.core.designsystem.icons.FwIcons
import com.lianglliu.filewise.core.designsystem.theme.editorCodeTextStyle
import com.lianglliu.filewise.core.model.AppLanguage
import com.lianglliu.filewise.core.model.EndOfLine
import com.lianglliu.filewise.core.model.IndentStyle
import com.lianglliu.filewise.core.model.ThemeMode
import com.lianglliu.filewise.core.model.UserPreferences
import com.lianglliu.filewise.feature.settings.components.SettingsClickableItem
import com.lianglliu.filewise.feature.settings.components.SettingsInfoItem
import com.lianglliu.filewise.feature.settings.components.SettingsSectionHeader
import com.lianglliu.filewise.feature.settings.components.SettingsSegmentedItem
import com.lianglliu.filewise.feature.settings.components.SettingsSwitchItem

fun LazyListScope.appearanceSection(
    themeMode: ThemeMode,
    dynamicColor: Boolean,
    language: AppLanguage,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onOpenLanguageSheet: () -> Unit
) {
    item(key = "header_appearance") {
        SettingsSectionHeader(stringResource(R.string.settings_section_appearance))
    }
    item(key = "card_appearance") {
        FwGroupedCard {
            SettingsSegmentedItem(
                headline = stringResource(R.string.settings_theme),
                icon = FwIcons.DarkMode,
                options = listOf(
                    ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
                    ThemeMode.LIGHT to stringResource(R.string.settings_theme_light),
                    ThemeMode.DARK to stringResource(R.string.settings_theme_dark)
                ),
                selectedOption = themeMode,
                onOptionSelected = onSetThemeMode
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                FwCardDivider()
                SettingsSwitchItem(
                    headline = stringResource(R.string.settings_dynamic_color),
                    supporting = stringResource(R.string.settings_dynamic_color_desc),
                    icon = FwIcons.Palette,
                    checked = dynamicColor,
                    onCheckedChange = onSetDynamicColor
                )
            }

            FwCardDivider()
            val languageDesc = when (language) {
                AppLanguage.SYSTEM -> stringResource(R.string.settings_language_system)
                AppLanguage.ENGLISH -> stringResource(R.string.settings_language_en)
                AppLanguage.CHINESE -> stringResource(R.string.settings_language_zh)
            }
            SettingsClickableItem(
                headline = stringResource(R.string.settings_language),
                supporting = languageDesc,
                icon = FwIcons.Language,
                trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                onClick = onOpenLanguageSheet
            )
        }
    }
}

fun LazyListScope.readingSection(
    userPreferences: UserPreferences,
    onSetEditorFontSizeSp: (Int) -> Unit,
    onSetShowLineNumbers: (Boolean) -> Unit,
    onSetWrapLines: (Boolean) -> Unit,
    onOpenFormatting: () -> Unit
) {
    item(key = "header_reading") {
        SettingsSectionHeader(stringResource(R.string.settings_section_reading))
    }
    item(key = "card_reading") {
        FwGroupedCard {
            FontSizeSettingRow(
                fontSizeSp = userPreferences.editorFontSizeSp,
                onFontSizeChange = onSetEditorFontSizeSp
            )
            FwCardDivider()
            SettingsSwitchItem(
                headline = stringResource(R.string.settings_line_numbers),
                supporting = stringResource(R.string.settings_line_numbers_desc),
                icon = FwIcons.FormatListNumbered,
                checked = userPreferences.showLineNumbers,
                onCheckedChange = onSetShowLineNumbers
            )
            FwCardDivider()
            SettingsSwitchItem(
                headline = stringResource(R.string.settings_wrap_lines),
                supporting = stringResource(R.string.settings_wrap_lines_desc),
                icon = FwIcons.WrapText,
                checked = userPreferences.wrapLines,
                onCheckedChange = onSetWrapLines
            )
            FwCardDivider()

            val formatting = userPreferences.formatting
            val indentDesc = when (formatting.indentStyle) {
                IndentStyle.SPACES -> pluralStringResource(
                    R.plurals.formatting_tab_size_desc,
                    formatting.tabSize,
                    formatting.tabSize
                )
                IndentStyle.TABS -> stringResource(R.string.formatting_indent_style_tabs)
            }
            val eolDesc = when (formatting.endOfLine) {
                EndOfLine.LF -> stringResource(R.string.formatting_eol_short_lf)
                EndOfLine.CRLF -> stringResource(R.string.formatting_eol_short_crlf)
                EndOfLine.PRESERVE -> stringResource(R.string.formatting_eol_short_preserve)
            }
            val cleanupDesc = if (formatting.trimTrailingWhitespace) {
                stringResource(R.string.formatting_trim_trailing)
            } else {
                stringResource(R.string.formatting_trim_off)
            }

            SettingsClickableItem(
                headline = stringResource(R.string.settings_formatting_title),
                supporting = stringResource(R.string.settings_formatting_summary, indentDesc, eolDesc, cleanupDesc),
                icon = FwIcons.Code,
                trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                onClick = onOpenFormatting
            )
        }
    }
}

@Composable
private fun FontSizeSettingRow(
    fontSizeSp: Int,
    onFontSizeChange: (Int) -> Unit
) {
    val stops = UserPreferences.EDITOR_FONT_SIZE_STOPS
    val prevStop = stops.lastOrNull { it < fontSizeSp }
    val nextStop = stops.firstOrNull { it > fontSizeSp }
    val decreaseDesc = stringResource(R.string.action_decrease_font_size)
    val increaseDesc = stringResource(R.string.action_increase_font_size)

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = FwIcons.TextFields,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    text = stringResource(R.string.settings_font_size),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FilledTonalIconButton(
                    onClick = { prevStop?.let(onFontSizeChange) },
                    enabled = prevStop != null,
                    modifier = Modifier.semantics { contentDescription = decreaseDesc }
                ) {
                    Text("A-", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "${fontSizeSp}sp",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(min = 42.dp)
                )
                FilledTonalIconButton(
                    onClick = { nextStop?.let(onFontSizeChange) },
                    enabled = nextStop != null,
                    modifier = Modifier.semantics { contentDescription = increaseDesc }
                ) {
                    Text("A+", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.settings_font_size_sample, fontSizeSp),
                style = editorCodeTextStyle(fontSizeSp),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }
}

fun LazyListScope.tipsAndPrivacySection(
    onOpenDefaultOpenerGuide: () -> Unit,
    onOpenClearDialog: () -> Unit
) {
    item(key = "header_tips_privacy") {
        SettingsSectionHeader(stringResource(R.string.settings_section_tips_privacy))
    }
    item(key = "card_tips_privacy") {
        FwGroupedCard {
            SettingsClickableItem(
                headline = stringResource(R.string.settings_default_opener),
                supporting = stringResource(R.string.settings_default_opener_desc),
                icon = FwIcons.HelpOutline,
                trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                onClick = onOpenDefaultOpenerGuide
            )
            FwCardDivider()
            SettingsClickableItem(
                headline = stringResource(R.string.settings_clear_recent),
                supporting = stringResource(R.string.settings_clear_recent_desc),
                icon = FwIcons.DeleteOutline,
                isDestructive = true,
                onClick = onOpenClearDialog
            )
        }
    }
}

fun LazyListScope.aboutSection(
    versionName: String,
    uriHandler: UriHandler
) {
    item(key = "header_about") {
        SettingsSectionHeader(stringResource(R.string.settings_section_about))
    }
    item(key = "card_about") {
        FwGroupedCard {
            SettingsInfoItem(
                headline = stringResource(R.string.app_name),
                supporting = stringResource(R.string.settings_about_desc, versionName),
                icon = Icons.Default.Info
            )
            FwCardDivider()
            SettingsClickableItem(
                headline = stringResource(R.string.settings_github),
                supporting = stringResource(R.string.settings_github_desc),
                icon = FwIcons.Code,
                trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                onClick = { try { uriHandler.openUri("https://github.com/LiangLliu/FileWise") } catch (_: Throwable) {} }
            )
            FwCardDivider()
            SettingsClickableItem(
                headline = stringResource(R.string.settings_privacy_policy),
                supporting = stringResource(R.string.settings_privacy_policy_desc),
                icon = FwIcons.Security,
                trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                onClick = { try { uriHandler.openUri("https://lianglliu.github.io/FileWise/privacy-policy.html") } catch (_: Throwable) {} }
            )
            FwCardDivider()
            SettingsClickableItem(
                headline = stringResource(R.string.settings_license),
                supporting = stringResource(R.string.settings_license_desc),
                icon = FwIcons.Description,
                trailingIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                onClick = { try { uriHandler.openUri("https://github.com/LiangLliu/FileWise/blob/master/LICENSE") } catch (_: Throwable) {} }
            )
        }
    }
}
