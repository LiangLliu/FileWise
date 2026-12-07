package com.lianglliu.filewise

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.designsystem.FwErrorPanel
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bodyText
import com.lianglliu.filewise.core.designsystem.formatBytes
import com.lianglliu.filewise.core.domain.security.SecurityScanResult
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.model.RecentFileItem
import com.lianglliu.filewise.core.model.ViewerType
import com.lianglliu.filewise.feature.viewer.hex.HexViewerScreen
import com.lianglliu.filewise.feature.viewer.hex.HexViewerUiState
import com.lianglliu.filewise.feature.viewer.hex.HexViewerViewModel
import com.lianglliu.filewise.feature.viewer.image.ImageViewerScreen
import com.lianglliu.filewise.feature.viewer.image.ImageViewerUiState
import com.lianglliu.filewise.feature.viewer.image.ImageViewerViewModel
import com.lianglliu.filewise.feature.viewer.json.JsonViewerScreen
import com.lianglliu.filewise.feature.viewer.json.JsonViewerUiState
import com.lianglliu.filewise.feature.viewer.json.JsonViewerViewModel
import com.lianglliu.filewise.feature.viewer.text.TextViewerActions
import com.lianglliu.filewise.feature.viewer.text.TextViewerScreen
import com.lianglliu.filewise.feature.viewer.text.TextViewerUiState
import com.lianglliu.filewise.feature.viewer.text.TextViewerViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * URI 模式查看器宿主：
 * - 单次 IPC 联合预检（安全扫描 + 类型判定 + 描述符读取）；
 * - 全部状态使用 `rememberSaveable` 跨屏幕旋转保留，不重扫不丢降级模式；
 * - 正确响应 `onForceDarkSystemBars`，确保图片查看器深色底上状态栏图标可读。
 */
