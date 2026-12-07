package com.lianglliu.filewise.core.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.designsystem.FwErrorPanel
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bidiIsolate
import com.lianglliu.filewise.core.designsystem.icons.FwIcons
import com.lianglliu.filewise.core.designsystem.theme.LocalFwFileTypeColors
import com.lianglliu.filewise.core.designsystem.theme.editorCodeTextStyle
import kotlinx.coroutines.launch
import java.util.Locale

val FwEditorFontSizeStops: List<Int> = listOf(11, 12, 13, 14, 16, 18)

private val JSON_EXTENSIONS = setOf("json", "jsonc", "geojson", "jsonl", "ndjson")
private val CODE_EXTENSIONS = setOf(
    "kt", "kts", "java", "py", "js", "jsx", "mjs", "cjs", "ts", "tsx", "go", "rs",
    "c", "cpp", "cc", "h", "hpp", "cs", "php", "rb", "pl", "swift", "dart",
    "xml", "html", "htm", "xhtml", "svg", "plist", "pom",
    "yaml", "yml", "toml", "ini", "conf", "cnf", "config", "properties", "env",
    "sql", "sh", "bash", "zsh", "css", "scss", "gradle", "groovy", "vue", "svelte", "diff", "patch"
)

private val MARKDOWN_EXTENSIONS = setOf("md", "markdown", "mdown", "mkd")
private val CSV_EXTENSIONS = setOf("csv", "tsv")

/** 7 类文件视觉角标分类，独立于 domain 层以保持 core:designsystem 零耦合。 */
enum class FwFileBadgeCategory {
    JSON,
    CODE,
    MARKDOWN,
    CSV,
    TEXT,
    IMAGE,
    HEX
}

fun resolveFileBadgeCategory(
    displayName: String,
    isJson: Boolean = false,
    isImage: Boolean = false,
    isHex: Boolean = false
): FwFileBadgeCategory {
    if (isJson) return FwFileBadgeCategory.JSON
    if (isImage) return FwFileBadgeCategory.IMAGE
    if (isHex) return FwFileBadgeCategory.HEX
    val ext = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
    return when {
        ext in JSON_EXTENSIONS -> FwFileBadgeCategory.JSON
        ext in MARKDOWN_EXTENSIONS -> FwFileBadgeCategory.MARKDOWN
        ext in CSV_EXTENSIONS -> FwFileBadgeCategory.CSV
        ext in CODE_EXTENSIONS -> FwFileBadgeCategory.CODE
        else -> FwFileBadgeCategory.TEXT
    }
}

/**
 * 语义化文件类型角标：40dp 圆角方框（12dp），按文件类别自动映射高对比度浅/深色调。
 */
@Composable
fun FwFileTypeBadge(
    category: FwFileBadgeCategory,
    modifier: Modifier = Modifier
) {
    val palette = LocalFwFileTypeColors.current
    val (colors, icon) = when (category) {
        FwFileBadgeCategory.JSON -> palette.json to FwIcons.DataObject
        FwFileBadgeCategory.CODE -> palette.code to FwIcons.Code
        FwFileBadgeCategory.MARKDOWN -> palette.markdown to FwIcons.Visibility
        FwFileBadgeCategory.CSV -> palette.csv to FwIcons.TableChart
        FwFileBadgeCategory.TEXT -> palette.text to FwIcons.Description
        FwFileBadgeCategory.IMAGE -> palette.image to FwIcons.Image
        FwFileBadgeCategory.HEX -> palette.hex to FwIcons.Memory
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.container)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.content,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Material 3 分组圆角卡片容器，用于设置分组与最近文件时间分组，
 * 大屏（>= 600dp）下配合父容器宽度上限保持优雅阅读宽度。
 */
@Composable
fun FwGroupedCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(content = content)
    }
}

