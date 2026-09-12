package com.lianglliu.filewise.feature.settings.formatting

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.Segment
import androidx.compose.material.icons.automirrored.filled.WrapText
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.IntegrationInstructions
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.model.BraceStyle
import com.lianglliu.filewise.core.model.EndOfLine
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.model.IndentStyle
import com.lianglliu.filewise.core.model.SqlKeywordCase
import com.lianglliu.filewise.feature.settings.components.SettingsClickableItem
import com.lianglliu.filewise.feature.settings.components.SettingsSectionHeader
import com.lianglliu.filewise.feature.settings.components.SettingsSwitchItem

fun LazyListScope.basicFormattingSection(
    formatting: FormattingPreferences,
    onOpenIndentStyleDialog: () -> Unit,
    onOpenTabSizeDialog: () -> Unit,
    onOpenEolDialog: () -> Unit
) {
    item {
        SettingsSectionHeader(stringResource(R.string.formatting_section_basic))
    }
    item {
        val styleDesc = when (formatting.indentStyle) {
            IndentStyle.SPACES -> stringResource(R.string.formatting_indent_style_spaces)
            IndentStyle.TABS -> stringResource(R.string.formatting_indent_style_tabs)
        }
        SettingsClickableItem(
            headline = stringResource(R.string.formatting_indent_style),
            supporting = styleDesc,
            icon = Icons.AutoMirrored.Filled.Segment,
            onClick = onOpenIndentStyleDialog
        )
    }
    item {
        SettingsClickableItem(
            headline = stringResource(R.string.formatting_tab_size),
            supporting = stringResource(R.string.formatting_tab_size_desc, formatting.tabSize),
            icon = Icons.AutoMirrored.Filled.FormatIndentIncrease,
            onClick = onOpenTabSizeDialog
        )
    }
    item {
        val eolDesc = when (formatting.endOfLine) {
            EndOfLine.LF -> stringResource(R.string.formatting_eol_lf)
            EndOfLine.CRLF -> stringResource(R.string.formatting_eol_crlf)
            EndOfLine.PRESERVE -> stringResource(R.string.formatting_eol_preserve)
        }
        SettingsClickableItem(
            headline = stringResource(R.string.formatting_end_of_line),
            supporting = eolDesc,
            icon = Icons.AutoMirrored.Filled.KeyboardReturn,
            onClick = onOpenEolDialog
        )
    }
}

fun LazyListScope.whitespaceFormattingSection(
    formatting: FormattingPreferences,
    onUpdate: (FormattingPreferences) -> Unit
) {
    item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
    item {
        SettingsSectionHeader(stringResource(R.string.formatting_section_whitespace))
    }
    item {
        SettingsSwitchItem(
            headline = stringResource(R.string.formatting_trim_trailing),
            supporting = stringResource(R.string.formatting_trim_trailing_desc),
            icon = Icons.Default.CleaningServices,
            checked = formatting.trimTrailingWhitespace,
            onCheckedChange = { onUpdate(formatting.copy(trimTrailingWhitespace = it)) }
        )
    }
    item {
        SettingsSwitchItem(
            headline = stringResource(R.string.formatting_collapse_empty_lines),
            supporting = stringResource(R.string.formatting_collapse_empty_lines_desc),
            icon = Icons.Default.VerticalAlignTop,
            checked = formatting.collapseEmptyLines,
            onCheckedChange = { onUpdate(formatting.copy(collapseEmptyLines = it)) }
        )
    }
    item {
        SettingsSwitchItem(
            headline = stringResource(R.string.formatting_insert_final_newline),
            supporting = stringResource(R.string.formatting_insert_final_newline_desc),
            icon = Icons.AutoMirrored.Filled.WrapText,
            checked = formatting.insertFinalNewline,
            onCheckedChange = { onUpdate(formatting.copy(insertFinalNewline = it)) }
        )
    }
}

fun LazyListScope.syntaxFormattingSection(
    formatting: FormattingPreferences,
    onOpenBraceStyleDialog: () -> Unit,
    onUpdate: (FormattingPreferences) -> Unit
) {
    item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
    item {
        SettingsSectionHeader(stringResource(R.string.formatting_section_syntax))
    }
    item {
        val braceDesc = when (formatting.braceStyle) {
            BraceStyle.SAME_LINE -> stringResource(R.string.formatting_brace_style_same_line)
            BraceStyle.NEW_LINE -> stringResource(R.string.formatting_brace_style_new_line)
        }
        SettingsClickableItem(
            headline = stringResource(R.string.formatting_brace_style),
            supporting = braceDesc,
            icon = Icons.Default.Code,
            onClick = onOpenBraceStyleDialog
        )
    }
    item {
        SettingsSwitchItem(
            headline = stringResource(R.string.formatting_bracket_spacing),
            supporting = stringResource(R.string.formatting_bracket_spacing_desc),
            icon = Icons.Default.DataObject,
            checked = formatting.bracketSpacing,
            onCheckedChange = { onUpdate(formatting.copy(bracketSpacing = it)) }
        )
    }
}

fun LazyListScope.languageFormattingSection(
    formatting: FormattingPreferences,
    onOpenSqlCaseDialog: () -> Unit,
    onUpdate: (FormattingPreferences) -> Unit
) {
    item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
    item {
        SettingsSectionHeader(stringResource(R.string.formatting_section_language))
    }
    item {
        SettingsSwitchItem(
            headline = stringResource(R.string.formatting_sort_json_keys),
            supporting = stringResource(R.string.formatting_sort_json_keys_desc),
            icon = Icons.Default.SortByAlpha,
            checked = formatting.sortJsonKeys,
            onCheckedChange = { onUpdate(formatting.copy(sortJsonKeys = it)) }
        )
    }
    item {
        val sqlDesc = when (formatting.sqlKeywordCase) {
            SqlKeywordCase.UPPERCASE -> stringResource(R.string.formatting_sql_case_upper)
            SqlKeywordCase.LOWERCASE -> stringResource(R.string.formatting_sql_case_lower)
            SqlKeywordCase.PRESERVE -> stringResource(R.string.formatting_sql_case_preserve)
        }
        SettingsClickableItem(
            headline = stringResource(R.string.formatting_sql_keyword_case),
            supporting = sqlDesc,
            icon = Icons.Default.Storage,
            onClick = onOpenSqlCaseDialog
        )
    }
    item {
        SettingsSwitchItem(
            headline = stringResource(R.string.formatting_xml_space_self_close),
            supporting = stringResource(R.string.formatting_xml_space_self_close_desc),
            icon = Icons.Default.IntegrationInstructions,
            checked = formatting.xmlSpaceBeforeSelfClose,
            onCheckedChange = { onUpdate(formatting.copy(xmlSpaceBeforeSelfClose = it)) }
        )
    }
}

fun LazyListScope.automationFormattingSection(
    formatting: FormattingPreferences,
    onUpdate: (FormattingPreferences) -> Unit
) {
    item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
    item {
        SettingsSectionHeader(stringResource(R.string.formatting_section_automation))
    }
    item {
        SettingsSwitchItem(
            headline = stringResource(R.string.formatting_format_on_save),
            supporting = stringResource(R.string.formatting_format_on_save_desc),
            icon = Icons.Default.Save,
            checked = formatting.formatOnSave,
            onCheckedChange = { onUpdate(formatting.copy(formatOnSave = it)) }
        )
    }
}
