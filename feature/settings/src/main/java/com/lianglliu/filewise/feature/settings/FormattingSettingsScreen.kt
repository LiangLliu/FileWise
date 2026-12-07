package com.lianglliu.filewise.feature.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.feature.settings.formatting.BraceStyleDialog
import com.lianglliu.filewise.feature.settings.formatting.EndOfLineDialog
import com.lianglliu.filewise.feature.settings.formatting.IndentStyleDialog
import com.lianglliu.filewise.feature.settings.formatting.SqlKeywordCaseDialog
import com.lianglliu.filewise.feature.settings.formatting.TabSizeDialog
import com.lianglliu.filewise.feature.settings.formatting.automationFormattingSection
import com.lianglliu.filewise.feature.settings.formatting.basicFormattingSection
import com.lianglliu.filewise.feature.settings.formatting.languageFormattingSection
import com.lianglliu.filewise.feature.settings.formatting.syntaxFormattingSection
import com.lianglliu.filewise.feature.settings.formatting.whitespaceFormattingSection

/**
 * Screen displaying comprehensive code and file formatting preferences.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormattingSettingsScreen(
    formatting: FormattingPreferences,
    onUpdateFormatting: (FormattingPreferences) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showIndentStyleDialog by rememberSaveable { mutableStateOf(false) }
    var showTabSizeDialog by rememberSaveable { mutableStateOf(false) }
    var showEolDialog by rememberSaveable { mutableStateOf(false) }
    var showBraceStyleDialog by rememberSaveable { mutableStateOf(false) }
    var showSqlCaseDialog by rememberSaveable { mutableStateOf(false) }

    if (showIndentStyleDialog) {
        IndentStyleDialog(
            currentStyle = formatting.indentStyle,
            onSelect = {
                onUpdateFormatting(formatting.copy(indentStyle = it))
                showIndentStyleDialog = false
            },
            onDismiss = { showIndentStyleDialog = false }
        )
    }

    if (showTabSizeDialog) {
        TabSizeDialog(
            currentSize = formatting.tabSize,
            onSelect = {
                onUpdateFormatting(formatting.copy(tabSize = it))
                showTabSizeDialog = false
            },
            onDismiss = { showTabSizeDialog = false }
        )
    }

    if (showEolDialog) {
        EndOfLineDialog(
            currentEol = formatting.endOfLine,
            onSelect = {
                onUpdateFormatting(formatting.copy(endOfLine = it))
                showEolDialog = false
            },
            onDismiss = { showEolDialog = false }
        )
    }

    if (showBraceStyleDialog) {
        BraceStyleDialog(
            currentStyle = formatting.braceStyle,
            onSelect = {
                onUpdateFormatting(formatting.copy(braceStyle = it))
                showBraceStyleDialog = false
            },
            onDismiss = { showBraceStyleDialog = false }
        )
    }

    if (showSqlCaseDialog) {
        SqlKeywordCaseDialog(
            currentCase = formatting.sqlKeywordCase,
            onSelect = {
                onUpdateFormatting(formatting.copy(sqlKeywordCase = it))
                showSqlCaseDialog = false
            },
            onDismiss = { showSqlCaseDialog = false }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_formatting_title)) },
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
            basicFormattingSection(
                formatting = formatting,
                onOpenIndentStyleDialog = { showIndentStyleDialog = true },
                onOpenTabSizeDialog = { showTabSizeDialog = true },
                onOpenEolDialog = { showEolDialog = true }
            )
            whitespaceFormattingSection(
                formatting = formatting,
                onUpdate = onUpdateFormatting
            )
            syntaxFormattingSection(
                formatting = formatting,
                onOpenBraceStyleDialog = { showBraceStyleDialog = true },
                onUpdate = onUpdateFormatting
            )
            languageFormattingSection(
                formatting = formatting,
                onOpenSqlCaseDialog = { showSqlCaseDialog = true },
                onUpdate = onUpdateFormatting
            )
            automationFormattingSection(
                formatting = formatting,
                onUpdate = onUpdateFormatting
            )
        }
    }
}
