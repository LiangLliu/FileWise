package com.lianglliu.filewise.feature.viewer.text

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.data.file.FileRepository
import com.lianglliu.filewise.core.domain.charset.CharsetDetector
import com.lianglliu.filewise.core.domain.io.LineAnchor
import com.lianglliu.filewise.core.domain.io.LineIndexer
import com.lianglliu.filewise.core.domain.io.TextWindowReader
import com.lianglliu.filewise.core.domain.json.JsonFormatter
import com.lianglliu.filewise.core.domain.search.StreamSearchResult
import com.lianglliu.filewise.core.domain.search.StreamTextSearcher
import com.lianglliu.filewise.core.domain.search.TextSearcher
import com.lianglliu.filewise.core.domain.security.FileSecurityScanner
import com.lianglliu.filewise.core.domain.security.SecurityScanResult
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.model.Limits
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.isActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

enum class SpecialViewMode {
    NONE,
    MARKDOWN,
    CSV
}

sealed interface TextViewerUiState {
    data object Loading : TextViewerUiState

    /** 正在为大文件建立稀疏行索引。 */
    data class Indexing(
        val title: String,
        val indexedLines: Int,
        val totalBytes: Long,
        val indexedBytes: Long
    ) : TextViewerUiState

    data class Ready(
        val title: String,
        val totalLines: Int,
        val totalBytes: Long,
        val charsetName: String,
        val isAutoCharset: Boolean,
        val supportsEncodingSwitch: Boolean,
        val canEdit: Boolean,
        val canSave: Boolean,
        val search: SearchState = SearchState.Idle,
        /** 数据版本：重建索引 / 切换编码后自增，驱动 UI 分页缓存失效。 */
        val revision: Int = 0,
        val specialViewMode: SpecialViewMode = SpecialViewMode.NONE,
        val isSpecialModeActive: Boolean = false,
        val previewContent: String? = null
    ) : TextViewerUiState

    data class Editing(
        val title: String,
        val text: String,
        val isSaving: Boolean = false
    ) : TextViewerUiState

    data class Error(val error: FwError) : TextViewerUiState
}

sealed interface SearchState {
    data object Idle : SearchState
    data class Searching(val scannedLines: Int, val matchCount: Int) : SearchState
    data class Results(
        val query: String,
        val matchLines: List<Int>,
        val totalMatches: Int,
        val isTruncated: Boolean
    ) : SearchState
}

