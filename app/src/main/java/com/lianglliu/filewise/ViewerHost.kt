package com.lianglliu.filewise

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.designsystem.R
import com.lianglliu.filewise.core.designsystem.bodyText
import com.lianglliu.filewise.core.designsystem.components.FwErrorScaffold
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

/** 查看器内实时修改显示偏好（字号/换行/行号）的回调包。 */
internal data class ViewerDisplayCallbacks(
    val onSetFontSizeSp: (Int) -> Unit = {},
    val onSetWrapLines: (Boolean) -> Unit = {},
    val onSetShowLineNumbers: (Boolean) -> Unit = {}
)

/**
 * URI 模式查看器宿主：
 * - 单次 IPC 联合预检（安全扫描 + 类型判定 + 描述符读取）；
 * - 统一使用 FwErrorScaffold（带 TopAppBar）呈现所有错误与安全拦截状态；
 * - 全部状态使用 rememberSaveable 跨屏幕旋转保留，并将显示设置实时联动 DataStore。
 */
@Composable
internal fun ViewerUriHost(
    uri: Uri,
    sessionKey: String,
    editorFontSizeSp: Int,
    wrapLines: Boolean,
    showLineNumbers: Boolean,
    displayCallbacks: ViewerDisplayCallbacks,
    onBack: () -> Unit,
    onSystemBarsDarkOverride: (Boolean?) -> Unit = {},
    formatting: FormattingPreferences = FormattingPreferences()
) {
    val context = LocalContext.current
    val app = context.applicationContext as FileWiseApplication
    val container = app.container
    val scope = rememberCoroutineScope()

    var currentUriKey by rememberSaveable(sessionKey) { mutableStateOf(uri.toString()) }
    var inspectTrigger by rememberSaveable(sessionKey) { mutableIntStateOf(0) }
    var resolvedTypeName by rememberSaveable(sessionKey) { mutableStateOf<String?>(null) }
    var resolvedDisplayName by rememberSaveable(sessionKey) { mutableStateOf(uri.lastPathSegment.orEmpty()) }
    var forceText by rememberSaveable(sessionKey) { mutableStateOf(false) }
    var bypassedThreat by rememberSaveable(sessionKey) { mutableStateOf(false) }
    var recordedRecentUri by rememberSaveable(sessionKey) { mutableStateOf<String?>(null) }
    var resolveError by remember(sessionKey, currentUriKey, inspectTrigger) { mutableStateOf<FwError?>(null) }

    val resolvedType = resolvedTypeName?.let { runCatching { ViewerType.valueOf(it) }.getOrNull() }
    val activeUri = remember(currentUriKey) { currentUriKey.toUri() }

    val openDocContract = remember { ActivityResultContracts.OpenDocument() }
    val reopenPicker = rememberLauncherForActivityResult(
        contract = openDocContract
    ) { picked: Uri? ->
        if (picked != null) {
            takePersistableUriPermissionBestEffort(context.contentResolver, picked)
            resolvedTypeName = null
            resolvedDisplayName = picked.lastPathSegment.orEmpty()
            resolveError = null
            forceText = false
            bypassedThreat = false
            recordedRecentUri = null
            currentUriKey = picked.toString()
            inspectTrigger++
        }
    }

    LaunchedEffect(currentUriKey, resolvedTypeName, bypassedThreat, inspectTrigger) {
        if (resolvedTypeName != null) return@LaunchedEffect
        resolveError = null
        when (val inspected = container.fileRepository.inspectUri(activeUri)) {
            is FwResult.Failure -> {
                resolveError = inspected.error
            }
            is FwResult.Success -> {
                val info = inspected.data
                resolvedDisplayName = info.descriptor.displayName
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
        if (resolveError != null || resolvedType != ViewerType.IMAGE) {
            onSystemBarsDarkOverride(null)
        }
    }

    when {
        resolveError != null -> {
            val isThreat = resolveError is FwError.SecurityThreat
            FwErrorScaffold(
                error = resolveError!!,
                title = resolvedDisplayName,
                onBack = onBack
            ) {
                if (isThreat) {
                    Button(
                        onClick = {
                            bypassedThreat = true
                            resolvedTypeName = ViewerType.HEX.name
                            resolveError = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.action_open_safe_hex))
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.security_badge_offline),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Button(
                        onClick = { reopenPicker.launch(arrayOf("*/*")) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.home_open_file))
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
                    initialTitle = resolvedDisplayName.ifBlank { activeUri.lastPathSegment ?: "" },
                    limits = container.limits
                )
            }
            val vm: JsonViewerViewModel = viewModel(key = vmKey, factory = factory)
            RenderJsonViewerState(
                uiState = vm.uiState.collectAsStateWithLifecycle().value,
                vm = vm,
                editorFontSizeSp = editorFontSizeSp,
                wrapLines = wrapLines,
                showLineNumbers = showLineNumbers,
                displayCallbacks = displayCallbacks,
                onBack = onBack,
                onViewAsText = { forceText = true },
                formatting = formatting,
                errorTitle = resolvedDisplayName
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
            val imageSnackbarHost = remember { SnackbarHostState() }
            val shareFailedMsg = stringResource(R.string.toast_share_failed)
            val canShareImage = activeUri.scheme.equals("content", ignoreCase = true)
            when (val state = imgState) {
                is ImageViewerUiState.Loading -> {
                    LaunchedEffect(Unit) { onSystemBarsDarkOverride(true) }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF0E1117)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                is ImageViewerUiState.Ready -> {
                    ImageViewerScreen(
                        uiState = state,
                        onBack = onBack,
                        snackbarHostState = imageSnackbarHost,
                        onSystemBarsDarkChange = { dark -> onSystemBarsDarkOverride(dark) },
                        onShare = if (canShareImage) {
                            {
                                val ok = runCatching {
                                    val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = state.mimeType?.takeIf { it.startsWith("image/", ignoreCase = true) } ?: "image/*"
                                        putExtra(Intent.EXTRA_STREAM, activeUri)
                                        clipData = ClipData.newRawUri(state.title, activeUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(sendIntent, state.title))
                                }.isSuccess
                                if (!ok) {
                                    scope.launch {
                                        imageSnackbarHost.currentSnackbarData?.dismiss()
                                        imageSnackbarHost.showSnackbar(shareFailedMsg)
                                    }
                                }
                            }
                        } else {
                            null
                        }
                    )
                }
                is ImageViewerUiState.Error -> {
                    LaunchedEffect(Unit) { onSystemBarsDarkOverride(null) }
                    FwErrorScaffold(
                        error = state.error,
                        title = resolvedDisplayName,
                        onBack = onBack
                    ) {
                        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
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
            val loadedPages by vm.loadedPages.collectAsStateWithLifecycle()
            val failedPages by vm.failedPages.collectAsStateWithLifecycle()
            when (val state = hexState) {
                is HexViewerUiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
                is HexViewerUiState.Ready -> {
                    HexViewerScreen(
                        uiState = state,
                        loadedPages = loadedPages,
                        failedPages = failedPages,
                        ensurePages = { vm.ensurePages(it) },
                        onRetryPage = { vm.retryPage(it) },
                        onBack = onBack,
                        editorFontSizeSp = editorFontSizeSp,
                        onSetEditorFontSizeSp = displayCallbacks.onSetFontSizeSp
                    )
                }
                is HexViewerUiState.Error -> {
                    FwErrorScaffold(
                        error = state.error,
                        title = resolvedDisplayName,
                        onBack = onBack
                    ) {
                        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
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
                    initialTitle = resolvedDisplayName,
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
                editorFontSizeSp = editorFontSizeSp,
                wrapLines = wrapLines,
                showLineNumbers = showLineNumbers,
                displayCallbacks = displayCallbacks,
                onBack = onBack,
                formatting = formatting,
                errorTitle = resolvedDisplayName
            )
        }
    }
}

@Composable
internal fun RenderJsonViewerState(
    uiState: JsonViewerUiState,
    vm: JsonViewerViewModel,
    editorFontSizeSp: Int,
    wrapLines: Boolean = true,
    showLineNumbers: Boolean = true,
    displayCallbacks: ViewerDisplayCallbacks = ViewerDisplayCallbacks(),
    onBack: () -> Unit,
    onViewAsText: (() -> Unit)? = null,
    formatting: FormattingPreferences = FormattingPreferences(),
    errorTitle: String = ""
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = context.applicationContext as FileWiseApplication
    val container = app.container
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val savedMsg = stringResource(R.string.toast_saved)
    var showReadOnlySaveAsDialog by rememberSaveable { mutableStateOf(false) }

    fun showMessage(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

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
                    showMessage(savedMsg)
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
                    showMessage(resources.getString(R.string.toast_save_failed, detail))
                }
            )
        }
    }

    if (showReadOnlySaveAsDialog) {
        ReadOnlySaveAsDialog(
            onConfirm = {
                showReadOnlySaveAsDialog = false
                saveAsLauncher.launch(vm.getSuggestedFileName())
            },
            onDismiss = { showReadOnlySaveAsDialog = false }
        )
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
                rawLines = uiState.rawLines,
                rawByteSize = uiState.rawByteSize,
                editRevision = uiState.editRevision,
                onBack = onBack,
                snackbarHostState = snackbarHostState,
                isTreeMode = uiState.isTreeMode,
                onSetTreeMode = { vm.setDisplayMode(it) },
                isEditing = uiState.isEditing,
                isSaving = uiState.isSaving,
                isDirty = uiState.isDirty,
                canEdit = uiState.canEdit,
                canPrettyFormat = uiState.canPrettyFormat,
                editError = uiState.editError,
                editorFontSizeSp = editorFontSizeSp,
                wrapLines = wrapLines,
                showLineNumbers = showLineNumbers,
                onSetEditorFontSizeSp = displayCallbacks.onSetFontSizeSp,
                onSetWrapLines = displayCallbacks.onSetWrapLines,
                onSetShowLineNumbers = displayCallbacks.onSetShowLineNumbers,
                searchQuery = uiState.searchQuery,
                searchCaseSensitive = uiState.searchCaseSensitive,
                matchNodeIds = uiState.matchNodeIds,
                matchRawLines = uiState.matchRawLines,
                currentMatchIndex = uiState.currentMatchIndex,
                inspectedNode = uiState.inspectedNode,
                onSearch = { q, cs -> vm.search(q, cs) },
                onClearSearch = { vm.clearSearch() },
                onJumpToMatch = { vm.jumpToMatch(it) },
                onInspectNode = { vm.inspectNode(it) },
                onDismissInspector = { vm.dismissInspector() },
                onToggleEdit = { vm.toggleEditMode(it) },
                onDiscardEdit = { vm.discardEdit() },
                onDismissEditError = { vm.dismissEditError() },
                onTextChange = { vm.updateRawText(it) },
                onSave = {
                    vm.saveContent(
                        formatting = formatting,
                        onSuccess = { showMessage(savedMsg) },
                        onFailure = { error ->
                            val msg = if (error is FwError.JsonSyntax) {
                                resources.getString(R.string.json_save_invalid_hint)
                            } else {
                                resources.getString(R.string.toast_save_failed, error.bodyText().asString(context))
                            }
                            showMessage(msg)
                        },
                        onNeedSaveAs = {
                            if (vm.hasFileUri()) {
                                showReadOnlySaveAsDialog = true
                            } else {
                                saveAsLauncher.launch(vm.getSuggestedFileName())
                            }
                        }
                    )
                },
                onSaveAs = {
                    vm.validateForSaveAs(
                        onValid = { saveAsLauncher.launch(vm.getSuggestedFileName()) },
                        onInvalid = { showMessage(resources.getString(R.string.json_save_invalid_hint)) }
                    )
                },
                onViewAsText = onViewAsText,
                onToggleNode = { vm.toggleNode(it) },
                onExpandAll = { vm.expandAll() },
                onCollapseAll = { vm.collapseAll() },
                onFormat = { vm.formatJson(formatting) },
                onMinify = { vm.minifyJson() }
            )
        }
        is JsonViewerUiState.Error -> {
            FwErrorScaffold(
                error = uiState.error,
                title = errorTitle,
                onBack = onBack
            ) {
                if (onViewAsText != null &&
                    (uiState.error is FwError.JsonSyntax || uiState.error is FwError.JsonTooDeep ||
                        uiState.error is FwError.TooLarge || uiState.error is FwError.OutOfMemory)
                ) {
                    Button(
                        onClick = { onViewAsText() },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.action_open_as_text))
                    }
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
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
    editorFontSizeSp: Int,
    wrapLines: Boolean,
    showLineNumbers: Boolean,
    displayCallbacks: ViewerDisplayCallbacks = ViewerDisplayCallbacks(),
    onBack: () -> Unit,
    formatting: FormattingPreferences = FormattingPreferences(),
    errorTitle: String = ""
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = context.applicationContext as FileWiseApplication
    val container = app.container
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val loadedPages by vm.loadedPages.collectAsStateWithLifecycle()

    val savedMsg = stringResource(R.string.toast_saved)
    val copiedMsg = stringResource(R.string.toast_copied)
    val capFormatted = remember { formatBytes(TextViewerViewModel.SAFE_IPC_TEXT_MAX_BYTES) }
    val copyTooLargeMsg = stringResource(R.string.toast_content_too_large_copy, capFormatted)
    val shareTooLargeMsg = stringResource(R.string.toast_content_too_large_share, capFormatted)
    var showReadOnlySaveAsDialog by rememberSaveable { mutableStateOf(false) }

    fun showMessage(msg: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(msg)
        }
    }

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
                    showMessage(savedMsg)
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
                    showMessage(resources.getString(R.string.toast_save_failed, detail))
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
                onSuccess = { showMessage(savedMsg) },
                onFailure = { error ->
                    val detail = error.bodyText().asString(context)
                    showMessage(resources.getString(R.string.toast_save_failed, detail))
                },
                onNeedSaveAs = {
                    showReadOnlySaveAsDialog = true
                }
            )
        }
    }

    if (showReadOnlySaveAsDialog) {
        ReadOnlySaveAsDialog(
            onConfirm = {
                showReadOnlySaveAsDialog = false
                saveAsLauncher.launch(vm.getSuggestedFileName())
            },
            onDismiss = { showReadOnlySaveAsDialog = false }
        )
    }

    fun safeCopyText(text: String) {
        if (text.length.toLong() * 2L > TextViewerViewModel.SAFE_IPC_TEXT_MAX_BYTES) {
            showMessage(copyTooLargeMsg)
            return
        }
        val ok = runCatching {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("text", text))
        }.isSuccess
        showMessage(if (ok) copiedMsg else copyTooLargeMsg)
    }

    fun safeShareText(text: String) {
        if (text.length.toLong() * 2L > TextViewerViewModel.SAFE_IPC_TEXT_MAX_BYTES) {
            showMessage(shareTooLargeMsg)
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
            showMessage(shareTooLargeMsg)
        }
    }

    when (uiState) {
        is TextViewerUiState.Loading,
        is TextViewerUiState.Indexing,
        is TextViewerUiState.Ready,
        is TextViewerUiState.Editing -> {
            TextViewerScreen(
                uiState = uiState,
                loadedPages = loadedPages,
                snackbarHostState = snackbarHostState,
                editorFontSizeSp = editorFontSizeSp,
                wrapLines = wrapLines,
                showLineNumbers = showLineNumbers,
                actions = TextViewerActions(
                    ensurePages = { vm.ensurePages(it) },
                    onSearch = { q, ignoreCase -> vm.search(q, ignoreCase) },
                    onClearSearch = { vm.clearSearch() },
                    onCharsetChange = { vm.setCharset(it) },
                    onStartEdit = { vm.startEdit() },
                    onCancelEdit = { vm.cancelEdit() },
                    onEditTextChange = { vm.updateEditText(it) },
                    onSaveEdit = handleSaveEdit,
                    onSaveAs = { saveAsLauncher.launch(vm.getSuggestedFileName()) },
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
                                onFailure = { showMessage(copyTooLargeMsg) }
                            )
                        }
                    },
                    onCopySnippet = ::safeCopyText,
                    onShare = {
                        if (uiState is TextViewerUiState.Editing) {
                            safeShareText(uiState.text)
                        } else {
                            vm.share(
                                onSuccess = ::safeShareText,
                                onFailure = { showMessage(shareTooLargeMsg) }
                            )
                        }
                    },
                    onSetEditorFontSizeSp = displayCallbacks.onSetFontSizeSp,
                    onSetWrapLines = displayCallbacks.onSetWrapLines,
                    onSetShowLineNumbers = displayCallbacks.onSetShowLineNumbers,
                    onBack = onBack
                )
            )
        }
        is TextViewerUiState.Error -> {
            val isThreat = uiState.error is FwError.SecurityThreat
            FwErrorScaffold(
                error = uiState.error,
                title = errorTitle,
                onBack = onBack
            ) {
                if (isThreat) {
                    Text(
                        text = stringResource(R.string.security_badge_offline),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(12.dp))
                }
                OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.action_back))
                }
            }
        }
    }
}

@Composable
private fun ReadOnlySaveAsDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.dialog_save_as_readonly_title)) },
        text = { Text(stringResource(R.string.err_save_permission_denied)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.action_save_as))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_clear_dialog_cancel))
            }
        }
    )
}
