package com.lianglliu.filewise.feature.viewer.json

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.data.file.FileRepository
import com.lianglliu.filewise.core.domain.json.JsonFormatter
import com.lianglliu.filewise.core.domain.json.JsonLexer
import com.lianglliu.filewise.core.domain.json.JsonRowItem
import com.lianglliu.filewise.core.domain.json.JsonTreeModel
import com.lianglliu.filewise.core.domain.security.FileSecurityScanner
import com.lianglliu.filewise.core.domain.security.SecurityScanResult
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.model.Limits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

sealed interface JsonViewerUiState {
    data object Loading : JsonViewerUiState
    data class Tree(
        val title: String,
        val rawJson: String,
        val rows: List<JsonRowItem>,
        val isTreeMode: Boolean = true,
        val isEditing: Boolean = false,
        val isSaving: Boolean = false,
        val isDirty: Boolean = false,
        val canEdit: Boolean = true,
        val canPrettyFormat: Boolean = true,
        val editError: FwError? = null
    ) : JsonViewerUiState
    data class Error(val error: FwError) : JsonViewerUiState
}

class JsonViewerViewModel(
    private val uri: Uri?,
    private val initialRawJson: String? = null,
    /** 内存源（剪贴板/示例）的标题；URI 路径由 descriptor.displayName 覆盖。必填以杜绝硬编码回退。 */
    private val initialTitle: String,
    private val fileRepository: FileRepository,
    private val dispatchers: DispatcherProvider,
    private val limits: Limits = Limits.DEFAULT,
    private val securityScanner: FileSecurityScanner = FileSecurityScanner()
) : ViewModel() {

    var activeUri: Uri? = uri
        private set

    fun hasFileUri(): Boolean = activeUri != null

    private var currentTitle: String = initialTitle

    fun getSuggestedFileName(): String {
        val base = currentTitle.ifBlank { "document.json" }
        return if (base.endsWith(".json", ignoreCase = true)) base else "$base.json"
    }

    private val _uiState = MutableStateFlow<JsonViewerUiState>(JsonViewerUiState.Loading)
    val uiState: StateFlow<JsonViewerUiState> = _uiState.asStateFlow()

    private var treeModel: JsonTreeModel? = null
    private var currentRawJson: String = initialRawJson ?: ""
    private var lastSavedRawJson: String = initialRawJson ?: ""
    private val treeMutex = Mutex()
    private val editMutex = Mutex()

    init {
        loadJson()
    }

    fun loadJson() {
        viewModelScope.launch {
            _uiState.value = JsonViewerUiState.Loading

            val raw: String
            val title: String

            if (initialRawJson != null) {
                val byteEstimate = initialRawJson.length.toLong() * 2L
                if (byteEstimate > limits.jsonTreeMax) {
                    _uiState.value = JsonViewerUiState.Error(FwError.TooLarge(byteEstimate, limits.jsonTreeMax))
                    return@launch
                }
                val scan = withContext(dispatchers.default) { securityScanner.scanContent(initialRawJson) }
                if (scan is SecurityScanResult.ThreatDetected) {
                    _uiState.value = JsonViewerUiState.Error(scan.toFwError())
                    return@launch
                }
                raw = initialRawJson
                title = initialTitle
            } else if (activeUri != null) {
                val targetUri = activeUri!!
                val descriptor = try {
                    fileRepository.getDescriptor(targetUri)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: SecurityException) {
                    _uiState.value = JsonViewerUiState.Error(FwError.UriExpired)
                    return@launch
                } catch (_: FileNotFoundException) {
                    _uiState.value = JsonViewerUiState.Error(FwError.NotFound())
                    return@launch
                } catch (t: Throwable) {
                    _uiState.value = JsonViewerUiState.Error(FwError.Io(t.message))
                    return@launch
                }
                title = descriptor.displayName
                when (val result = fileRepository.readFullText(targetUri, maxBytes = limits.jsonTreeMax)) {
                    is FwResult.Success -> raw = result.data
                    is FwResult.Failure -> {
                        _uiState.value = JsonViewerUiState.Error(result.error)
                        return@launch
                    }
                }
            } else {
                _uiState.value = JsonViewerUiState.Error(FwError.NotFound())
                return@launch
            }

            currentRawJson = raw
            lastSavedRawJson = raw
            currentTitle = title
            parseAndSetState(title, raw, targetEditing = false, keepEditorOnError = false)
        }
    }

    private suspend fun parseAndSetState(
        title: String,
        raw: String,
        targetEditing: Boolean,
        keepEditorOnError: Boolean,
        isTreeMode: Boolean = (_uiState.value as? JsonViewerUiState.Tree)?.isTreeMode ?: true
    ) {
        val parseResult = withContext(dispatchers.default) {
            try {
                JsonLexer(maxTokenChars = limits.jsonMaxTokenBytes.toInt()).parse(raw)
            } catch (_: OutOfMemoryError) {
                FwResult.Failure(FwError.OutOfMemory)
            }
        }
        when (parseResult) {
            is FwResult.Success -> {
                val model = JsonTreeModel(parseResult.data, raw)
                val rows = withContext(dispatchers.default) { model.buildVisibleRows() }
                treeMutex.withLock { treeModel = model }
                val rawBytesApprox = raw.length.toLong()
                _uiState.value = JsonViewerUiState.Tree(
                    title = title,
                    rawJson = raw,
                    rows = rows,
                    isTreeMode = isTreeMode,
                    isEditing = targetEditing,
                    isSaving = false,
                    isDirty = raw != lastSavedRawJson,
                    canEdit = rawBytesApprox <= limits.textFullLoadMax,
                    canPrettyFormat = rawBytesApprox <= limits.jsonPrettyMax,
                    editError = null
                )
            }
            is FwResult.Failure -> {
                if (keepEditorOnError && _uiState.value is JsonViewerUiState.Tree) {
                    // 编辑态遇语法错误：保留编辑器与用户未保存修改，在页内展示精确行列错误
                    _uiState.update { state ->
                        if (state is JsonViewerUiState.Tree) {
                            state.copy(
                                rawJson = raw,
                                isEditing = true,
                                isDirty = raw != lastSavedRawJson,
                                editError = parseResult.error
                            )
                        } else state
                    }
                } else {
                    _uiState.value = JsonViewerUiState.Error(parseResult.error)
                }
            }
        }
    }

    fun setDisplayMode(isTreeMode: Boolean) {
        _uiState.update { state ->
            if (state is JsonViewerUiState.Tree) state.copy(isTreeMode = isTreeMode) else state
        }
    }

    fun toggleEditMode(editing: Boolean) {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        if (editing && !current.canEdit) return
        if (!editing) {
            viewModelScope.launch {
                editMutex.withLock {
                    parseAndSetState(
                        title = currentTitle,
                        raw = currentRawJson,
                        targetEditing = false,
                        keepEditorOnError = true,
                        isTreeMode = current.isTreeMode
                    )
                }
            }
        } else {
            _uiState.update { state ->
                if (state is JsonViewerUiState.Tree) state.copy(isEditing = true, editError = null) else state
            }
        }
    }

    /** 放弃当前未保存修改，还原回上次有效文本并退出编辑态。 */
    fun discardEdit() {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        currentRawJson = lastSavedRawJson
        viewModelScope.launch {
            editMutex.withLock {
                parseAndSetState(
                    title = currentTitle,
                    raw = lastSavedRawJson,
                    targetEditing = false,
                    keepEditorOnError = false,
                    isTreeMode = current.isTreeMode
                )
            }
        }
    }

    fun dismissEditError() {
        _uiState.update { state ->
            if (state is JsonViewerUiState.Tree) state.copy(editError = null) else state
        }
    }

    fun updateRawText(newText: String) {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        if (current.isSaving) return
        currentRawJson = newText
        _uiState.update { state ->
            if (state is JsonViewerUiState.Tree) {
                state.copy(rawJson = newText, isDirty = newText != lastSavedRawJson, editError = null)
            } else state
        }
    }

    fun formatJson(formatting: FormattingPreferences) {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        if (current.isSaving || !current.canPrettyFormat) return
        viewModelScope.launch {
            editMutex.withLock {
                val snapshot = currentRawJson
                val wasEditing = (_uiState.value as? JsonViewerUiState.Tree)?.isEditing ?: current.isEditing
                // 编辑态先校验语法再格式化，避免语法错误直接摧毁编辑器
                if (wasEditing) {
                    val check = withContext(dispatchers.default) { JsonLexer().parse(snapshot) }
                    if (check is FwResult.Failure) {
                        _uiState.update { st ->
                            if (st is JsonViewerUiState.Tree) st.copy(editError = check.error) else st
                        }
                        return@withLock
                    }
                }
                val formatted = withContext(dispatchers.default) {
                    JsonFormatter.format(
                        json = snapshot,
                        indentSpaces = formatting.tabSize.coerceIn(1, 8),
                        indentStyle = formatting.indentStyle,
                        bracketSpacing = formatting.bracketSpacing,
                        sortKeys = formatting.sortJsonKeys,
                        insertFinalNewline = formatting.insertFinalNewline,
                        endOfLine = formatting.endOfLine
                    )
                }
                currentRawJson = formatted
                parseAndSetState(
                    title = currentTitle,
                    raw = formatted,
                    targetEditing = wasEditing,
                    keepEditorOnError = wasEditing,
                    isTreeMode = (_uiState.value as? JsonViewerUiState.Tree)?.isTreeMode ?: current.isTreeMode
                )
            }
        }
    }

    fun formatJson(tabSize: Int = 2) {
        formatJson(FormattingPreferences(tabSize = tabSize))
    }

    fun minifyJson() {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        if (current.isSaving || !current.canPrettyFormat) return
        viewModelScope.launch {
            editMutex.withLock {
                val snapshot = currentRawJson
                val wasEditing = (_uiState.value as? JsonViewerUiState.Tree)?.isEditing ?: current.isEditing
                if (wasEditing) {
                    val check = withContext(dispatchers.default) { JsonLexer().parse(snapshot) }
                    if (check is FwResult.Failure) {
                        _uiState.update { st ->
                            if (st is JsonViewerUiState.Tree) st.copy(editError = check.error) else st
                        }
                        return@withLock
                    }
                }
                val minified = withContext(dispatchers.default) { JsonFormatter.minify(snapshot) }
                currentRawJson = minified
                parseAndSetState(
                    title = currentTitle,
                    raw = minified,
                    targetEditing = wasEditing,
                    keepEditorOnError = wasEditing,
                    isTreeMode = (_uiState.value as? JsonViewerUiState.Tree)?.isTreeMode ?: current.isTreeMode
                )
            }
        }
    }

    fun saveContent(
        formatting: FormattingPreferences? = null,
        onSuccess: () -> Unit = {},
        onFailure: (FwError) -> Unit = {},
        onNeedSaveAs: () -> Unit = {}
    ) {
        val targetUri = activeUri ?: run {
            onNeedSaveAs()
            return
        }
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        if (current.isSaving) return
        viewModelScope.launch {
            _uiState.update { state ->
                if (state is JsonViewerUiState.Tree) state.copy(isSaving = true) else state
            }
            val textToSave = prepareTextForSave(currentRawJson, formatting)
            when (val result = fileRepository.saveText(targetUri, textToSave)) {
                is FwResult.Success -> {
                    currentRawJson = textToSave
                    lastSavedRawJson = textToSave
                    _uiState.update { state ->
                        if (state is JsonViewerUiState.Tree) {
                            state.copy(rawJson = textToSave, isSaving = false, isDirty = false)
                        } else state
                    }
                    onSuccess()
                }
                is FwResult.Failure -> {
                    _uiState.update { state ->
                        if (state is JsonViewerUiState.Tree) state.copy(isSaving = false) else state
                    }
                    if (result.error is FwError.PermissionDenied || result.error is FwError.UriExpired) {
                        onNeedSaveAs()
                    } else {
                        onFailure(result.error)
                    }
                }
            }
        }
    }

    fun saveToUri(
        newUri: Uri,
        newTitle: String? = null,
        formatting: FormattingPreferences? = null,
        onSuccess: () -> Unit = {},
        onFailure: (FwError) -> Unit = {}
    ) {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        if (current.isSaving) return
        viewModelScope.launch {
            _uiState.update { state ->
                if (state is JsonViewerUiState.Tree) state.copy(isSaving = true) else state
            }
            val textToSave = prepareTextForSave(currentRawJson, formatting)
            when (val result = fileRepository.saveText(newUri, textToSave)) {
                is FwResult.Success -> {
                    activeUri = newUri
                    currentRawJson = textToSave
                    lastSavedRawJson = textToSave
                    val finalTitle = newTitle ?: try {
                        fileRepository.getDescriptor(newUri).displayName
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        newUri.lastPathSegment ?: currentTitle
                    }
                    currentTitle = finalTitle
                    _uiState.update { state ->
                        if (state is JsonViewerUiState.Tree) {
                            state.copy(
                                title = finalTitle,
                                rawJson = textToSave,
                                isSaving = false,
                                isDirty = false
                            )
                        } else state
                    }
                    onSuccess()
                }
                is FwResult.Failure -> {
                    _uiState.update { state ->
                        if (state is JsonViewerUiState.Tree) state.copy(isSaving = false) else state
                    }
                    onFailure(result.error)
                }
            }
        }
    }

    private suspend fun prepareTextForSave(raw: String, formatting: FormattingPreferences?): String {
        if (formatting == null || !formatting.formatOnSave) return raw
        if (raw.length.toLong() > limits.jsonPrettyMax) return raw
        return withContext(dispatchers.default) {
            if (JsonLexer().parse(raw).isSuccess) {
                JsonFormatter.format(
                    json = raw,
                    indentSpaces = formatting.tabSize.coerceIn(1, 8),
                    indentStyle = formatting.indentStyle,
                    bracketSpacing = formatting.bracketSpacing,
                    sortKeys = formatting.sortJsonKeys,
                    insertFinalNewline = formatting.insertFinalNewline,
                    endOfLine = formatting.endOfLine
                )
            } else {
                raw
            }
        }
    }

    fun toggleNode(nodeId: Int) {
        viewModelScope.launch {
            val rows = treeMutex.withLock {
                val model = treeModel ?: return@launch
                withContext(dispatchers.default) {
                    model.toggleExpand(nodeId)
                    model.buildVisibleRows()
                }
            }
            _uiState.update { state ->
                if (state is JsonViewerUiState.Tree) state.copy(rows = rows) else state
            }
        }
    }

    fun expandAll() {
        viewModelScope.launch {
            val rows = treeMutex.withLock {
                val model = treeModel ?: return@launch
                withContext(dispatchers.default) {
                    model.expandAll()
                    model.buildVisibleRows()
                }
            }
            _uiState.update { state ->
                if (state is JsonViewerUiState.Tree) state.copy(rows = rows) else state
            }
        }
    }

    fun collapseAll() {
        viewModelScope.launch {
            val rows = treeMutex.withLock {
                val model = treeModel ?: return@launch
                withContext(dispatchers.default) {
                    model.collapseAll()
                    model.buildVisibleRows()
                }
            }
            _uiState.update { state ->
                if (state is JsonViewerUiState.Tree) state.copy(rows = rows) else state
            }
        }
    }

    companion object {
        fun provideFactory(
            uri: Uri?,
            initialRawJson: String?,
            fileRepository: FileRepository,
            dispatchers: DispatcherProvider,
            initialTitle: String,
            limits: Limits = Limits.DEFAULT,
            securityScanner: FileSecurityScanner = FileSecurityScanner()
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(JsonViewerViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return JsonViewerViewModel(
                    uri = uri,
                    initialRawJson = initialRawJson,
                    initialTitle = initialTitle,
                    fileRepository = fileRepository,
                    dispatchers = dispatchers,
                    limits = limits,
                    securityScanner = securityScanner
                ) as T
            }
        }
    }
}
