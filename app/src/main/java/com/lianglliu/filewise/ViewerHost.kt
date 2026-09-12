package com.lianglliu.filewise

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.designsystem.FwErrorPanel
import com.lianglliu.filewise.core.designsystem.R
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
import kotlinx.coroutines.launch

/**
 * URI 查看宿主：类型解析 → 记录最近列表 → 分发查看器；
 * 错误统一走 FwErrorPanel 并提供操作出路。
 */
@Composable
internal fun ViewerUriHost(
    uri: Uri,
    wrapLines: Boolean,
    showLineNumbers: Boolean,
    tabSize: Int,
    onBack: () -> Unit,
    formatting: FormattingPreferences = FormattingPreferences(tabSize = tabSize)
) {
    val context = LocalContext.current
    val app = context.applicationContext as FileWiseApplication
    val container = app.container
    val scope = rememberCoroutineScope()

    var resolvedType by remember { mutableStateOf<ViewerType?>(null) }
    var resolveError by remember { mutableStateOf<FwError?>(null) }
    var forceText by remember { mutableStateOf(false) }
    var currentUriKey by remember { mutableStateOf(uri.toString()) }
    val activeUri = Uri.parse(currentUriKey)

    // SAF 重新选取文件的动作出路
    val reopenPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { picked: Uri? ->
        if (picked != null) {
            try {
                context.contentResolver.takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Throwable) {}
            resolvedType = null
            resolveError = null
            forceText = false
            currentUriKey = picked.toString() // key 变化驱动重新解析
        }
    }

    LaunchedEffect(currentUriKey) {
        resolveError = null
        // 1. 安全扫描预检：严防伪装二进制可执行程序、已知病毒特征码（EICAR）及破坏性恶意脚本
        val secResult = runCatching { container.fileRepository.scanSecurity(activeUri) }.getOrNull()
        if (secResult is com.lianglliu.filewise.core.domain.security.SecurityScanResult.ThreatDetected) {
            resolveError = secResult.toFwError()
            return@LaunchedEffect
        }

        val res = runCatching { container.fileRepository.resolveViewerType(activeUri) }
        val type = res.getOrNull()
        if (type != null) {
            resolvedType = type
            scope.launch {
                try {
                    val descriptor = container.fileRepository.getDescriptor(activeUri)
                    container.recentFilesRepository.addRecent(
                        RecentFileItem(
                            uriString = activeUri.toString(),
                            displayName = descriptor.displayName,
                            sizeBytes = descriptor.sizeBytes,
                            viewerType = type,
                            timestamp = System.currentTimeMillis()
                        )
                    )
                } catch (_: Throwable) {}
            }
        } else {
            val ex = res.exceptionOrNull()
            resolveError = when (ex) {
                is SecurityException -> FwError.UriExpired
                is java.io.FileNotFoundException -> FwError.NotFound()
                else -> FwError.Io(ex?.message)
            }
        }
    }

    when {
        resolveError != null -> {
            val isThreat = resolveError is FwError.SecurityThreat
            Column(Modifier.fillMaxSize()) {
                FwErrorPanel(error = resolveError!!, modifier = Modifier.weight(1f)) {
                    androidx.compose.foundation.layout.Spacer(Modifier.padding(8.dp))
                    if (isThreat) {
                        Button(
                            onClick = {
                                resolvedType = ViewerType.HEX
                                resolveError = null
                            }
                        ) {
                            Text(stringResource(R.string.action_open_safe_hex))
                        }
                        androidx.compose.foundation.layout.Spacer(Modifier.padding(4.dp))
                        OutlinedButton(onClick = onBack) {
                            Text(stringResource(R.string.action_back))
                        }
                    } else {
                        Button(onClick = { reopenPicker.launch(arrayOf("*/*")) }) {
                            Text(stringResource(R.string.home_open_file))
                        }
                        androidx.compose.foundation.layout.Spacer(Modifier.padding(4.dp))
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
            val vm: JsonViewerViewModel = viewModel(
                key = currentUriKey,
                factory = JsonViewerViewModel.provideFactory(
                    uri = activeUri,
                    initialRawJson = null,
                    fileRepository = container.fileRepository,
                    dispatchers = container.dispatchers,
                    initialTitle = activeUri.lastPathSegment ?: ""
                )
            )
            RenderJsonViewerState(
                uiState = vm.uiState.collectAsStateWithLifecycle().value,
                vm = vm,
                tabSize = tabSize,
                onBack = onBack,
                onViewAsText = { forceText = true },
                formatting = formatting
            )
        }
        resolvedType == ViewerType.IMAGE -> {
            val vm: ImageViewerViewModel = viewModel(
                key = currentUriKey,
                factory = ImageViewerViewModel.provideFactory(
                    uri = activeUri,
                    fileRepository = container.fileRepository,
                    dispatchers = container.dispatchers,
                    limits = container.limits
                )
            )
            val imgState by vm.uiState.collectAsStateWithLifecycle()
            when (val state = imgState) {
                is ImageViewerUiState.Loading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
                is ImageViewerUiState.Ready -> {
                    ImageViewerScreen(uiState = state, onBack = onBack)
                }
                is ImageViewerUiState.Error -> {
                    Column(Modifier.fillMaxSize()) {
                        FwErrorPanel(error = state.error, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = onBack, modifier = Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.action_back))
                        }
                    }
                }
            }
        }
        resolvedType == ViewerType.HEX -> {
            val vm: HexViewerViewModel = viewModel(
                key = currentUriKey,
                factory = HexViewerViewModel.provideFactory(
                    uri = activeUri,
                    fileRepository = container.fileRepository,
                    dispatchers = container.dispatchers,
                    limits = container.limits
                )
            )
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
                    Column(Modifier.fillMaxSize()) {
                        FwErrorPanel(error = state.error, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = onBack, modifier = Modifier.padding(16.dp)) {
                            Text(stringResource(R.string.action_back))
                        }
                    }
                }
            }
        }
        else -> {
            val vm: TextViewerViewModel = viewModel(
                key = currentUriKey,
                factory = TextViewerViewModel.provideFactory(
                    uri = activeUri,
                    initialText = null,
                    initialTitle = "",
                    fileRepository = container.fileRepository,
                    dispatchers = container.dispatchers,
                    limits = container.limits,
                    charsetDetector = container.charsetDetector
                )
            )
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
    onBack: () -> Unit,
    onViewAsText: (() -> Unit)? = null,
    formatting: FormattingPreferences = FormattingPreferences(tabSize = tabSize)
) {
    val context = LocalContext.current
    val app = context.applicationContext as FileWiseApplication
    val container = app.container
    val scope = rememberCoroutineScope()
    val savedToast = stringResource(R.string.toast_saved)

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { pickedUri: Uri? ->
        if (pickedUri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    pickedUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Throwable) {}

            vm.saveToUri(
                newUri = pickedUri,
                onSuccess = {
                    Toast.makeText(context, savedToast, Toast.LENGTH_SHORT).show()
                    scope.launch {
                        runCatching {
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
                        }
                    }
                },
                onFailure = { error ->
                    Toast.makeText(context, context.getString(R.string.toast_save_failed, error), Toast.LENGTH_SHORT).show()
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
                onToggleEdit = { vm.toggleEditMode(it) },
                onTextChange = { vm.updateRawText(it) },
                onSave = {
                    if (!vm.hasFileUri()) {
                        saveAsLauncher.launch(vm.getSuggestedFileName())
                    } else {
                        vm.saveContent(
                            onSuccess = { Toast.makeText(context, savedToast, Toast.LENGTH_SHORT).show() },
                            onFailure = { error ->
                                Toast.makeText(context, context.getString(R.string.toast_save_failed, error), Toast.LENGTH_SHORT).show()
                            },
                            onNeedSaveAs = {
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
            Column(Modifier.fillMaxSize()) {
                FwErrorPanel(error = uiState.error, modifier = Modifier.weight(1f)) {
                    androidx.compose.foundation.layout.Spacer(Modifier.padding(8.dp))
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
    val app = context.applicationContext as FileWiseApplication
    val container = app.container
    val scope = rememberCoroutineScope()
    val savedToast = stringResource(R.string.toast_saved)
    val copiedToast = stringResource(R.string.toast_copied)
    val tooLargeToast = stringResource(R.string.err_too_large_title)

    val saveAsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(vm.getMimeType())
    ) { pickedUri: Uri? ->
        if (pickedUri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    pickedUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            } catch (_: Throwable) {}

            vm.saveToUri(
                newUri = pickedUri,
                formatting = formatting,
                onSuccess = {
                    Toast.makeText(context, savedToast, Toast.LENGTH_SHORT).show()
                    scope.launch {
                        runCatching {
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
                        }
                    }
                },
                onFailure = { error ->
                    Toast.makeText(context, context.getString(R.string.toast_save_failed, error), Toast.LENGTH_SHORT).show()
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
                    Toast.makeText(context, context.getString(R.string.toast_save_failed, error), Toast.LENGTH_SHORT).show()
                },
                onNeedSaveAs = {
                    saveAsLauncher.launch(vm.getSuggestedFileName())
                }
            )
        }
    }

    when (uiState) {
        is TextViewerUiState.Loading, is TextViewerUiState.Indexing, is TextViewerUiState.Ready -> {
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
                        vm.copyAll(
                            onSuccess = { text ->
                                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                    as android.content.ClipboardManager
                                clipboard.setPrimaryClip(
                                    android.content.ClipData.newPlainText("text", text)
                                )
                                Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                            },
                            onFailure = { Toast.makeText(context, tooLargeToast, Toast.LENGTH_SHORT).show() }
                        )
                    },
                    onShare = {
                        vm.share(
                            onSuccess = { text ->
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    putExtra(Intent.EXTRA_TEXT, text)
                                    type = "text/plain"
                                }
                                context.startActivity(Intent.createChooser(sendIntent, null))
                            },
                            onFailure = { Toast.makeText(context, tooLargeToast, Toast.LENGTH_SHORT).show() }
                        )
                    },
                    onBack = onBack
                ),
                wrapLines = wrapLines,
                showLineNumbers = showLineNumbers
            )
        }
        is TextViewerUiState.Editing -> {
            TextViewerScreen(
                uiState = uiState,
                actions = TextViewerActions(
                    loadPage = { emptyList() },
                    onCancelEdit = { vm.cancelEdit() },
                    onEditTextChange = { vm.updateEditText(it) },
                    onSaveEdit = handleSaveEdit,
                    onFormatEdit = { vm.formatEdit() },
                    onMinifyEdit = { vm.minifyEdit() },
                    onCopyAll = {
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                            as android.content.ClipboardManager
                        clipboard.setPrimaryClip(
                            android.content.ClipData.newPlainText("text", uiState.text)
                        )
                        Toast.makeText(context, copiedToast, Toast.LENGTH_SHORT).show()
                    },
                    onShare = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            putExtra(Intent.EXTRA_TEXT, uiState.text)
                            type = "text/plain"
                        }
                        context.startActivity(Intent.createChooser(sendIntent, null))
                    },
                    onBack = onBack
                ),
                wrapLines = wrapLines,
                showLineNumbers = showLineNumbers
            )
        }
        is TextViewerUiState.Error -> {
            val isThreat = uiState.error is FwError.SecurityThreat
            Column(Modifier.fillMaxSize()) {
                FwErrorPanel(error = uiState.error, modifier = Modifier.weight(1f)) {
                    if (isThreat) {
                        androidx.compose.foundation.layout.Spacer(Modifier.padding(8.dp))
                        Text(
                            text = stringResource(R.string.security_badge_offline),
                            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.primary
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