/** 组内细分割线，左侧留白与图标对齐。 */
@Composable
fun FwCardDivider(
    modifier: Modifier = Modifier,
    insetStart: Boolean = true
) {
    HorizontalDivider(
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        thickness = 0.5.dp,
        modifier = modifier.padding(start = if (insetStart) 56.dp else 16.dp, end = 16.dp)
    )
}

/**
 * 查看器底部拇指热区状态/模式条：固定顶部细分隔线并自动适配底部系统导航栏安全边距。
 */
@Composable
fun FwStatusStrip(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                content = content
            )
        }
    }
}

/** 底部状态条内可点击胶囊芯片：通过可点击 Surface 保障 48dp 无障碍触控热区，同时保持紧凑视觉比例。 */
@Composable
fun FwStatusPill(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    highlighted: Boolean = false,
    contentDescription: String? = null
) {
    val contentColor = if (highlighted) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = contentColor,
        modifier = modifier.semantics {
            if (contentDescription != null) {
                this.contentDescription = contentDescription
            }
        }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .heightIn(min = 36.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * 查看器内实时阅读设置面板（Aa ModalBottomSheet）：
 * 修改字号、自动换行、行号后立即写入偏好并实时生效，无需离开当前文件。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FwDisplayOptionsSheet(
    fontSizeSp: Int,
    onFontSizeChange: (Int) -> Unit,
    onDismiss: () -> Unit,
    showWrapOption: Boolean = true,
    wrapLines: Boolean = true,
    onWrapLinesChange: (Boolean) -> Unit = {},
    showLineNumbersOption: Boolean = true,
    showLineNumbers: Boolean = true,
    onShowLineNumbersChange: (Boolean) -> Unit = {},
    encodingLabel: String? = null,
    onOpenEncoding: (() -> Unit)? = null,
    jumpActionLabel: String? = null,
    onOpenJump: (() -> Unit)? = null
) {
    val prevStop = FwEditorFontSizeStops.lastOrNull { it < fontSizeSp }
    val nextStop = FwEditorFontSizeStops.firstOrNull { it > fontSizeSp }
    val decreaseDesc = stringResource(R.string.action_decrease_font_size)
    val increaseDesc = stringResource(R.string.action_increase_font_size)
    val scope = rememberCoroutineScope()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    fun dismissAndRun(after: () -> Unit) {
        scope.launch {
            try {
                sheetState.hide()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
            onDismiss()
            after()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetMaxWidth = 600.dp,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.display_sheet_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            // 字号步进器 + 实时等宽预览
            FwGroupedCard {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = FwIcons.TextFields,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = stringResource(R.string.settings_font_size),
                                style = MaterialTheme.typography.titleSmall,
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
                                Text(
                                    text = "A-",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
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
                                Text(
                                    text = "A+",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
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

            if (showWrapOption || showLineNumbersOption) {
                FwGroupedCard {
                    if (showWrapOption) {
                        SheetSwitchRow(
                            icon = FwIcons.WrapText,
                            title = stringResource(R.string.settings_wrap_lines),
                            checked = wrapLines,
                            onCheckedChange = onWrapLinesChange
                        )
                    }
                    if (showWrapOption && showLineNumbersOption) {
                        FwCardDivider()
                    }
                    if (showLineNumbersOption) {
                        SheetSwitchRow(
                            icon = FwIcons.FormatListNumbered,
                            title = stringResource(R.string.settings_line_numbers),
                            checked = showLineNumbers,
                            onCheckedChange = onShowLineNumbersChange
                        )
                    }
                }
            }

            if ((encodingLabel != null && onOpenEncoding != null) || (jumpActionLabel != null && onOpenJump != null)) {
                FwGroupedCard {
                    if (encodingLabel != null && onOpenEncoding != null) {
                        SheetActionRow(
                            icon = FwIcons.Language,
                            title = stringResource(R.string.action_change_encoding),
                            value = encodingLabel,
                            onClick = { dismissAndRun(onOpenEncoding) }
                        )
                    }
                    if (encodingLabel != null && onOpenEncoding != null && jumpActionLabel != null && onOpenJump != null) {
                        FwCardDivider()
                    }
                    if (jumpActionLabel != null && onOpenJump != null) {
                        SheetActionRow(
                            icon = FwIcons.SubdirectoryArrowRight,
                            title = jumpActionLabel,
                            value = null,
                            onClick = { dismissAndRun(onOpenJump) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetSwitchRow(
    icon: ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    title: String,
    value: String?,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.width(6.dp))
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * 统一错误页容器：提供标准 TopAppBar（返回键 + 文件名上下文）与卡片化 FwErrorPanel，
 * 消除此前错误页缺少顶栏的视觉割裂。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FwErrorScaffold(
    error: FwError,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "",
    actions: @Composable ColumnScope.() -> Unit = {}
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = title.ifBlank { stringResource(R.string.app_name) }.bidiIsolate(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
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
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            FwErrorPanel(
                error = error,
                modifier = Modifier.widthIn(max = 480.dp),
                actions = actions
            )
        }
    }
}

/**
 * 基于 Compose 1.13+ [TextFieldState] 的无边框文本输入封装（直接绑定状态版本）：
 * 适用于大文档编辑器，不写入 `SavedStateRegistry`（杜绝 `TransactionTooLargeException`），
 * 且无双向 `StateFlow` 回声竞态，完全兼容中文拼音 IME 组词与大文档实时语法高亮。
 */
@Composable
fun FwBasicTextField(
    state: TextFieldState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
    cursorBrush: Brush = SolidColor(MaterialTheme.colorScheme.primary),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    outputTransformation: OutputTransformation? = null,
    placeholder: String? = null
) {
    BasicTextField(
        state = state,
        enabled = enabled,
        textStyle = textStyle,
        cursorBrush = cursorBrush,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        outputTransformation = outputTransformation,
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.Default,
        decorator = if (placeholder != null) {
            TextFieldDecorator { innerTextField ->
                Box(
                    contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.text.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = textStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                            maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
            }
        } else {
            null
        },
        modifier = modifier
    )
}

/**
 * 基于 Compose 1.13+ TextFieldState 的受控文本输入封装（适用于搜索栏等轻量受控输入）：
 * - 使用非 saveable `remember { TextFieldState(...) }` 避免大文本撑爆 `SavedStateRegistry`；
 * - 通过本地已发射队列过滤异步回声，彻底消除快速输入/中文 IME 组词期间的光标跳动与丢字竞态。
 */
@Composable
fun FwBasicTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    singleLine: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
    cursorBrush: Brush = SolidColor(MaterialTheme.colorScheme.primary),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    outputTransformation: OutputTransformation? = null,
    placeholder: String? = null
) {
    val state = remember {
        TextFieldState(
            initialText = value,
            initialSelection = if (singleLine) TextRange(value.length) else TextRange.Zero
        )
    }
    val latestOnChange by rememberUpdatedState(onValueChange)
    val pendingEmits = remember { ArrayDeque<String>() }
    val lastSyncedRef = remember { arrayOf(value) }

    LaunchedEffect(value) {
        val echoIdx = pendingEmits.indexOf(value)
        if (echoIdx >= 0) {
            repeat(echoIdx + 1) { pendingEmits.removeFirst() }
            return@LaunchedEffect
        }
        if (state.text.toString() != value) {
            pendingEmits.clear()
            lastSyncedRef[0] = value
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }

    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .collect { current ->
                if (current != lastSyncedRef[0]) {
                    lastSyncedRef[0] = current
                    if (pendingEmits.size >= 32) pendingEmits.removeFirst()
                    pendingEmits.addLast(current)
                    latestOnChange(current)
                }
            }
    }

    FwBasicTextField(
        state = state,
        modifier = modifier,
        enabled = enabled,
        singleLine = singleLine,
        textStyle = textStyle,
        cursorBrush = cursorBrush,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        outputTransformation = outputTransformation,
        placeholder = placeholder
    )
}
