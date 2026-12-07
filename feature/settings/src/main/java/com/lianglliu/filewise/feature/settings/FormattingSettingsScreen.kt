package com.lianglliu.filewise.feature.settings

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.components.FwGroupedCard
import com.lianglliu.filewise.core.designsystem.icons.FwIcons
import com.lianglliu.filewise.core.designsystem.theme.editorCodeTextStyle
import com.lianglliu.filewise.core.domain.format.TextFormatHelper
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.model.IndentStyle
import com.lianglliu.filewise.feature.settings.formatting.automationFormattingSection
import com.lianglliu.filewise.feature.settings.formatting.basicFormattingSection
import com.lianglliu.filewise.feature.settings.formatting.languageFormattingSection
import com.lianglliu.filewise.feature.settings.formatting.syntaxFormattingSection
import com.lianglliu.filewise.feature.settings.formatting.whitespaceFormattingSection
import kotlinx.coroutines.launch

private enum class PreviewSampleKind(val fileName: String, val raw: String) {
    JSON(
        fileName = "demo.json",
        raw = """{"z":1,"a":{"k":"v"},"empty":{}}"""
    ),
    CODE(
        fileName = "Demo.kt",
        raw = """fun greet(ok: Boolean) { if (ok) { println("hi") } }"""
    ),
    SQL(
        fileName = "query.sql",
        raw = """select id, name from users where active = 1 order by id desc;"""
    ),
    XML(
        fileName = "layout.xml",
        raw = """<config><flag enabled="true"/></config>"""
    )
}

@Composable
private fun PreviewSampleKind.displayLabel(): String = when (this) {
    PreviewSampleKind.JSON -> "JSON"
    PreviewSampleKind.CODE -> stringResource(R.string.formatting_preview_code)
    PreviewSampleKind.SQL -> "SQL"
    PreviewSampleKind.XML -> "XML"
}

/**
 * 代码与文件格式化规则页（Level 2）：
 * - 顶部内置由真实排版引擎驱动的「实时效果预览卡片」；
 * - 全部 2~3 项配置均采用内联分段按钮与原子化偏好更新，零模态弹窗且快点不覆盖；
 * - 支持一键恢复默认并通过 Snackbar Undo 撤销（任意手动修改后自动失效旧撤销条）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormattingSettingsScreen(
    formatting: FormattingPreferences,
    onTransformFormatting: ((FormattingPreferences) -> FormattingPreferences) -> Unit,
    onRestoreFormatting: (FormattingPreferences) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    editorFontSizeSp: Int = 12
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val resetMsg = stringResource(R.string.snackbar_formatting_reset)
    val undoLabel = stringResource(R.string.action_undo)
    val isModified = formatting != FormattingPreferences()

    var selectedPreviewName by rememberSaveable { mutableStateOf(PreviewSampleKind.JSON.name) }
    val selectedPreview = remember(selectedPreviewName) {
        runCatching { PreviewSampleKind.valueOf(selectedPreviewName) }.getOrDefault(PreviewSampleKind.JSON)
    }

    val applyRuleChange: ((FormattingPreferences) -> FormattingPreferences) -> Unit = { transform ->
        snackbarHostState.currentSnackbarData?.dismiss()
        onTransformFormatting(transform)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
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
                },
                actions = {
                    if (isModified) {
                        IconButton(
                            onClick = {
                                val previous = formatting
                                onRestoreFormatting(FormattingPreferences())
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    val result = snackbarHostState.showSnackbar(
                                        message = resetMsg,
                                        actionLabel = undoLabel,
                                        duration = SnackbarDuration.Short
                                    )
                                    if (result == SnackbarResult.ActionPerformed) {
                                        onRestoreFormatting(previous)
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = FwIcons.RestartAlt,
                                contentDescription = stringResource(R.string.formatting_reset_defaults)
                            )
                        }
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
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
            ) {
                item(key = "live_preview_card") {
                    LiveFormattingPreviewCard(
                        formatting = formatting,
                        selectedSample = selectedPreview,
                        editorFontSizeSp = editorFontSizeSp,
                        onSelectSample = { selectedPreviewName = it.name }
                    )
                }
                basicFormattingSection(formatting = formatting, onTransform = applyRuleChange)
                whitespaceFormattingSection(formatting = formatting, onTransform = applyRuleChange)
                syntaxFormattingSection(formatting = formatting, onTransform = applyRuleChange)
                languageFormattingSection(formatting = formatting, onTransform = applyRuleChange)
                automationFormattingSection(formatting = formatting, onTransform = applyRuleChange)
            }
        }
    }
}

@Composable
private fun LiveFormattingPreviewCard(
    formatting: FormattingPreferences,
    selectedSample: PreviewSampleKind,
    editorFontSizeSp: Int,
    onSelectSample: (PreviewSampleKind) -> Unit
) {
    val rendered = remember(formatting, selectedSample) {
        val rawFormatted = TextFormatHelper.format(selectedSample.raw, selectedSample.fileName, formatting)
        val visual = if (formatting.indentStyle == IndentStyle.TABS) {
            rawFormatted.replace("\t", "→   ")
        } else {
            rawFormatted
        }
        visual.replace("\r\n", "⏎\n")
    }

    FwGroupedCard {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.formatting_preview_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                PreviewSampleKind.entries.forEach { sample ->
                    FilterChip(
                        selected = sample == selectedSample,
                        onClick = { onSelectSample(sample) },
                        label = { Text(sample.displayLabel(), style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = rendered,
                    style = editorCodeTextStyle(editorFontSizeSp.coerceAtMost(13)),
                    color = MaterialTheme.colorScheme.onSurface,
                    softWrap = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp)
                )
            }
        }
    }
}
