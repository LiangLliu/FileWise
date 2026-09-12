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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
sealed interface JsonViewerUiState {
    data object Loading : JsonViewerUiState
    data class Tree(
        val title: String,
        val rawJson: String,
        val rows: List<JsonRowItem>,
        val isTreeMode: Boolean = true,
        val isEditing: Boolean = false,
        val isSaving: Boolean = false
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
    private val treeMutex = Mutex()
    init {
        loadJson()
    }

    fun loadJson() {
        viewModelScope.launch {
            _uiState.value = JsonViewerUiState.Loading

            val raw: String
            val title: String

            if (initialRawJson != null) {
                val scan = securityScanner.scanContent(initialRawJson)
                if (scan is SecurityScanResult.ThreatDetected) {
                    _uiState.value = JsonViewerUiState.Error(scan.toFwError())
                    return@launch
                }
                raw = initialRawJson
                title = initialTitle
            } else if (activeUri != null) {
                val targetUri = activeUri!!
                val descriptor = fileRepository.getDescriptor(targetUri)
                title = descriptor.displayName
                when (val result = fileRepository.readFullText(targetUri, maxBytes = MAX_LOAD_BYTES)) {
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
            currentTitle = title
            parseAndSetState(title, raw, isEditing = false)
        }
    }

    private suspend fun parseAndSetState(title: String, raw: String, isEditing: Boolean, isTreeMode: Boolean = (_uiState.value as? JsonViewerUiState.Tree)?.isTreeMode ?: true) {
        val parseResult = withContext(dispatchers.default) {
            try {
                JsonLexer().parse(raw)
            } catch (_: OutOfMemoryError) {
                FwResult.Failure(FwError.OutOfMemory)
            }
        }
        when (parseResult) {
            is FwResult.Success -> {
                val model = JsonTreeModel(parseResult.data, raw)
                treeModel = model
                _uiState.value = JsonViewerUiState.Tree(
                    title = title,
                    rawJson = raw,
                    rows = model.buildVisibleRows(),
                    isTreeMode = isTreeMode,
                    isEditing = isEditing
                )
            }
            is FwResult.Failure -> {
                _uiState.value = JsonViewerUiState.Error(parseResult.error)
            }
        }
    }

    fun setDisplayMode(isTreeMode: Boolean) {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        _uiState.value = current.copy(isTreeMode = isTreeMode)
    }

    fun toggleEditMode(editing: Boolean) {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        if (!editing) {
            viewModelScope.launch { parseAndSetState(current.title, currentRawJson, isEditing = false, isTreeMode = current.isTreeMode) }
        } else {
            _uiState.value = current.copy(isEditing = true)
        }
    }

    fun updateRawText(newText: String) {
        currentRawJson = newText
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        _uiState.value = current.copy(rawJson = newText)
    }

    fun formatJson(formatting: FormattingPreferences) {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        viewModelScope.launch {
            val formatted = withContext(dispatchers.default) {
                JsonFormatter.format(
                    json = currentRawJson,
                    indentSpaces = formatting.tabSize.coerceIn(1, 8),
                    indentStyle = formatting.indentStyle,
                    bracketSpacing = formatting.bracketSpacing,
                    sortKeys = formatting.sortJsonKeys,
                    insertFinalNewline = formatting.insertFinalNewline,
                    endOfLine = formatting.endOfLine
                )
            }
            currentRawJson = formatted
            parseAndSetState(current.title, formatted, isEditing = current.isEditing, isTreeMode = current.isTreeMode)
        }
    }

    fun formatJson(tabSize: Int = 2) {
        formatJson(FormattingPreferences(tabSize = tabSize))
    }

    fun minifyJson() {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        viewModelScope.launch {
            val minified = withContext(dispatchers.default) { JsonFormatter.minify(currentRawJson) }
            currentRawJson = minified
            parseAndSetState(current.title, minified, isEditing = current.isEditing, isTreeMode = current.isTreeMode)
        }
    }

    fun saveContent(
        onSuccess: () -> Unit = {},
        onFailure: (String) -> Unit = {},
        onNeedSaveAs: () -> Unit = {}
    ) {
        val targetUri = activeUri ?: run {
            onNeedSaveAs()
            return
        }
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        viewModelScope.launch {
            _uiState.value = current.copy(isSaving = true)
            when (val result = fileRepository.saveText(targetUri, currentRawJson)) {
                is FwResult.Success -> onSuccess()
                is FwResult.Failure -> {
                    if (result.error is FwError.PermissionDenied || result.error is FwError.UriExpired) {
                        onNeedSaveAs()
                    } else {
                        onFailure(result.error.toString())
                    }
                }
            }
            _uiState.value = (_uiState.value as? JsonViewerUiState.Tree)?.copy(isSaving = false) ?: _uiState.value
        }
    }

    fun saveToUri(
        newUri: Uri,
        newTitle: String? = null,
        onSuccess: () -> Unit = {},
        onFailure: (String) -> Unit = {}
    ) {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        viewModelScope.launch {
            _uiState.value = current.copy(isSaving = true)
            when (val result = fileRepository.saveText(newUri, currentRawJson)) {
                is FwResult.Success -> {
                    activeUri = newUri
                    val finalTitle = newTitle ?: runCatching {
                        fileRepository.getDescriptor(newUri).displayName
                    }.getOrNull() ?: newUri.lastPathSegment ?: currentTitle
                    currentTitle = finalTitle
                    _uiState.value = current.copy(title = finalTitle, isSaving = false)
                    onSuccess()
                }
                is FwResult.Failure -> {
                    _uiState.value = current.copy(isSaving = false)
                    onFailure(result.error.toString())
                }
            }
        }
    }

    fun toggleNode(nodeId: Int) {
        val model = treeModel ?: return
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        viewModelScope.launch {
            val rows = treeMutex.withLock {
                withContext(dispatchers.default) {
                    model.toggleExpand(nodeId)
                    model.buildVisibleRows()
                }
            }
            _uiState.value = current.copy(rows = rows)
        }
    }

    fun expandAll() {
        val model = treeModel ?: return
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        viewModelScope.launch {
            val rows = treeMutex.withLock {
                withContext(dispatchers.default) {
                    model.expandAll()
                    model.buildVisibleRows()
                }
            }
            _uiState.value = current.copy(rows = rows)
        }
    }

    fun collapseAll() {
        val model = treeModel ?: return
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        viewModelScope.launch {
            val rows = treeMutex.withLock {
                withContext(dispatchers.default) {
                    model.collapseAll()
                    model.buildVisibleRows()
                }
            }
            _uiState.value = current.copy(rows = rows)
        }
    }

    companion object {
        private const val MAX_LOAD_BYTES = 16L * 1024 * 1024

        fun provideFactory(
            uri: Uri?,
            initialRawJson: String?,
            fileRepository: FileRepository,
            dispatchers: DispatcherProvider,
            initialTitle: String,
            securityScanner: FileSecurityScanner = FileSecurityScanner()
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return JsonViewerViewModel(uri, initialRawJson, initialTitle, fileRepository, dispatchers, securityScanner) as T
            }
        }
    }
}
