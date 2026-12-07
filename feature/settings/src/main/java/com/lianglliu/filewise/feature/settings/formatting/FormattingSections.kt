package com.lianglliu.filewise.feature.settings.formatting

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.components.FwCardDivider
import com.lianglliu.filewise.core.designsystem.components.FwGroupedCard
import com.lianglliu.filewise.core.designsystem.icons.FwIcons
import com.lianglliu.filewise.core.model.BraceStyle
import com.lianglliu.filewise.core.model.EndOfLine
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.model.IndentStyle
import com.lianglliu.filewise.core.model.SqlKeywordCase
import com.lianglliu.filewise.feature.settings.components.SettingsSectionHeader
import com.lianglliu.filewise.feature.settings.components.SettingsSegmentedItem
import com.lianglliu.filewise.feature.settings.components.SettingsSwitchItem

fun LazyListScope.basicFormattingSection(
    formatting: FormattingPreferences,
    onTransform: ((FormattingPreferences) -> FormattingPreferences) -> Unit
) {
    item(key = "header_basic") {
        SettingsSectionHeader(stringResource(R.string.formatting_section_basic))
    }
    item(key = "card_basic") {
        FwGroupedCard {
            SettingsSegmentedItem(
                headline = stringResource(R.string.formatting_indent_style),
                icon = FwIcons.Segment,
                options = listOf(
                    IndentStyle.SPACES to stringResource(R.string.formatting_indent_style_spaces),
                    IndentStyle.TABS to stringResource(R.string.formatting_indent_style_tabs)
                ),
                selectedOption = formatting.indentStyle,
                onOptionSelected = { style -> onTransform { it.copy(indentStyle = style) } }
            )
            FwCardDivider()
            val isSpaces = formatting.indentStyle == IndentStyle.SPACES
            SettingsSegmentedItem(
                headline = stringResource(R.string.formatting_tab_size),
                icon = FwIcons.FormatIndentIncrease,
                enabled = isSpaces,
                options = listOf(2, 4, 8).map { size ->
                    size to pluralStringResource(R.plurals.formatting_tab_size_desc, size, size)
                },
                selectedOption = formatting.tabSize,
                onOptionSelected = { size -> onTransform { it.copy(tabSize = size) } }
            )
            FwCardDivider()
            SettingsSegmentedItem(
                headline = stringResource(R.string.formatting_end_of_line),
                icon = FwIcons.KeyboardReturn,
                options = listOf(
                    EndOfLine.LF to stringResource(R.string.formatting_eol_short_lf),
                    EndOfLine.CRLF to stringResource(R.string.formatting_eol_short_crlf),
                    EndOfLine.PRESERVE to stringResource(R.string.formatting_eol_short_preserve)
                ),
                selectedOption = formatting.endOfLine,
                onOptionSelected = { eol -> onTransform { it.copy(endOfLine = eol) } }
            )
        }
    }
}

fun LazyListScope.whitespaceFormattingSection(
    formatting: FormattingPreferences,
    onTransform: ((FormattingPreferences) -> FormattingPreferences) -> Unit
) {
    item(key = "header_whitespace") {
        SettingsSectionHeader(stringResource(R.string.formatting_section_whitespace))
    }
    item(key = "card_whitespace") {
        FwGroupedCard {
            SettingsSwitchItem(
                headline = stringResource(R.string.formatting_trim_trailing),
                supporting = stringResource(R.string.formatting_trim_trailing_desc),
                icon = FwIcons.CleaningServices,
                checked = formatting.trimTrailingWhitespace,
                onCheckedChange = { checked -> onTransform { it.copy(trimTrailingWhitespace = checked) } }
            )
            FwCardDivider()
            SettingsSwitchItem(
                headline = stringResource(R.string.formatting_collapse_empty_lines),
                supporting = stringResource(R.string.formatting_collapse_empty_lines_desc),
                icon = FwIcons.VerticalAlignTop,
                checked = formatting.collapseEmptyLines,
                onCheckedChange = { checked -> onTransform { it.copy(collapseEmptyLines = checked) } }
            )
            FwCardDivider()
            SettingsSwitchItem(
                headline = stringResource(R.string.formatting_insert_final_newline),
                supporting = stringResource(R.string.formatting_insert_final_newline_desc),
                icon = FwIcons.WrapText,
                checked = formatting.insertFinalNewline,
                onCheckedChange = { checked -> onTransform { it.copy(insertFinalNewline = checked) } }
            )
        }
    }
}