class TextViewerViewModel(
    private val uri: Uri?,
    private val initialText: String? = null,
    /** 内存源标题；URI 路径由 descriptor.displayName 覆盖。必填以杜绝硬编码回退。 */
    private val initialTitle: String,
    private val fileRepository: FileRepository,
    private val dispatchers: DispatcherProvider,
    private val limits: Limits = Limits.DEFAULT,
    private val charsetDetector: CharsetDetector,
    private val securityScanner: FileSecurityScanner = FileSecurityScanner()
) : ViewModel() {

    var activeUri: Uri? = uri
        private set

    fun hasFileUri(): Boolean = activeUri != null

    fun getSuggestedFileName(): String {
        val base = title.ifBlank { "document.txt" }
        return if (base.contains('.')) base else "$base.txt"
    }

    fun getMimeType(): String {
        val ext = title.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        return when (ext) {
            "md", "markdown" -> "text/markdown"
            "csv" -> "text/csv"
            "html", "htm" -> "text/html"
            "xml" -> "application/xml"
            "json" -> "application/json"
            else -> "text/plain"
        }
    }

    private val _uiState = MutableStateFlow<TextViewerUiState>(TextViewerUiState.Loading)
    val uiState: StateFlow<TextViewerUiState> = _uiState.asStateFlow()

    private val windowReader = TextWindowReader(dispatcher = dispatchers.io)
    private val streamSearcher = StreamTextSearcher(windowReader)
    private val lineSearcher = TextSearcher()

    // 内存源（剪贴板 / 示例文本）：无需索引，直接分页切片
    private var memoryText: String? = initialText
    private var memoryLines: List<String>? = initialText?.lines()

    private var title: String = initialTitle
    private var anchors: List<LineAnchor> = emptyList()
    private var detectedCharset: Charset = StandardCharsets.UTF_8
    private var overrideCharset: Charset? = null
    private var indexCharset: Charset = StandardCharsets.UTF_8
    private var totalLines: Int = 0
    private var totalBytes: Long = 0L
    private var lastSearchQuery: String = ""
    private var searchJob: Job? = null
    private var lastProgressEmitMs: Long = 0L
    private var dataRevision: Int = 0

    private val effectiveCharset: Charset get() = overrideCharset ?: detectedCharset

    // 分页缓存：LRU，容量 PAGE_CACHE_PAGES；in-flight 去重避免并发同页重复读盘
    private val pageLock = Any()
    private val pageCache = object : LinkedHashMap<Int, List<String>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, List<String>>): Boolean =
            size > Limits.PAGE_CACHE_PAGES
    }
    private val inFlightPages = mutableMapOf<Int, Deferred<List<String>>>()

    init {
        if (memoryText != null) {
            val scan = securityScanner.scanContent(memoryText!!)
            if (scan is SecurityScanResult.ThreatDetected) {
                _uiState.value = TextViewerUiState.Error(scan.toFwError())
            } else {
                totalLines = memoryLines!!.size
                totalBytes = memoryText!!.toByteArray(StandardCharsets.UTF_8).size.toLong()
                title = initialTitle
                publishReady()
            }
        } else if (activeUri != null) {
            indexFile()
        } else {
            _uiState.value = TextViewerUiState.Error(FwError.NotFound())
        }
    }

    // ---------------------------------------------------------------- paging

    val pageCount: Int
        get() = if (totalLines == 0) 1 else (totalLines + PAGE_LINES - 1) / PAGE_LINES

    suspend fun pageLines(page: Int): List<String> {
        memoryLines?.let { lines ->
            val from = page * PAGE_LINES
            if (from >= lines.size) return emptyList()
            return lines.subList(from, minOf(from + PAGE_LINES, lines.size))
        }
        synchronized(pageLock) { pageCache[page] }?.let { return it }
        if (activeUri == null) return emptyList()
        val deferred = synchronized(pageLock) {
            inFlightPages.getOrPut(page) {
                viewModelScope.async(start = CoroutineStart.LAZY) { loadPageFromDisk(page) }
            }
        }
        return try {
            val lines = try {
                deferred.await()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // 单页 IO 失败不拖垮组合：渲染空页，滚动重试
                return emptyList()
            }
            synchronized(pageLock) { pageCache[page] = lines }
            lines
        } finally {
            synchronized(pageLock) { inFlightPages.remove(page) }
        }
    }

    /**
     * 页缓存与在途加载一并失效。
     * 必须在每次数据版本变化（重建索引 / 切换编码 / 保存后重索引）时调用：
     * 只清缓存不清在途任务的话，旧字符集/旧内容的页会在失效后写回新缓存。
     */
    private fun invalidatePages() {
        synchronized(pageLock) {
            pageCache.clear()
            inFlightPages.values.forEach { it.cancel() }
            inFlightPages.clear()
        }
    }

    /** 视口翻页时预取邻近页，滚动无感加载。 */
    fun ensurePages(centerPage: Int) {
        for (p in (centerPage - 1)..(centerPage + 2)) {
            if (p < 0 || p >= pageCount) continue
            viewModelScope.launch { runCatching { pageLines(p) } }
        }
    }

    private suspend fun loadPageFromDisk(page: Int): List<String> {
        val target = activeUri ?: return emptyList()
        val window = windowReader.readWindow(
            openStream = { fileRepository.openStream(target).getOrNull() },
            anchors = anchors,
            charset = effectiveCharset,
            startLine = page * PAGE_LINES,
            maxLines = PAGE_LINES
        )
        return window.lines
    }

    // --------------------------------------------------------------- indexing

    private fun indexFile() {
        val target = activeUri ?: return
        viewModelScope.launch {
            val descriptor = fileRepository.getDescriptor(target)
            title = descriptor.displayName

            val header = when (val h = fileRepository.readHeader(target, CHARSET_PROBE_BYTES)) {
                is FwResult.Success -> h.data
                is FwResult.Failure -> {
                    _uiState.value = TextViewerUiState.Error(h.error)
                    return@launch
                }
            }

            val securityScan = securityScanner.scan(
                headerBytes = header,
                textSample = runCatching { String(header, Charsets.UTF_8) }.getOrNull(),
                fileName = descriptor.displayName
            )
            if (securityScan is SecurityScanResult.ThreatDetected) {
                _uiState.value = TextViewerUiState.Error(securityScan.toFwError())
                return@launch
            }

            detectedCharset = charsetDetector.detect(header)
            indexCharset = detectedCharset
            runIndexing(detectedCharset, descriptor.sizeBytes)
        }
    }

    private suspend fun runIndexing(charset: Charset, declaredBytes: Long) {
        val target = activeUri ?: return
        cancelSearch()
        invalidatePages() // 文件内容或解码方式已变，旧页一律作废
        _uiState.value = TextViewerUiState.Indexing(title, 0, declaredBytes, 0)
        lastProgressEmitMs = 0L

        val stream = when (val opened = fileRepository.openStream(target)) {
            is FwResult.Success -> opened.data
            is FwResult.Failure -> {
                _uiState.value = TextViewerUiState.Error(opened.error)
                return
            }
        }

        val context = currentCoroutineContext()
        val result = withContext(dispatchers.io) {
            stream.use { input ->
                LineIndexer().indexStream(
                    inputStream = input,
                    charset = charset,
                    maxBytes = limits.readHardCap,
                    checkCancelled = { context.ensureActive() },
                    onProgress = { lines, bytes -> emitIndexingProgress(lines, bytes, declaredBytes) }
                )
            }
        }
        anchors = result.anchors
        totalLines = result.totalLines
        totalBytes = if (declaredBytes > 0) declaredBytes else result.totalBytes
        dataRevision++
        publishReady()
    }

    private fun emitIndexingProgress(lines: Int, bytes: Long, declaredBytes: Long) {
        val now = System.currentTimeMillis()
        if (now - lastProgressEmitMs < Limits.PROGRESS_THROTTLE_MS) return
        lastProgressEmitMs = now
        val current = _uiState.value
        if (current is TextViewerUiState.Indexing) {
            _uiState.value = current.copy(indexedLines = lines, indexedBytes = bytes, totalBytes = declaredBytes)
        }
    }

    // ---------------------------------------------------------------- charset

    fun setCharset(charsetName: String?) {
        if (activeUri == null) return
        val newOverride = charsetName?.let { runCatching { Charset.forName(it) }.getOrNull() }
        if (newOverride == overrideCharset) return
        overrideCharset = newOverride
        cancelSearch()
        invalidatePages()

        val newEffective = effectiveCharset
        if (LineIndexer.isUtf16(newEffective) != LineIndexer.isUtf16(indexCharset)) {
            // UTF-16 与 8-bit 的行锚点字节布局不同，必须重建索引
            viewModelScope.launch { runIndexing(newEffective, totalBytes) }
        } else {
            indexCharset = newEffective
            dataRevision++
            publishReady()
            lastSearchQuery.takeIf { it.isNotEmpty() }?.let { search(it) }
        }
    }

    // ----------------------------------------------------------------- search

    fun search(query: String) {
        cancelSearch()
        lastSearchQuery = query
        if (query.isBlank()) {
            publishReady()
            return
        }
        updateReady { it.copy(search = SearchState.Searching(0, 0)) }
        searchJob = viewModelScope.launch {
            val result = withContext(dispatchers.default) {
                if (memoryLines != null) searchMemoryLines(query) else searchStream(query)
            }
            if (!currentCoroutineContext().isActive) return@launch
            updateReady {
                it.copy(
                    search = SearchState.Results(
                        query = query,
                        matchLines = result.matchLines,
                        totalMatches = result.totalMatches,
                        isTruncated = result.isTruncated
                    )
                )
            }
        }
    }

    /**
     * 复制全文：仅对可全量加载的文件可用（超限回调 onFailure）。
     * 流式大文件的全量复制受 [Limits.textFullLoadMax] 约束。
     */
    fun copyAll(onSuccess: (String) -> Unit, onFailure: () -> Unit) {
        viewModelScope.launch {
            if (memoryText != null) {
                onSuccess(memoryText!!)
                return@launch
            }
            val target = activeUri ?: run { onFailure(); return@launch }
            when (val r = fileRepository.readFullText(target, limits.textFullLoadMax, effectiveCharset)) {
                is FwResult.Success -> onSuccess(r.data)
                is FwResult.Failure -> onFailure()
            }
        }
    }

    /** 分享全文：与复制同门控。 */
    fun share(onSuccess: (String) -> Unit, onFailure: () -> Unit) = copyAll(onSuccess, onFailure)

    fun clearSearch() {
        cancelSearch()
        lastSearchQuery = ""
        publishReady()
    }

    private fun cancelSearch() {
        searchJob?.cancel()
        searchJob = null
    }

    private suspend fun searchMemoryLines(query: String): StreamSearchResult {
        val matches = mutableListOf<Int>()
        var total = 0
        val lines = memoryLines ?: return StreamSearchResult(emptyList(), 0, false, 0)
        for ((i, line) in lines.withIndex()) {
            coroutineContext.ensureActive()
            val hits = lineSearcher.search(line, query, ignoreCase = true)
            if (hits.isNotEmpty()) {
                total += hits.size
                if (matches.size < Limits.SEARCH_MAX_MATCHES) matches.add(i)
            }
            if (i % Limits.SEARCH_SCAN_BLOCK_LINES == 0) {
                updateReady { it.copy(search = SearchState.Searching(i, total)) }
            }
        }
        return StreamSearchResult(matches, total, isTruncated = total > matches.size, scannedLines = lines.size)
    }

    private suspend fun searchStream(query: String): StreamSearchResult {
        val target = activeUri ?: return StreamSearchResult(emptyList(), 0, false, 0)
        val context = currentCoroutineContext()
        return streamSearcher.search(
            openStream = { fileRepository.openStream(target).getOrNull() },
            anchors = anchors,
            charset = effectiveCharset,
            totalLines = totalLines,
            query = query,
            checkCancelled = { context.ensureActive() },
            onProgress = { scanned, matches ->
                updateReady { it.copy(search = SearchState.Searching(scanned, matches)) }
            }
        )
    }

    // ------------------------------------------------------------------- edit

    fun startEdit() {
        if (memoryText != null) {
            _uiState.value = TextViewerUiState.Editing(title, memoryText!!, isSaving = false)
            return
        }
        val target = activeUri ?: return
        viewModelScope.launch {
            when (val result = fileRepository.readFullText(target, limits.textFullLoadMax, effectiveCharset)) {
                is FwResult.Success -> _uiState.value = TextViewerUiState.Editing(title, result.data)
                is FwResult.Failure -> _uiState.value = TextViewerUiState.Error(result.error)
            }
        }
    }

    fun updateEditText(newText: String) {
        val current = _uiState.value as? TextViewerUiState.Editing ?: return
        _uiState.value = current.copy(text = newText)
    }

    fun cancelEdit() = publishReady()

    fun formatEdit(formatting: FormattingPreferences) {
        val current = _uiState.value as? TextViewerUiState.Editing ?: return
        viewModelScope.launch {
            val formatted = withContext(dispatchers.default) {
                com.lianglliu.filewise.core.domain.format.TextFormatHelper.format(current.text, title, formatting)
            }
            _uiState.value = TextViewerUiState.Editing(title, formatted, isSaving = current.isSaving)
        }
    }

    fun formatEdit(tabSize: Int = 2) {
        formatEdit(FormattingPreferences(tabSize = tabSize))
    }

    fun minifyEdit() {
        val current = _uiState.value as? TextViewerUiState.Editing ?: return
        viewModelScope.launch {
            val minified = withContext(dispatchers.default) {
                com.lianglliu.filewise.core.domain.format.TextFormatHelper.minify(current.text, title)
            }
            _uiState.value = TextViewerUiState.Editing(title, minified, isSaving = current.isSaving)
        }
    }

    fun formatReady(formatting: FormattingPreferences) {
        if (memoryText != null) {
            val formatted = com.lianglliu.filewise.core.domain.format.TextFormatHelper.format(memoryText!!, title, formatting)
            _uiState.value = TextViewerUiState.Editing(title, formatted, isSaving = false)
            return
        }
        val target = activeUri ?: return
        viewModelScope.launch {
            when (val result = fileRepository.readFullText(target, limits.textFullLoadMax, effectiveCharset)) {
                is FwResult.Success -> {
                    val formatted = withContext(dispatchers.default) {
                        com.lianglliu.filewise.core.domain.format.TextFormatHelper.format(result.data, title, formatting)
                    }
                    _uiState.value = TextViewerUiState.Editing(title, formatted, isSaving = false)
                }
                is FwResult.Failure -> _uiState.value = TextViewerUiState.Error(result.error)
            }
        }
    }

    fun formatReady(tabSize: Int = 2) {
        formatReady(FormattingPreferences(tabSize = tabSize))
    }

    fun minifyReady() {
        if (memoryText != null) {
            val minified = com.lianglliu.filewise.core.domain.format.TextFormatHelper.minify(memoryText!!, title)
            _uiState.value = TextViewerUiState.Editing(title, minified, isSaving = false)
            return
        }
        val target = activeUri ?: return
        viewModelScope.launch {
            when (val result = fileRepository.readFullText(target, limits.textFullLoadMax, effectiveCharset)) {
                is FwResult.Success -> {
                    val minified = withContext(dispatchers.default) {
                        com.lianglliu.filewise.core.domain.format.TextFormatHelper.minify(result.data, title)
                    }
                    _uiState.value = TextViewerUiState.Editing(title, minified, isSaving = false)
                }
                is FwResult.Failure -> _uiState.value = TextViewerUiState.Error(result.error)
            }
        }
    }

    fun setSpecialModeActive(active: Boolean) {
        val ready = _uiState.value as? TextViewerUiState.Ready ?: return
        if (active && ready.previewContent == null) {
            loadPreviewContent()
        }
        updateReady { it.copy(isSpecialModeActive = active) }
    }

    private fun loadPreviewContent() {
        if (memoryText != null) {
            updateReady { it.copy(previewContent = memoryText) }
            return
        }
        val target = activeUri ?: return
        viewModelScope.launch {
            when (val result = fileRepository.readFullText(target, limits.textFullLoadMax, effectiveCharset)) {
                is FwResult.Success -> updateReady { it.copy(previewContent = result.data) }
                is FwResult.Failure -> Unit
            }
        }
    }

    private fun computeSpecialMode(fileName: String): SpecialViewMode {
        val ext = fileName.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        return when (ext) {
            "md", "markdown", "mdown", "mkd" -> SpecialViewMode.MARKDOWN
            "csv", "tsv" -> SpecialViewMode.CSV
            else -> SpecialViewMode.NONE
        }
    }

    fun saveEdit(
        formatting: FormattingPreferences? = null,
        onSuccess: () -> Unit = {},
        onFailure: (String) -> Unit = {},
        onNeedSaveAs: () -> Unit = {}
    ) {
        val current = _uiState.value as? TextViewerUiState.Editing ?: return
        val target = activeUri ?: run {
            onNeedSaveAs()
            return
        }
        viewModelScope.launch {
            _uiState.value = current.copy(isSaving = true)
            val textToSave = if (formatting != null && formatting.formatOnSave) {
                withContext(dispatchers.default) {
                    com.lianglliu.filewise.core.domain.format.TextFormatHelper.format(current.text, title, formatting)
                }
            } else {
                current.text
            }
            when (val result = fileRepository.saveText(target, textToSave, effectiveCharset)) {
                is FwResult.Success -> {
                    _uiState.value = TextViewerUiState.Editing(title, textToSave, isSaving = false)
                    onSuccess()
                    indexFile() // 文件内容已变化，重建索引与缓存
                }
                is FwResult.Failure -> {
                    if (result.error is FwError.PermissionDenied || result.error is FwError.UriExpired) {
                        onNeedSaveAs()
                    } else {
                        onFailure(result.error.toString())
                    }
                    _uiState.value = TextViewerUiState.Editing(title, textToSave, isSaving = false)
                }
            }
        }
    }

    fun saveToUri(
        newUri: Uri,
        newTitle: String? = null,
        formatting: FormattingPreferences? = null,
        onSuccess: () -> Unit = {},
        onFailure: (String) -> Unit = {}
    ) {
        val current = _uiState.value as? TextViewerUiState.Editing ?: return
        viewModelScope.launch {
            _uiState.value = current.copy(isSaving = true)
            val textToSave = if (formatting != null && formatting.formatOnSave) {
                withContext(dispatchers.default) {
                    com.lianglliu.filewise.core.domain.format.TextFormatHelper.format(current.text, title, formatting)
                }
            } else {
                current.text
            }
            when (val result = fileRepository.saveText(newUri, textToSave, effectiveCharset)) {
                is FwResult.Success -> {
                    activeUri = newUri
                    memoryText = null
                    memoryLines = null
                    val finalTitle = newTitle ?: runCatching {
                        fileRepository.getDescriptor(newUri).displayName
                    }.getOrNull() ?: newUri.lastPathSegment ?: title
                    title = finalTitle
                    _uiState.value = TextViewerUiState.Editing(title, textToSave, isSaving = false)
                    onSuccess()
                    indexFile()
                }
                is FwResult.Failure -> {
                    _uiState.value = TextViewerUiState.Editing(title, textToSave, isSaving = false)
                    onFailure(result.error.toString())
                }
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun publishReady() {
        val specialMode = computeSpecialMode(title)
        val initialSpecialActive = specialMode != SpecialViewMode.NONE
        _uiState.value = TextViewerUiState.Ready(
            title = title,
            totalLines = totalLines,
            totalBytes = totalBytes,
            charsetName = effectiveCharset.name(),
            isAutoCharset = overrideCharset == null,
            supportsEncodingSwitch = activeUri != null,
            // 内存源（剪贴板/示例）恒可编辑；磁盘文件受全量加载阈值门控
            canEdit = memoryText != null || totalBytes <= limits.textFullLoadMax,
            canSave = true,
            search = SearchState.Idle,
            revision = dataRevision,
            specialViewMode = specialMode,
            isSpecialModeActive = initialSpecialActive,
            previewContent = memoryText
        )
        if (initialSpecialActive && memoryText == null && activeUri != null) {
            loadPreviewContent()
        }
    }

    private inline fun updateReady(transform: (TextViewerUiState.Ready) -> TextViewerUiState.Ready) {
        val current = _uiState.value
        if (current is TextViewerUiState.Ready) {
            _uiState.value = transform(current)
        }
    }

    companion object {
        val PAGE_LINES = Limits.LINE_INDEX_ANCHOR_STEP
        val CHARSET_OPTIONS = listOf("UTF-8", "GB18030", "Big5", "Shift_JIS", "UTF-16LE", "UTF-16BE")
        private const val CHARSET_PROBE_BYTES = 16 * 1024

        @Suppress("LongParameterList")
        fun provideFactory(
            uri: Uri?,
            initialText: String?,
            initialTitle: String,
            fileRepository: FileRepository,
            dispatchers: DispatcherProvider,
            limits: Limits,
            charsetDetector: CharsetDetector,
            securityScanner: FileSecurityScanner = FileSecurityScanner()
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return TextViewerViewModel(
                    uri = uri,
                    initialText = initialText,
                    initialTitle = initialTitle,
                    fileRepository = fileRepository,
                    dispatchers = dispatchers,
                    limits = limits,
                    charsetDetector = charsetDetector,
                    securityScanner = securityScanner
                ) as T
            }
        }
    }
}