@Composable
internal fun ViewerUriHost(
    uri: Uri,
    sessionKey: String,
    wrapLines: Boolean,
    showLineNumbers: Boolean,
    tabSize: Int,
    onBack: () -> Unit,
    onForceDarkSystemBars: (Boolean) -> Unit = {},
    formatting: FormattingPreferences = FormattingPreferences(tabSize = tabSize)
) {
    val context = LocalContext.current
    val app = context.applicationContext as FileWiseApplication
    val container = app.container
    val scope = rememberCoroutineScope()

    var currentUriKey by rememberSaveable(sessionKey) { mutableStateOf(uri.toString()) }
    var resolvedTypeName by rememberSaveable(sessionKey) { mutableStateOf<String?>(null) }
    var forceText by rememberSaveable(sessionKey) { mutableStateOf(false) }
    var bypassedThreat by rememberSaveable(sessionKey) { mutableStateOf(false) }
    var recordedRecentUri by rememberSaveable(sessionKey) { mutableStateOf<String?>(null) }
    var resolveError by remember(sessionKey, currentUriKey) { mutableStateOf<FwError?>(null) }

    val resolvedType = resolvedTypeName?.let { runCatching { ViewerType.valueOf(it) }.getOrNull() }
    val activeUri = remember(currentUriKey) { currentUriKey.toUri() }

    val openDocContract = remember { ActivityResultContracts.OpenDocument() }
    val reopenPicker = rememberLauncherForActivityResult(
        contract = openDocContract
    ) { picked: Uri? ->
        if (picked != null) {
            takePersistableUriPermissionBestEffort(context.contentResolver, picked)
            resolvedTypeName = null
            resolveError = null
            forceText = false
            bypassedThreat = false
            recordedRecentUri = null
            currentUriKey = picked.toString()
        }
    }

    LaunchedEffect(currentUriKey, resolvedTypeName, bypassedThreat) {
        if (resolvedTypeName != null) return@LaunchedEffect
        resolveError = null
        when (val inspected = container.fileRepository.inspectUri(activeUri)) {
            is FwResult.Failure -> {
                resolveError = inspected.error
            }
            is FwResult.Success -> {
                val info = inspected.data
                val secResult = info.securityResult
                if (!bypassedThreat && secResult is SecurityScanResult.ThreatDetected) {
                    resolveError = secResult.toFwError()
                    return@LaunchedEffect
                }
                val finalType = if (bypassedThreat) ViewerType.HEX else info.viewerType
                resolvedTypeName = finalType.name
                if (recordedRecentUri != currentUriKey) {
                    recordedRecentUri = currentUriKey
                    scope.launch {
                        try {
                            container.recentFilesRepository.addRecent(
                                RecentFileItem(
                                    uriString = activeUri.toString(),
                                    displayName = info.descriptor.displayName,
                                    sizeBytes = info.descriptor.sizeBytes,
                                    viewerType = finalType,
                                    timestamp = System.currentTimeMillis()
                                )
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(resolvedType, resolveError) {
        onForceDarkSystemBars(resolveError == null && resolvedType == ViewerType.IMAGE)
    }

    when {
        resolveError != null -> {
            val isThreat = resolveError is FwError.SecurityThreat
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                FwErrorPanel(error = resolveError!!, modifier = Modifier.weight(1f)) {
                    Spacer(Modifier.padding(8.dp))
                    if (isThreat) {
                        Button(
                            onClick = {
                                bypassedThreat = true
                                resolvedTypeName = ViewerType.HEX.name
                                resolveError = null
                            }
                        ) {
                            Text(stringResource(R.string.action_open_safe_hex))
                        }
                        Spacer(Modifier.padding(4.dp))
                        OutlinedButton(onClick = onBack) {
                            Text(stringResource(R.string.action_back))
                        }
                    } else {
                        Button(onClick = { reopenPicker.launch(arrayOf("*/*")) }) {
                            Text(stringResource(R.string.home_open_file))
                        }
                        Spacer(Modifier.padding(4.dp))
                        OutlinedButton(onClick = onBack) {
                            Text(stringResource(R.string.action_back))
                        }
                    }
                }
            }
        }
        resolvedType == null -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        resolvedType == ViewerType.JSON && !forceText -> {
            val vmKey = "$sessionKey:json:$currentUriKey"
            val factory = remember(vmKey, container) {
                JsonViewerViewModel.provideFactory(
                    uri = activeUri,
                    initialRawJson = null,
                    fileRepository = container.fileRepository,
                    dispatchers = container.dispatchers,
                    initialTitle = activeUri.lastPathSegment ?: "",
                    limits = container.limits
                )
            }
            val vm: JsonViewerViewModel = viewModel(key = vmKey, factory = factory)
            RenderJsonViewerState(
                uiState = vm.uiState.collectAsStateWithLifecycle().value,
                vm = vm,
                tabSize = tabSize,
                wrapLines = wrapLines,
                showLineNumbers = showLineNumbers,
                onBack = onBack,
                onViewAsText = { forceText = true },
                formatting = formatting
            )
        }
        resolvedType == ViewerType.IMAGE -> {
            val vmKey = "$sessionKey:image:$currentUriKey"
            val factory = remember(vmKey, container) {
                ImageViewerViewModel.provideFactory(
                    uri = activeUri,
                    fileRepository = container.fileRepository,
                    dispatchers = container.dispatchers,
                    limits = container.limits
                )
            }
            val vm: ImageViewerViewModel = viewModel(key = vmKey, factory = factory)
            val imgState by vm.uiState.collectAsStateWithLifecycle()
            when (val state = imgState) {
                is ImageViewerUiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
                is ImageViewerUiState.Ready -> {
                    ImageViewerScreen(uiState = state, onBack = onBack)
                }
                is ImageViewerUiState.Error -> {
                    LaunchedEffect(Unit) { onForceDarkSystemBars(false) }
                    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                        FwErrorPanel(error = state.error, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = onBack, modifier = Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.action_back))
                        }
                    }
                }
            }
        }
        resolvedType == ViewerType.HEX -> {
            val vmKey = "$sessionKey:hex:$currentUriKey"
            val factory = remember(vmKey, container) {
                HexViewerViewModel.provideFactory(
                    uri = activeUri,
                    fileRepository = container.fileRepository,
                    dispatchers = container.dispatchers,
                    limits = container.limits
                )
            }
            val vm: HexViewerViewModel = viewModel(key = vmKey, factory = factory)
            val hexState by vm.uiState.collectAsStateWithLifecycle()
            when (val state = hexState) {
                is HexViewerUiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
                is HexViewerUiState.Ready -> {
                    HexViewerScreen(
                        uiState = state,
                        loadPage = { page -> vm.pageDump(page) },
                        ensurePages = { vm.ensurePages(it) },
                        onBack = onBack
                    )
                }
                is HexViewerUiState.Error -> {
                    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                        FwErrorPanel(error = state.error, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = onBack, modifier = Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.action_back))
                        }
                    }
                }
            }
        }
        else -> {
            val vmKey = "$sessionKey:text:$currentUriKey"
            val factory = remember(vmKey, container) {
                TextViewerViewModel.provideFactory(
                    uri = activeUri,
                    initialText = null,
                    initialTitle = "",
                    fileRepository = container.fileRepository,
                    dispatchers = container.dispatchers,
                    limits = container.limits,
                    charsetDetector = container.charsetDetector
                )
            }
            val vm: TextViewerViewModel = viewModel(key = vmKey, factory = factory)
            RenderTextViewerState(
                uiState = vm.uiState.collectAsStateWithLifecycle().value,
                vm = vm,
                wrapLines = wrapLines,
                showLineNumbers = showLineNumbers,
                onBack = onBack,
                formatting = formatting
            )
        }
    }
}

