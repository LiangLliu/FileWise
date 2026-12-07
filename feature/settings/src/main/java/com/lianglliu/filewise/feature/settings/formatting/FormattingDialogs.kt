package com.lianglliu.filewise.feature.settings.formatting

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.model.BraceStyle
import com.lianglliu.filewise.core.model.EndOfLine
import com.lianglliu.filewise.core.model.IndentStyle
import com.lianglliu.filewise.core.model.SqlKeywordCase
import com.lianglliu.filewise.feature.settings.components.SingleChoiceDialog

@Composable
fun IndentStyleDialog(
    currentStyle: IndentStyle,
    onSelect: (IndentStyle) -> Unit,
    onDismiss: () -> Unit
) {
    SingleChoiceDialog(
        title = stringResource(R.string.formatting_indent_style),
        options = listOf(
            IndentStyle.SPACES to stringResource(R.string.formatting_indent_style_spaces),
            IndentStyle.TABS to stringResource(R.string.formatting_indent_style_tabs)
        ),
        selectedOption = currentStyle,
        onOptionSelected = onSelect,
        onDismiss = onDismiss
    )
}

@Composable
fun TabSizeDialog(
    currentSize: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    SingleChoiceDialog(
        title = stringResource(R.string.formatting_tab_size),
        options = listOf(
            2 to pluralStringResource(R.plurals.formatting_tab_size_desc, 2, 2),
            4 to pluralStringResource(R.plurals.formatting_tab_size_desc, 4, 4),
            8 to pluralStringResource(R.plurals.formatting_tab_size_desc, 8, 8)
        ),
        selectedOption = currentSize,
        onOptionSelected = onSelect,
        onDismiss = onDismiss
    )
}

@Composable
fun EndOfLineDialog(
    currentEol: EndOfLine,
    onSelect: (EndOfLine) -> Unit,
    onDismiss: () -> Unit
) {
    SingleChoiceDialog(
        title = stringResource(R.string.formatting_end_of_line),
        options = listOf(
            EndOfLine.LF to stringResource(R.string.formatting_eol_lf),
            EndOfLine.CRLF to stringResource(R.string.formatting_eol_crlf),
            EndOfLine.PRESERVE to stringResource(R.string.formatting_eol_preserve)
        ),
        selectedOption = currentEol,
        onOptionSelected = onSelect,
        onDismiss = onDismiss
    )
}

@Composable
fun BraceStyleDialog(
    currentStyle: BraceStyle,
    onSelect: (BraceStyle) -> Unit,
    onDismiss: () -> Unit
) {
    SingleChoiceDialog(
        title = stringResource(R.string.formatting_brace_style),
        options = listOf(
            BraceStyle.SAME_LINE to stringResource(R.string.formatting_brace_style_same_line),
            BraceStyle.NEW_LINE to stringResource(R.string.formatting_brace_style_new_line)
        ),
        selectedOption = currentStyle,
        onOptionSelected = onSelect,
        onDismiss = onDismiss
    )
}

@Composable
fun SqlKeywordCaseDialog(
    currentCase: SqlKeywordCase,
    onSelect: (SqlKeywordCase) -> Unit,
    onDismiss: () -> Unit
) {
    SingleChoiceDialog(
        title = stringResource(R.string.formatting_sql_keyword_case),
        options = listOf(
            SqlKeywordCase.UPPERCASE to stringResource(R.string.formatting_sql_case_upper),
            SqlKeywordCase.LOWERCASE to stringResource(R.string.formatting_sql_case_lower),
            SqlKeywordCase.PRESERVE to stringResource(R.string.formatting_sql_case_preserve)
        ),
        selectedOption = currentCase,
        onOptionSelected = onSelect,
        onDismiss = onDismiss
    )
}
