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
import com.lianglliu.filewise.core.domain.json.JsonNodeType
import com.lianglliu.filewise.core.domain.json.JsonRowItem
import com.lianglliu.filewise.core.domain.json.JsonTreeModel
import com.lianglliu.filewise.core.domain.security.FileSecurityScanner
import com.lianglliu.filewise.core.domain.security.SecurityScanResult
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.model.Limits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException

data class JsonNodeDetails(
    val nodeId: Int,
    val type: JsonNodeType,
    val jsonPath: String,
    val key: String?,
    val fullValue: String,
    val rawCopyValue: String = fullValue,
    val isValueTruncated: Boolean = false,
    val childCount: Int
)

sealed interface JsonViewerUiState {
    data object Loading : JsonViewerUiState
    data class Tree(
        val title: String,
        val rawJson: String,
        val rawLines: List<String> = emptyList(),
        val rawByteSize: Long = 0L,
        val editRevision: Int = 0,
        val rows: List<JsonRowItem>,
        val isTreeMode: Boolean = true,
        val isEditing: Boolean = false,
        val isSaving: Boolean = false,
        val isDirty: Boolean = false,
        val canEdit: Boolean = true,
        val canPrettyFormat: Boolean = true,
        val editError: FwError? = null,
        val searchQuery: String = "",
        val searchCaseSensitive: Boolean = false,
        val matchNodeIds: List<Int> = emptyList(),
        val matchRawLines: List<Int> = emptyList(),
        val currentMatchIndex: Int = -1,
        val inspectedNode: JsonNodeDetails? = null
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
    private var searchJob: Job? = null
    private var jumpToMatchJob: Job? = null
    private var editRevisionCounter: Int = 0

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
        isTreeMode: Boolean = (_uiState.value as? JsonViewerUiState.Tree)?.isTreeMode ?: true,
        bumpEditRevision: Boolean = false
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
                val (rows, displayRawLines, utf8Bytes) = withContext(dispatchers.default) {
                    Triple(
                        model.buildVisibleRows(),
                        buildSafeDisplayLines(raw),
                        raw.toByteArray(Charsets.UTF_8).size.toLong()
                    )
                }
                treeMutex.withLock { treeModel = model }
                val prev = _uiState.value as? JsonViewerUiState.Tree
                val prevQuery = if (targetEditing) "" else prev?.searchQuery.orEmpty()
                val prevCaseSensitive = prev?.searchCaseSensitive ?: false
                if (bumpEditRevision) editRevisionCounter++
                _uiState.value = JsonViewerUiState.Tree(
                    title = title,
                    rawJson = raw,
                    rawLines = displayRawLines,
                    rawByteSize = utf8Bytes,
                    editRevision = editRevisionCounter,
                    rows = rows,
                    isTreeMode = isTreeMode,
                    isEditing = targetEditing,
                    isSaving = false,
                    isDirty = raw != lastSavedRawJson,
                    canEdit = utf8Bytes <= limits.textFullLoadMax,
                    canPrettyFormat = utf8Bytes <= limits.jsonPrettyMax,
                    editError = null,
                    searchQuery = prevQuery,
                    searchCaseSensitive = prevCaseSensitive
                )
                if (!targetEditing && prevQuery.isNotBlank()) {
                    search(prevQuery, prevCaseSensitive)
                }
            }
            is FwResult.Failure -> {
                if (keepEditorOnError && _uiState.value is JsonViewerUiState.Tree) {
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

    private fun buildSafeDisplayLines(raw: String): List<String> {
        if (raw.isEmpty()) return listOf("")
        val maxChars = Limits.RENDER_LINE_CHARS_WRAPPED
        val result = ArrayList<String>()
        var start = 0
        val len = raw.length
        for (i in 0 until len) {
            if (raw[i] == '\n') {
                val end = if (i > start && raw[i - 1] == '\r') i - 1 else i
                result.add(truncateLineSafely(raw, start, end, maxChars))
                start = i + 1
            }
        }
        val tailEnd = if (len > start && raw[len - 1] == '\r') len - 1 else len
        result.add(truncateLineSafely(raw, start, tailEnd, maxChars))
        return result
    }

    private fun truncateLineSafely(source: String, start: Int, end: Int, maxChars: Int): String {
        val count = end - start
        if (count <= maxChars) return source.substring(start, end)
        var cut = start + maxChars
        if (cut > start && Character.isHighSurrogate(source[cut - 1])) cut--
        return source.substring(start, cut) + "…"
    }

    fun setDisplayMode(isTreeMode: Boolean) {
        _uiState.update { state ->
            if (state is JsonViewerUiState.Tree) {
                val nextIndex = if (isTreeMode) {
                    if (state.matchNodeIds.isNotEmpty()) 0 else -1
                } else {
                    if (state.matchRawLines.isNotEmpty()) 0 else -1
                }
                state.copy(isTreeMode = isTreeMode, currentMatchIndex = nextIndex)
            } else state
        }
    }

    fun search(query: String, caseSensitive: Boolean = false) {
        searchJob?.cancel()
        jumpToMatchJob?.cancel()
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        if (query.isBlank()) {
            _uiState.update { state ->
                if (state is JsonViewerUiState.Tree) {
                    state.copy(
                        searchQuery = "",
                        searchCaseSensitive = caseSensitive,
                        matchNodeIds = emptyList(),
                        matchRawLines = emptyList(),
                        currentMatchIndex = -1
                    )
                } else state
            }
            return
        }
        val rawSnapshot = current.rawJson
        searchJob = viewModelScope.launch {
            val (nodeMatches, lineMatches, updatedRows) = treeMutex.withLock {
                val model = treeModel
                withContext(dispatchers.default) {
                    val nodes = model?.searchNodes(query, ignoreCase = !caseSensitive).orEmpty()
                    val lines = ArrayList<Int>()
                    rawSnapshot.lineSequence().forEachIndexed { idx, line ->
                        if (line.contains(query, ignoreCase = !caseSensitive)) {
                            lines.add(idx)
                        }
                    }
                    val rows = if (model != null && nodes.isNotEmpty()) {
                        model.expandAncestors(nodes.first())
                        model.buildVisibleRows()
                    } else null
                    Triple(nodes, lines, rows)
                }
            }
            _uiState.update { state ->
                if (state is JsonViewerUiState.Tree) {
                    val activeListSize = if (state.isTreeMode) nodeMatches.size else lineMatches.size
                    state.copy(
                        rows = updatedRows ?: state.rows,
                        searchQuery = query,
                        searchCaseSensitive = caseSensitive,
                        matchNodeIds = nodeMatches,
                        matchRawLines = lineMatches,
                        currentMatchIndex = if (activeListSize > 0) 0 else -1
                    )
                } else state
            }
        }
    }

    fun jumpToMatch(index: Int) {
        jumpToMatchJob?.cancel()
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        val total = if (current.isTreeMode) current.matchNodeIds.size else current.matchRawLines.size
        if (total == 0) return
        val wrapped = ((index % total) + total) % total
        if (current.isTreeMode) {
            val targetNodeId = current.matchNodeIds[wrapped]
            jumpToMatchJob = viewModelScope.launch {
                val rows = treeMutex.withLock {
                    val model = treeModel ?: return@launch
                    withContext(dispatchers.default) {
                        model.expandAncestors(targetNodeId)
                        model.buildVisibleRows()
                    }
                }
                _uiState.update { state ->
                    if (state is JsonViewerUiState.Tree && wrapped in state.matchNodeIds.indices) {
                        state.copy(rows = rows, currentMatchIndex = wrapped)
                    } else state
                }
            }
        } else {
            _uiState.update { state ->
                if (state is JsonViewerUiState.Tree) state.copy(currentMatchIndex = wrapped) else state
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        jumpToMatchJob?.cancel()
        _uiState.update { state ->
            if (state is JsonViewerUiState.Tree) {
                state.copy(
                    searchQuery = "",
                    matchNodeIds = emptyList(),
                    matchRawLines = emptyList(),
                    currentMatchIndex = -1
                )
            } else state
        }
    }

    fun inspectNode(nodeId: Int) {
        viewModelScope.launch {
            val details = treeMutex.withLock {
                val model = treeModel ?: return@launch
                if (nodeId < 0 || nodeId >= model.store.size) return@launch
                withContext(dispatchers.default) {
                    val previewValue = model.getFullValue(nodeId)
                    val truncated = model.isValueTruncated(nodeId)
                    val rawCopy = if (!truncated) {
                        previewValue
                    } else {
                        model.getRawValue(nodeId, maxChars = MAX_COPY_VALUE_PROBE_CHARS)
                    }
                    JsonNodeDetails(
                        nodeId = nodeId,
                        type = JsonNodeType.fromCode(model.store.types[nodeId]),
                        jsonPath = model.computeJsonPath(nodeId),
                        key = model.getFullKey(nodeId),
                        fullValue = previewValue,
                        rawCopyValue = rawCopy,
                        isValueTruncated = truncated,
                        childCount = model.store.childCounts[nodeId]
                    )
                }
            }
            _uiState.update { state ->
                if (state is JsonViewerUiState.Tree) state.copy(inspectedNode = details) else state
            }
        }
    }

    fun dismissInspector() {
        _uiState.update { state ->
            if (state is JsonViewerUiState.Tree) state.copy(inspectedNode = null) else state
        }
    }

    fun toggleEditMode(editing: Boolean) {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        if (current.isSaving) return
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
            editRevisionCounter++
            _uiState.update { state ->
                if (state is JsonViewerUiState.Tree) {
                    state.copy(
                        isEditing = true,
                        editRevision = editRevisionCounter,
                        editError = null,
                        inspectedNode = null
                    )
                } else state
            }
        }
    }

    /** 放弃当前未保存修改，还原回上次有效文本并退出编辑态。 */
    fun discardEdit() {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        if (current.isSaving) return
        viewModelScope.launch {
            editMutex.withLock {
                currentRawJson = lastSavedRawJson
                parseAndSetState(
                    title = currentTitle,
                    raw = lastSavedRawJson,
                    targetEditing = false,
                    keepEditorOnError = false,
                    isTreeMode = current.isTreeMode,
                    bumpEditRevision = true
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
                if (wasEditing) {
                    val check = withContext(dispatchers.default) {
                        JsonLexer(maxTokenChars = limits.jsonMaxTokenBytes.toInt()).parse(snapshot)
                    }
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
                if (currentRawJson != snapshot) return@withLock
                currentRawJson = formatted
                parseAndSetState(
                    title = currentTitle,
                    raw = formatted,
                    targetEditing = wasEditing,
                    keepEditorOnError = wasEditing,
                    isTreeMode = (_uiState.value as? JsonViewerUiState.Tree)?.isTreeMode ?: current.isTreeMode,
                    bumpEditRevision = true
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
                    val check = withContext(dispatchers.default) {
                        JsonLexer(maxTokenChars = limits.jsonMaxTokenBytes.toInt()).parse(snapshot)
                    }
                    if (check is FwResult.Failure) {
                        _uiState.update { st ->
                            if (st is JsonViewerUiState.Tree) st.copy(editError = check.error) else st
                        }
                        return@withLock
                    }
                }
                val minified = withContext(dispatchers.default) { JsonFormatter.minify(snapshot) }
                if (currentRawJson != snapshot) return@withLock
                currentRawJson = minified
                parseAndSetState(
                    title = currentTitle,
                    raw = minified,
                    targetEditing = wasEditing,
                    keepEditorOnError = wasEditing,
                    isTreeMode = (_uiState.value as? JsonViewerUiState.Tree)?.isTreeMode ?: current.isTreeMode,
                    bumpEditRevision = true
                )
            }
        }
    }

    /** 另存为前校验当前 JSON 合法性，防止非法语法写入磁盘并锁死编辑态。 */
    fun validateForSaveAs(onValid: () -> Unit, onInvalid: (FwError) -> Unit = {}) {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        if (current.isSaving) return
        viewModelScope.launch {
            val snapshot = currentRawJson
            val validation = withContext(dispatchers.default) {
                JsonLexer(maxTokenChars = limits.jsonMaxTokenBytes.toInt()).parse(snapshot)
            }
            when (validation) {
                is FwResult.Success -> onValid()
                is FwResult.Failure -> {
                    _uiState.update { st ->
                        if (st is JsonViewerUiState.Tree) st.copy(editError = validation.error) else st
                    }
                    onInvalid(validation.error)
                }
            }
        }
    }

    fun saveContent(
        formatting: FormattingPreferences? = null,
        onSuccess: () -> Unit = {},
        onFailure: (FwError) -> Unit = {},
        onNeedSaveAs: () -> Unit = {}
    ) {
        val current = _uiState.value as? JsonViewerUiState.Tree ?: return
        if (current.isSaving) return
        viewModelScope.launch {
            editMutex.withLock {
                val snapshot = currentRawJson
                val validation = withContext(dispatchers.default) {
                    JsonLexer(maxTokenChars = limits.jsonMaxTokenBytes.toInt()).parse(snapshot)
                }
                if (validation is FwResult.Failure) {
                    _uiState.update { st ->
                        if (st is JsonViewerUiState.Tree) st.copy(editError = validation.error) else st
                    }
                    onFailure(validation.error)
                    return@withLock
                }
                val targetUri = activeUri
                if (targetUri == null) {
                    onNeedSaveAs()
                    return@withLock
                }
                _uiState.update { state ->
                    if (state is JsonViewerUiState.Tree) state.copy(isSaving = true, editError = null) else state
                }
                val textToSave = prepareTextForSave(snapshot, formatting)
                when (val result = fileRepository.saveText(targetUri, textToSave)) {
                    is FwResult.Success -> {
                        val wasEditing = (_uiState.value as? JsonViewerUiState.Tree)?.isEditing ?: false
                        val treeMode = (_uiState.value as? JsonViewerUiState.Tree)?.isTreeMode ?: true
                        currentRawJson = textToSave
                        lastSavedRawJson = textToSave
                        if (textToSave != snapshot || !wasEditing) {
                            parseAndSetState(
                                title = currentTitle,
                                raw = textToSave,
                                targetEditing = wasEditing,
                                keepEditorOnError = wasEditing,
                                isTreeMode = treeMode,
                                bumpEditRevision = textToSave != snapshot
                            )
                        } else {
                            _uiState.update { state ->
                                if (state is JsonViewerUiState.Tree) {
                                    state.copy(rawJson = textToSave, isSaving = false, isDirty = false, editError = null)
                                } else state
                            }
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
            editMutex.withLock {
                val snapshot = currentRawJson
                val validation = withContext(dispatchers.default) {
                    JsonLexer(maxTokenChars = limits.jsonMaxTokenBytes.toInt()).parse(snapshot)
                }
                if (validation is FwResult.Failure) {
                    _uiState.update { st ->
                        if (st is JsonViewerUiState.Tree) st.copy(editError = validation.error) else st
                    }
                    onFailure(validation.error)
                    return@withLock
                }
                _uiState.update { state ->
                    if (state is JsonViewerUiState.Tree) state.copy(isSaving = true, editError = null) else state
                }
                val textToSave = prepareTextForSave(snapshot, formatting)
                when (val result = fileRepository.saveText(newUri, textToSave)) {
                    is FwResult.Success -> {
                        val wasEditing = (_uiState.value as? JsonViewerUiState.Tree)?.isEditing ?: false
                        val treeMode = (_uiState.value as? JsonViewerUiState.Tree)?.isTreeMode ?: true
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
                        if (textToSave != snapshot || !wasEditing) {
                            parseAndSetState(
                                title = finalTitle,
                                raw = textToSave,
                                targetEditing = wasEditing,
                                keepEditorOnError = wasEditing,
                                isTreeMode = treeMode,
                                bumpEditRevision = textToSave != snapshot
                            )
                        } else {
                            _uiState.update { state ->
                                if (state is JsonViewerUiState.Tree) {
                                    state.copy(
                                        title = finalTitle,
                                        rawJson = textToSave,
                                        isSaving = false,
                                        isDirty = false,
                                        editError = null
                                    )
                                } else state
                            }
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
    }

    private suspend fun prepareTextForSave(raw: String, formatting: FormattingPreferences?): String {
        if (formatting == null || !formatting.formatOnSave) return raw
        if (raw.length.toLong() > limits.jsonPrettyMax) return raw
        return withContext(dispatchers.default) {
            if (JsonLexer(maxTokenChars = limits.jsonMaxTokenBytes.toInt()).parse(raw).isSuccess) {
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
        private const val MAX_COPY_VALUE_PROBE_CHARS = (256 * 1024) / 2 + 1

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