fun LazyListScope.syntaxFormattingSection(
    formatting: FormattingPreferences,
    onTransform: ((FormattingPreferences) -> FormattingPreferences) -> Unit
) {
    item(key = "header_syntax") {
        SettingsSectionHeader(stringResource(R.string.formatting_section_syntax))
    }
    item(key = "card_syntax") {
        FwGroupedCard {
            SettingsSegmentedItem(
                headline = stringResource(R.string.formatting_brace_style),
                icon = FwIcons.Code,
                options = listOf(
                    BraceStyle.SAME_LINE to stringResource(R.string.formatting_brace_short_same),
                    BraceStyle.NEW_LINE to stringResource(R.string.formatting_brace_short_new)
                ),
                selectedOption = formatting.braceStyle,
                onOptionSelected = { style -> onTransform { it.copy(braceStyle = style) } }
            )
            FwCardDivider()
            SettingsSwitchItem(
                headline = stringResource(R.string.formatting_bracket_spacing),
                supporting = stringResource(R.string.formatting_bracket_spacing_desc),
                icon = FwIcons.DataObject,
                checked = formatting.bracketSpacing,
                onCheckedChange = { checked -> onTransform { it.copy(bracketSpacing = checked) } }
            )
        }
    }
}

fun LazyListScope.languageFormattingSection(
    formatting: FormattingPreferences,
    onTransform: ((FormattingPreferences) -> FormattingPreferences) -> Unit
) {
    item(key = "header_language") {
        SettingsSectionHeader(stringResource(R.string.formatting_section_language))
    }
    item(key = "card_language") {
        FwGroupedCard {
            SettingsSwitchItem(
                headline = stringResource(R.string.formatting_sort_json_keys),
                supporting = stringResource(R.string.formatting_sort_json_keys_desc),
                icon = FwIcons.SortByAlpha,
                checked = formatting.sortJsonKeys,
                onCheckedChange = { checked -> onTransform { it.copy(sortJsonKeys = checked) } }
            )
            FwCardDivider()
            SettingsSegmentedItem(
                headline = stringResource(R.string.formatting_sql_keyword_case),
                icon = FwIcons.Storage,
                options = listOf(
                    SqlKeywordCase.UPPERCASE to stringResource(R.string.formatting_sql_short_upper),
                    SqlKeywordCase.LOWERCASE to stringResource(R.string.formatting_sql_short_lower),
                    SqlKeywordCase.PRESERVE to stringResource(R.string.formatting_sql_short_preserve)
                ),
                selectedOption = formatting.sqlKeywordCase,
                onOptionSelected = { caseMode -> onTransform { it.copy(sqlKeywordCase = caseMode) } }
            )
            FwCardDivider()
            SettingsSwitchItem(
                headline = stringResource(R.string.formatting_xml_space_self_close),
                supporting = stringResource(R.string.formatting_xml_space_self_close_desc),
                icon = FwIcons.IntegrationInstructions,
                checked = formatting.xmlSpaceBeforeSelfClose,
                onCheckedChange = { checked -> onTransform { it.copy(xmlSpaceBeforeSelfClose = checked) } }
            )
        }
    }
}

fun LazyListScope.automationFormattingSection(
    formatting: FormattingPreferences,
    onTransform: ((FormattingPreferences) -> FormattingPreferences) -> Unit
) {
    item(key = "header_automation") {
        SettingsSectionHeader(stringResource(R.string.formatting_section_automation))
    }
    item(key = "card_automation") {
        FwGroupedCard {
            SettingsSwitchItem(
                headline = stringResource(R.string.formatting_format_on_save),
                supporting = stringResource(R.string.formatting_format_on_save_desc),
                icon = FwIcons.Save,
                checked = formatting.formatOnSave,
                onCheckedChange = { checked -> onTransform { it.copy(formatOnSave = checked) } }
            )
        }
    }
}
