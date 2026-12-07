package com.lianglliu.filewise.feature.settings

import com.lianglliu.filewise.core.designsystem.icons.FwIcons
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.model.EndOfLine
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.model.IndentStyle
import com.lianglliu.filewise.feature.settings.components.SettingsClickableItem
import com.lianglliu.filewise.feature.settings.components.SettingsSectionHeader
import com.lianglliu.filewise.feature.settings.components.SettingsSwitchItem

/**
 * Dedicated settings screen for text and code files viewing, editing, and formatting.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TextEditorSettingsScreen(
    showLineNumbers: Boolean,
    onSetShowLineNumbers: (Boolean) -> Unit,
    wrapLines: Boolean,
    onSetWrapLines: (Boolean) -> Unit,
    formatting: FormattingPreferences,
    onOpenFormatting: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_text_title)) },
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
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            item {
                SettingsSectionHeader(stringResource(R.string.settings_text_section_display))
            }
            item {
                SettingsSwitchItem(
                    headline = stringResource(R.string.settings_line_numbers),
                    supporting = stringResource(R.string.settings_line_numbers_desc),
                    icon = FwIcons.FormatListNumbered,
                    checked = showLineNumbers,
                    onCheckedChange = onSetShowLineNumbers
                )
            }
            item {
                SettingsSwitchItem(
                    headline = stringResource(R.string.settings_wrap_lines),
                    supporting = stringResource(R.string.settings_wrap_lines_desc),
                    icon = FwIcons.WrapText,
                    checked = wrapLines,
                    onCheckedChange = onSetWrapLines
                )
            }

            item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }

            item {
                SettingsSectionHeader(stringResource(R.string.settings_text_section_formatting))
            }
            item {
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
                    EndOfLine.PRESERVE -> stringResource(R.string.formatting_eol_preserve)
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
                    trailingIcon = Icons.AutoMirrored.Filled.ArrowForward,
                    onClick = onOpenFormatting
                )
            }
        }
    }
}