@Composable
internal fun RenderJsonViewerState(
    uiState: JsonViewerUiState,
    vm: JsonViewerViewModel,
    tabSize: Int,
    wrapLines: Boolean = true,
    showLineNumbers: Boolean = true,
    onBack: () -> Unit,
    onViewAsText: (() -> Unit)? = null,
    formatting: FormattingPreferences = FormattingPreferences(tabSize = tabSize)
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = context.applicationContext as FileWiseApplication
    val container = app.container
    val scope = rememberCoroutineScope()
    val savedToast = stringResource(R.string.toast_saved)
    val saveAsHintToast = stringResource(R.string.err_save_permission_denied)

    val createJsonDocContract = remember { ActivityResultContracts.CreateDocument("application/json") }
    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = createJsonDocContract
    ) { pickedUri: Uri? ->
        if (pickedUri != null) {
            takePersistableUriPermissionBestEffort(context.contentResolver, pickedUri)

            vm.saveToUri(
                newUri = pickedUri,
                formatting = formatting,
                onSuccess = {
                    Toast.makeText(context, savedToast, Toast.LENGTH_SHORT).show()
                    scope.launch {
                        try {
                            val desc = container.fileRepository.getDescriptor(pickedUri)
                            container.recentFilesRepository.addRecent(
                                RecentFileItem(
                                    uriString = pickedUri.toString(),
                                    displayName = desc.displayName,
                                    sizeBytes = desc.sizeBytes,
                                    viewerType = ViewerType.JSON,
                                    timestamp = System.currentTimeMillis()
                                )
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                        }
                    }
                },
                onFailure = { error ->
                    val detail = error.bodyText().asString(context)
                    Toast.makeText(
                        context,
                        resources.getString(R.string.toast_save_failed, detail),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }
    }

    when (uiState) {
        is JsonViewerUiState.Loading -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
        is JsonViewerUiState.Tree -> {
            JsonViewerScreen(
                title = uiState.title,
                rawJson = uiState.rawJson,
                rows = uiState.rows,
                onBack = onBack,
                isTreeMode = uiState.isTreeMode,
                onSetTreeMode = { vm.setDisplayMode(it) },
                isEditing = uiState.isEditing,
                isSaving = uiState.isSaving,
                isDirty = uiState.isDirty,
                canEdit = uiState.canEdit,
                canPrettyFormat = uiState.canPrettyFormat,
                editError = uiState.editError,
                wrapLines = wrapLines,
                showLineNumbers = showLineNumbers,
                onToggleEdit = { vm.toggleEditMode(it) },
                onDiscardEdit = { vm.discardEdit() },
                onDismissEditError = { vm.dismissEditError() },
                onTextChange = { vm.updateRawText(it) },
                onSave = {
                    if (!vm.hasFileUri()) {
                        saveAsLauncher.launch(vm.getSuggestedFileName())
                    } else {
                        vm.saveContent(
                            formatting = formatting,
                            onSuccess = { Toast.makeText(context, savedToast, Toast.LENGTH_SHORT).show() },
                            onFailure = { error ->
                                val detail = error.bodyText().asString(context)
                                Toast.makeText(
                                    context,
                                    resources.getString(R.string.toast_save_failed, detail),
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onNeedSaveAs = {
                                Toast.makeText(context, saveAsHintToast, Toast.LENGTH_SHORT).show()
                                saveAsLauncher.launch(vm.getSuggestedFileName())
                            }
                        )
                    }
                },
                onToggleNode = { vm.toggleNode(it) },
                onExpandAll = { vm.expandAll() },
                onCollapseAll = { vm.collapseAll() },
                onFormat = { vm.formatJson(formatting) },
                onMinify = { vm.minifyJson() }
            )
        }
        is JsonViewerUiState.Error -> {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                FwErrorPanel(error = uiState.error, modifier = Modifier.weight(1f)) {
                    Spacer(Modifier.padding(8.dp))
                    if (onViewAsText != null &&
                        (uiState.error is FwError.JsonSyntax || uiState.error is FwError.JsonTooDeep ||
                            uiState.error is FwError.TooLarge || uiState.error is FwError.OutOfMemory)
                    ) {
                        Button(onClick = { onViewAsText() }) {
                            Text(stringResource(R.string.action_open_as_text))
                        }
                    }
                }
                OutlinedButton(onClick = onBack, modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.action_back))
                }
            }
        }
    }
}

@Composable
internal fun RenderTextViewerState(
    uiState: TextViewerUiState,
    vm: TextViewerViewModel,
    wrapLines: Boolean,
    showLineNumbers: Boolean,
    onBack: () -> Unit,
    formatting: FormattingPreferences = FormattingPreferences()
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = context.applicationContext as FileWiseApplication
    val container = app.container
    val scope = rememberCoroutineScope()
    val savedToast = stringResource(R.string.toast_saved)
    val saveAsHintToast = stringResource(R.string.err_save_permission_denied)
    val copiedToast = stringResource(R.string.toast_copied)
    val capFormatted = remember { formatBytes(TextViewerViewModel.SAFE_IPC_TEXT_MAX_BYTES) }
    val copyTooLargeToast = stringResource(R.string.toast_content_too_large_copy, capFormatted)
    val shareTooLargeToast = stringResource(R.string.toast_content_too_large_share, capFormatted)

    val resolvedMime = when (uiState) {
        is TextViewerUiState.Ready -> remember(uiState.title) { vm.getMimeType() }
        is TextViewerUiState.Editing -> remember(uiState.title) { vm.getMimeType() }
        else -> "text/plain"
    }
    val createDocContract = remember(resolvedMime) { ActivityResultContracts.CreateDocument(resolvedMime) }
    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = createDocContract
    ) { pickedUri: Uri? ->
        if (pickedUri != null) {
            takePersistableUriPermissionBestEffort(context.contentResolver, pickedUri)

            vm.saveToUri(
                newUri = pickedUri,
                formatting = formatting,
                onSuccess = {
                    Toast.makeText(context, savedToast, Toast.LENGTH_SHORT).show()
                    scope.launch {
                        try {
                            val desc = container.fileRepository.getDescriptor(pickedUri)
                            container.recentFilesRepository.addRecent(
                                RecentFileItem(
                                    uriString = pickedUri.toString(),
                                    displayName = desc.displayName,
                                    sizeBytes = desc.sizeBytes,
                                    viewerType = ViewerType.TEXT,
                                    timestamp = System.currentTimeMillis()
                                )
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                        }
                    }
                },
                onFailure = { error ->
                    val detail = error.bodyText().asString(context)
                    Toast.makeText(
                        context,
                        resources.getString(R.string.toast_save_failed, detail),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }
    }

    val handleSaveEdit = {
        if (!vm.hasFileUri()) {
            saveAsLauncher.launch(vm.getSuggestedFileName())
        } else {
            vm.saveEdit(
                formatting = formatting,
                onSuccess = { Toast.makeText(context, savedToast, Toast.LENGTH_SHORT).show() },
                onFailure = { error ->
                    val detail = error.bodyText().asString(context)
                    Toast.makeText(
                        context,
                        resources.getString(R.string.toast_save_failed, detail),
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onNeedSaveAs = {
                    Toast.makeText(context, saveAsHintToast, Toast.LENGTH_SHORT).show()
                    saveAsLauncher.launch(vm.getSuggestedFileName())
                }
            )
        }
    }

    fun safeCopyText(text: String) {
        if (text.length.toLong() > TextViewerViewModel.SAFE_IPC_TEXT_MAX_BYTES) {
            Toast.makeText(context, copyTooLargeToast, Toast.LENGTH_SHORT).show()
            return
        }
        val ok = runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("text", text))
        }.isSuccess
        Toast.makeText(context, if (ok) copiedToast else copyTooLargeToast, Toast.LENGTH_SHORT).show()
    }

    fun safeShareText(text: String) {
        if (text.length.toLong() > TextViewerViewModel.SAFE_IPC_TEXT_MAX_BYTES) {
            Toast.makeText(context, shareTooLargeToast, Toast.LENGTH_SHORT).show()
            return
        }
        val ok = runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                putExtra(Intent.EXTRA_TEXT, text)
                type = "text/plain"
            }
            context.startActivity(Intent.createChooser(sendIntent, null))
        }.isSuccess
        if (!ok) {
            Toast.makeText(context, shareTooLargeToast, Toast.LENGTH_SHORT).show()
        }
    }

    when (uiState) {
        is TextViewerUiState.Loading,
        is TextViewerUiState.Indexing,
        is TextViewerUiState.Ready,
        is TextViewerUiState.Editing -> {
            // 单一调用点承载全部非错误状态，进出编辑态保留 LazyListState 与搜索栏状态
            TextViewerScreen(
                uiState = uiState,
                actions = TextViewerActions(
                    loadPage = { page -> vm.pageLines(page) },
                    ensurePages = { vm.ensurePages(it) },
                    onSearch = { vm.search(it) },
                    onClearSearch = { vm.clearSearch() },
                    onCharsetChange = { vm.setCharset(it) },
                    onStartEdit = { vm.startEdit() },
                    onCancelEdit = { vm.cancelEdit() },
                    onEditTextChange = { vm.updateEditText(it) },
                    onSaveEdit = handleSaveEdit,
                    onFormatEdit = { vm.formatEdit(formatting) },
                    onMinifyEdit = { vm.minifyEdit() },
                    onFormatReady = { vm.formatReady(formatting) },
                    onMinifyReady = { vm.minifyReady() },
                    onToggleSpecialMode = { vm.setSpecialModeActive(it) },
                    onCopyAll = {
                        if (uiState is TextViewerUiState.Editing) {
                            safeCopyText(uiState.text)
                        } else {
                            vm.copyAll(
                                onSuccess = ::safeCopyText,
                                onFailure = { Toast.makeText(context, copyTooLargeToast, Toast.LENGTH_SHORT).show() }
                            )
                        }
                    },
                    onShare = {
                        if (uiState is TextViewerUiState.Editing) {
                            safeShareText(uiState.text)
                        } else {
                            vm.share(
                                onSuccess = ::safeShareText,
                                onFailure = { Toast.makeText(context, shareTooLargeToast, Toast.LENGTH_SHORT).show() }
                            )
                        }
                    },
                    onBack = onBack
                ),
                wrapLines = wrapLines,
                showLineNumbers = showLineNumbers
            )
        }
        is TextViewerUiState.Error -> {
            val isThreat = uiState.error is FwError.SecurityThreat
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                FwErrorPanel(error = uiState.error, modifier = Modifier.weight(1f)) {
                    if (isThreat) {
                        Spacer(Modifier.padding(8.dp))
                        Text(
                            text = stringResource(R.string.security_badge_offline),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                OutlinedButton(onClick = onBack, modifier = Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.action_back))
                }
            }
        }
    }
}
