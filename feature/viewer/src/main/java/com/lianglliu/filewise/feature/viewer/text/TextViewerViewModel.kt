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
import com.lianglliu.filewise.core.domain.format.TextFormatHelper
import com.lianglliu.filewise.core.domain.highlight.LineSyntaxTokenizer
import com.lianglliu.filewise.core.domain.highlight.SyntaxLanguage
import com.lianglliu.filewise.core.domain.io.LineAnchor
import com.lianglliu.filewise.core.domain.io.LineIndexer
import com.lianglliu.filewise.core.domain.io.TextWindowReader
import com.lianglliu.filewise.core.domain.search.StreamSearchResult
import com.lianglliu.filewise.core.domain.search.StreamTextSearcher
import com.lianglliu.filewise.core.domain.search.TextSearcher
import com.lianglliu.filewise.core.domain.security.FileSecurityScanner
import com.lianglliu.filewise.core.domain.security.SecurityScanResult
import com.lianglliu.filewise.core.model.FormattingPreferences
import com.lianglliu.filewise.core.model.Limits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.Locale
import kotlin.coroutines.coroutineContext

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
        val previewContent: String? = null,
        val previewTooLarge: Boolean = false,
        val isTruncatedByReadCap: Boolean = false,
        val readHardCapBytes: Long = Limits.DEFAULT.readHardCap,
        val isFormattable: Boolean = false,
        val syntaxLanguage: SyntaxLanguage = SyntaxLanguage.PLAIN
    ) : TextViewerUiState

    data class Editing(
        val title: String,
        val text: String,
        val isSaving: Boolean = false,
        val isDirty: Boolean = false,
        val isFormattable: Boolean = false,
        val editRevision: Int = 0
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
        val ext = title.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "md", "markdown" -> "text/markdown"
            "csv" -> "text/csv"
            "tsv" -> "text/tab-separated-values"
            "html", "htm" -> "text/html"
            "xml" -> "application/xml"
            "json" -> "application/json"
            else -> "text/plain"
        }
    }

    private val _uiState = MutableStateFlow<TextViewerUiState>(TextViewerUiState.Loading)
    val uiState: StateFlow<TextViewerUiState> = _uiState.asStateFlow()

    private val _loadedPages = MutableStateFlow<Map<Int, List<String>>>(emptyMap())
    /** 视口内已加载的 512 行分页快照（上限 PAGE_CACHE_PAGES=9 页），驱动按行虚拟化 LazyColumn 精确跳转。 */
    val loadedPages: StateFlow<Map<Int, List<String>>> = _loadedPages.asStateFlow()

    private val windowReader = TextWindowReader(dispatcher = dispatchers.io)
    private val streamSearcher = StreamTextSearcher(windowReader, dispatcher = dispatchers.io)
    private val lineSearcher = TextSearcher()

    // 内存源（剪贴板 / 示例文本）：无需索引，直接分页切片
    private var memoryText: String? = initialText
    private var memoryLines: List<String>? = null

    private var title: String = initialTitle
    private var anchors: List<LineAnchor> = emptyList()
    private var detectedCharset: Charset = StandardCharsets.UTF_8
    private var overrideCharset: Charset? = null
    private var indexCharset: Charset = StandardCharsets.UTF_8
    private var totalLines: Int = 0
    private var totalBytes: Long = 0L
    private var truncatedByReadCap: Boolean = false
    private var lastSearchQuery: String = ""
    private var lastSearchIgnoreCase: Boolean = true
    private var searchJob: Job? = null
    private var lastProgressEmitMs: Long = 0L
    private var dataRevision: Int = 0
    private var userSpecialModePreference: Boolean? = null
    private var cachedPreviewContent: String? = null
    private var detectedSyntaxLanguage: SyntaxLanguage = LineSyntaxTokenizer.detectLanguage(initialTitle)
    private var editOriginalText: String = ""
    private var editRevisionCounter: Int = 0
    private var formattedForPendingSaveAs: Boolean = false
    private val editMutex = Mutex()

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
            loadMemorySource(memoryText!!)
        } else if (activeUri != null) {
            indexFile(skipSecurityScan = false)
        } else {
            _uiState.value = TextViewerUiState.Error(FwError.NotFound())
        }
    }

    private fun loadMemorySource(text: String) {
        viewModelScope.launch {
            val scan = withContext(dispatchers.default) { securityScanner.scanContent(text) }
            if (scan is SecurityScanResult.ThreatDetected) {
                _uiState.value = TextViewerUiState.Error(scan.toFwError())
                return@launch
            }
            val (lines, byteCount) = withContext(dispatchers.default) {
                text.lines() to text.toByteArray(StandardCharsets.UTF_8).size.toLong()
            }
            memoryLines = lines
            totalLines = lines.size
            totalBytes = byteCount
            title = initialTitle
            cachedPreviewContent = text
            detectedSyntaxLanguage = LineSyntaxTokenizer.detectLanguage(
                fileName = title,
                contentSample = lines.take(4).joinToString("\n")
            )
            publishReady()
            ensurePages(0)
        }
    }

    // ---------------------------------------------------------------- paging

    val pageCount: Int
        get() = if (totalLines == 0) 1 else (totalLines + PAGE_LINES - 1) / PAGE_LINES

    suspend fun pageLines(page: Int): List<String> {
        if (page < 0) return emptyList()
        memoryLines?.let { lines ->
            val from = page * PAGE_LINES
            if (from >= lines.size) return emptyList()
            return lines.subList(from, minOf(from + PAGE_LINES, lines.size))
        }
        val requestRevision = synchronized(pageLock) {
            pageCache[page]?.let { return it }
            dataRevision
        }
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
                // 单页 IO 失败不写入缓存，滚动回来可自动重试
                return emptyList()
            }
            synchronized(pageLock) {
                if (dataRevision == requestRevision) {
                    pageCache[page] = lines
                    _loadedPages.value = pageCache.toMap()
                }
            }
            lines
        } finally {
            synchronized(pageLock) {
                if (inFlightPages[page] === deferred) {
                    inFlightPages.remove(page)
                }
            }
        }
    }

    private fun invalidatePages() {
        synchronized(pageLock) {
            pageCache.clear()
            inFlightPages.values.forEach { it.cancel() }
            inFlightPages.clear()
            _loadedPages.value = emptyMap()
        }
    }

    /** 视口翻页时预取邻近页，滚动无感加载。 */
    fun ensurePages(centerPage: Int) {
        val count = pageCount
        memoryLines?.let { lines ->
            val snapshot = LinkedHashMap<Int, List<String>>()
            for (p in (centerPage - 1)..(centerPage + 2)) {
                if (p < 0 || p >= count) continue
                val from = p * PAGE_LINES
                if (from < lines.size) {
                    snapshot[p] = lines.subList(from, minOf(from + PAGE_LINES, lines.size))
                }
            }
            _loadedPages.value = snapshot
            return
        }
        for (p in (centerPage - 1)..(centerPage + 2)) {
            if (p < 0 || p >= count) continue
            viewModelScope.launch {
                try {
                    pageLines(p)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
            }
        }
    }

    private suspend fun loadPageFromDisk(page: Int): List<String> {
        val target = activeUri ?: throw IOException("No active URI")
        return windowReader.readLinesPage(
            openStream = {
                when (val res = fileRepository.openStream(target)) {
                    is FwResult.Success -> res.data
                    is FwResult.Failure -> throw IOException("Open stream failed: ${res.error}")
                }
            },
            anchors = anchors,
            charset = effectiveCharset,
            startLine = page * PAGE_LINES,
            maxLines = PAGE_LINES
        )
    }

    // --------------------------------------------------------------- indexing

    private fun indexFile(skipSecurityScan: Boolean) {
        val target = activeUri ?: return
        viewModelScope.launch {
            val descriptor = try {
                fileRepository.getDescriptor(target)
            } catch (e: CancellationException) {
                throw e
            } catch (_: SecurityException) {
                _uiState.value = TextViewerUiState.Error(FwError.UriExpired)
                return@launch
            } catch (_: FileNotFoundException) {
                _uiState.value = TextViewerUiState.Error(FwError.NotFound())
                return@launch
            } catch (t: Throwable) {
                _uiState.value = TextViewerUiState.Error(FwError.Io(t.message))
                return@launch
            }
            title = descriptor.displayName

            val header = when (val h = fileRepository.readHeader(target, CHARSET_PROBE_BYTES)) {
                is FwResult.Success -> h.data
                is FwResult.Failure -> {
                    _uiState.value = TextViewerUiState.Error(h.error)
                    return@launch
                }
            }

            detectedCharset = withContext(dispatchers.default) { charsetDetector.detect(header) }
            val headerSample = withContext(dispatchers.default) {
                runCatching { String(header, detectedCharset) }.getOrNull()
            }
            detectedSyntaxLanguage = LineSyntaxTokenizer.detectLanguage(
                fileName = descriptor.displayName,
                contentSample = headerSample?.take(1024).orEmpty()
            )

            if (!skipSecurityScan) {
                val securityScan = withContext(dispatchers.default) {
                    securityScanner.scan(
                        headerBytes = header,
                        textSample = headerSample,
                        fileName = descriptor.displayName
                    )
                }
                if (securityScan is SecurityScanResult.ThreatDetected) {
                    _uiState.value = TextViewerUiState.Error(securityScan.toFwError())
                    return@launch
                }
            }

            indexCharset = detectedCharset
            runIndexing(effectiveCharset, descriptor.sizeBytes, restoreQuery = false)
        }
    }

    private suspend fun runIndexing(charset: Charset, declaredBytes: Long, restoreQuery: Boolean) {
        val target = activeUri ?: return
        val savedQuery = if (restoreQuery) lastSearchQuery else ""
        indexCharset = charset
        cachedPreviewContent = null
        cancelSearch()
        invalidatePages()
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
        val result = try {
            withContext(dispatchers.io) {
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
        } catch (e: CancellationException) {
            throw e
        } catch (_: OutOfMemoryError) {
            _uiState.value = TextViewerUiState.Error(FwError.OutOfMemory)
            return
        } catch (_: SecurityException) {
            _uiState.value = TextViewerUiState.Error(FwError.UriExpired)
            return
        } catch (_: FileNotFoundException) {
            _uiState.value = TextViewerUiState.Error(FwError.NotFound())
            return
        } catch (t: Throwable) {
            _uiState.value = TextViewerUiState.Error(FwError.Io(t.message))
            return
        }

        // 采用索引器解析 BOM 后的精确字节序字符集，避免通用 UTF-16 锚点跳转乱码
        indexCharset = result.charset
        if (overrideCharset == null) {
            detectedCharset = result.charset
        }
        anchors = result.anchors
        totalLines = result.totalLines
        totalBytes = if (declaredBytes > 0) declaredBytes else result.totalBytes
        truncatedByReadCap = result.isTruncated
        synchronized(pageLock) { dataRevision++ }
        publishReady()
        ensurePages(0)
        if (savedQuery.isNotBlank()) {
            search(savedQuery, ignoreCase = lastSearchIgnoreCase)
        }
    }

    private fun emitIndexingProgress(lines: Int, bytes: Long, declaredBytes: Long) {
        val now = System.currentTimeMillis()
        if (now - lastProgressEmitMs < Limits.PROGRESS_THROTTLE_MS) return
        lastProgressEmitMs = now
        _uiState.update { current ->
            if (current is TextViewerUiState.Indexing) {
                current.copy(indexedLines = lines, indexedBytes = bytes, totalBytes = declaredBytes)
            } else current
        }
    }

    // ---------------------------------------------------------------- charset

    fun setCharset(charsetName: String?) {
        if (activeUri == null) return
        val newOverride = charsetName?.let {
            try { Charset.forName(it) } catch (_: Throwable) { null }
        }
        if (newOverride == overrideCharset) return
        overrideCharset = newOverride
        cachedPreviewContent = null
        val pendingQuery = lastSearchQuery
        cancelSearch()
        invalidatePages()

        val newEffective = effectiveCharset
        if (LineIndexer.isUtf16(newEffective) != LineIndexer.isUtf16(indexCharset)) {
            viewModelScope.launch { runIndexing(newEffective, totalBytes, restoreQuery = true) }
        } else {
            indexCharset = newEffective
            synchronized(pageLock) { dataRevision++ }
            publishReady(reloadPreview = true)
            ensurePages(0)
            if (pendingQuery.isNotBlank()) search(pendingQuery, ignoreCase = lastSearchIgnoreCase)
        }
    }

    // ----------------------------------------------------------------- search

    fun search(query: String, ignoreCase: Boolean = true) {
        cancelSearch()
        lastSearchQuery = query
        lastSearchIgnoreCase = ignoreCase
        if (query.isBlank()) {
            updateReady { it.copy(search = SearchState.Idle) }
            return
        }
        // 搜索时若停留在富文本预览/表格视图，自动切回流式文本以便高亮与跳转命中行
        updateReady {
            it.copy(
                search = SearchState.Searching(0, 0),
                isSpecialModeActive = false
            )
        }
        searchJob = viewModelScope.launch {
            val result = withContext(dispatchers.default) {
                if (memoryLines != null) searchMemoryLines(query, ignoreCase) else searchStream(query, ignoreCase)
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
     * 复制全文：受 Android Binder 1MB 事务上限约束，超限直接回调 onFailure，避免 TransactionTooLargeException。
     */
    fun copyAll(onSuccess: (String) -> Unit, onFailure: () -> Unit) {
        viewModelScope.launch {
            val cap = minOf(limits.textFullLoadMax, SAFE_IPC_TEXT_MAX_BYTES)
            if (memoryText != null) {
                val mem = memoryText!!
                if (mem.length.toLong() * 2L > cap) onFailure() else onSuccess(mem)
                return@launch
            }
            val target = activeUri ?: run { onFailure(); return@launch }
            when (val r = fileRepository.readFullText(target, cap, effectiveCharset)) {
                is FwResult.Success -> {
                    if (r.data.length.toLong() * 2L > cap) onFailure() else onSuccess(r.data)
                }
                is FwResult.Failure -> onFailure()
            }
        }
    }

    /** 分享全文：与复制同门控。 */
    fun share(onSuccess: (String) -> Unit, onFailure: () -> Unit) = copyAll(onSuccess, onFailure)

    fun clearSearch() {
        cancelSearch()
        lastSearchQuery = ""
        updateReady { it.copy(search = SearchState.Idle) }
    }

    private fun cancelSearch() {
        searchJob?.cancel()
        searchJob = null
    }

    private suspend fun searchMemoryLines(query: String, ignoreCase: Boolean): StreamSearchResult {
        val matches = mutableListOf<Int>()
        var total = 0
        var truncated = false
        val lines = memoryLines ?: return StreamSearchResult(emptyList(), 0, false, 0)
        for ((i, line) in lines.withIndex()) {
            coroutineContext.ensureActive()
            val hits = lineSearcher.search(line, query, ignoreCase = ignoreCase)
            if (hits.isNotEmpty()) {
                total += hits.size
                if (matches.size < Limits.SEARCH_MAX_MATCHES) {
                    matches.add(i)
                } else {
                    truncated = true
                }
            }
            if (i % Limits.SEARCH_SCAN_BLOCK_LINES == 0) {
                updateReady { it.copy(search = SearchState.Searching(i, total)) }
            }
        }
        return StreamSearchResult(matches, total, isTruncated = truncated, scannedLines = lines.size)
    }

    private suspend fun searchStream(query: String, ignoreCase: Boolean): StreamSearchResult {
        val target = activeUri ?: return StreamSearchResult(emptyList(), 0, false, 0)
        val context = currentCoroutineContext()
        return streamSearcher.search(
            openStream = { fileRepository.openStream(target).getOrNull() },
            anchors = anchors,
            charset = effectiveCharset,
            totalLines = totalLines,
            query = query,
            ignoreCase = ignoreCase,
            checkCancelled = { context.ensureActive() },
            onProgress = { scanned, matches ->
                updateReady { it.copy(search = SearchState.Searching(scanned, matches)) }
            }
        )
    }

    // ------------------------------------------------------------------- edit

    fun startEdit() {
        formattedForPendingSaveAs = false
        val formattable = isCodeFormattable(title)
        if (memoryText != null) {
            editOriginalText = memoryText!!
            editRevisionCounter++
            _uiState.value = TextViewerUiState.Editing(
                title = title,
                text = memoryText!!,
                isSaving = false,
                isDirty = false,
                isFormattable = formattable,
                editRevision = editRevisionCounter
            )
            return
        }
        val target = activeUri ?: return
        viewModelScope.launch {
            when (val result = fileRepository.readFullText(target, limits.textFullLoadMax, effectiveCharset)) {
                is FwResult.Success -> {
                    editOriginalText = result.data
                    editRevisionCounter++
                    _uiState.value = TextViewerUiState.Editing(
                        title = title,
                        text = result.data,
                        isSaving = false,
                        isDirty = false,
                        isFormattable = formattable,
                        editRevision = editRevisionCounter
                    )
                }
                is FwResult.Failure -> _uiState.value = TextViewerUiState.Error(result.error)
            }
        }
    }

    fun updateEditText(newText: String) {
        formattedForPendingSaveAs = false
        _uiState.update { state ->
            if (state is TextViewerUiState.Editing && !state.isSaving) {
                state.copy(text = newText, isDirty = newText != editOriginalText)
            } else state
        }
    }

    fun cancelEdit() {
        if ((_uiState.value as? TextViewerUiState.Editing)?.isSaving == true) return
        formattedForPendingSaveAs = false
        publishReady(reloadPreview = false)
    }

    fun formatEdit(formatting: FormattingPreferences) {
        val current = _uiState.value as? TextViewerUiState.Editing ?: return
        if (current.isSaving) return
        viewModelScope.launch {
            editMutex.withLock {
                val active = _uiState.value as? TextViewerUiState.Editing ?: return@withLock
                val snapshot = active.text
                val formatted = withContext(dispatchers.default) {
                    TextFormatHelper.format(snapshot, title, formatting)
                }
                editRevisionCounter++
                _uiState.update { state ->
                    if (state is TextViewerUiState.Editing && state.text == snapshot) {
                        state.copy(
                            text = formatted,
                            isDirty = formatted != editOriginalText,
                            editRevision = editRevisionCounter
                        )
                    } else state
                }
            }
        }
    }

    fun formatEdit(tabSize: Int = 2) {
        formatEdit(FormattingPreferences(tabSize = tabSize))
    }

    fun minifyEdit() {
        val current = _uiState.value as? TextViewerUiState.Editing ?: return
        if (current.isSaving || !current.isFormattable) return
        viewModelScope.launch {
            editMutex.withLock {
                val active = _uiState.value as? TextViewerUiState.Editing ?: return@withLock
                val snapshot = active.text
                val minified = withContext(dispatchers.default) {
                    TextFormatHelper.minify(snapshot, title)
                }
                editRevisionCounter++
                _uiState.update { state ->
                    if (state is TextViewerUiState.Editing && state.text == snapshot) {
                        state.copy(
                            text = minified,
                            isDirty = minified != editOriginalText,
                            editRevision = editRevisionCounter
                        )
                    } else state
                }
            }
        }
    }

    fun formatReady(formatting: FormattingPreferences) {
        val formattable = isCodeFormattable(title)
        if (memoryText != null) {
            val raw = memoryText!!
            viewModelScope.launch {
                val formatted = withContext(dispatchers.default) {
                    TextFormatHelper.format(raw, title, formatting)
                }
                editOriginalText = raw
                editRevisionCounter++
                _uiState.value = TextViewerUiState.Editing(
                    title = title,
                    text = formatted,
                    isSaving = false,
                    isDirty = formatted != raw,
                    isFormattable = formattable,
                    editRevision = editRevisionCounter
                )
            }
            return
        }
        val target = activeUri ?: return
        viewModelScope.launch {
            when (val result = fileRepository.readFullText(target, limits.textFullLoadMax, effectiveCharset)) {
                is FwResult.Success -> {
                    val formatted = withContext(dispatchers.default) {
                        TextFormatHelper.format(result.data, title, formatting)
                    }
                    editOriginalText = result.data
                    editRevisionCounter++
                    _uiState.value = TextViewerUiState.Editing(
                        title = title,
                        text = formatted,
                        isSaving = false,
                        isDirty = formatted != result.data,
                        isFormattable = formattable,
                        editRevision = editRevisionCounter
                    )
                }
                is FwResult.Failure -> _uiState.value = TextViewerUiState.Error(result.error)
            }
        }
    }

    fun formatReady(tabSize: Int = 2) {
        formatReady(FormattingPreferences(tabSize = tabSize))
    }

    fun minifyReady() {
        val formattable = isCodeFormattable(title)
        if (!formattable) return
        if (memoryText != null) {
            val raw = memoryText!!
            viewModelScope.launch {
                val minified = withContext(dispatchers.default) {
                    TextFormatHelper.minify(raw, title)
                }
                editOriginalText = raw
                editRevisionCounter++
                _uiState.value = TextViewerUiState.Editing(
                    title = title,
                    text = minified,
                    isSaving = false,
                    isDirty = minified != raw,
                    isFormattable = true,
                    editRevision = editRevisionCounter
                )
            }
            return
        }
        val target = activeUri ?: return
        viewModelScope.launch {
            when (val result = fileRepository.readFullText(target, limits.textFullLoadMax, effectiveCharset)) {
                is FwResult.Success -> {
                    val minified = withContext(dispatchers.default) {
                        TextFormatHelper.minify(result.data, title)
                    }
                    editOriginalText = result.data
                    editRevisionCounter++
                    _uiState.value = TextViewerUiState.Editing(
                        title = title,
                        text = minified,
                        isSaving = false,
                        isDirty = minified != result.data,
                        isFormattable = true,
                        editRevision = editRevisionCounter
                    )
                }
                is FwResult.Failure -> _uiState.value = TextViewerUiState.Error(result.error)
            }
        }
    }

    fun setSpecialModeActive(active: Boolean) {
        val ready = _uiState.value as? TextViewerUiState.Ready ?: return
        if (active && ready.previewTooLarge) return
        userSpecialModePreference = active
        if (active && ready.previewContent == null) {
            loadPreviewContent()
        }
        updateReady { it.copy(isSpecialModeActive = active) }
    }

    private fun loadPreviewContent() {
        if (memoryText != null) {
            cachedPreviewContent = memoryText
            updateReady { it.copy(previewContent = memoryText, previewTooLarge = false) }
            return
        }
        val target = activeUri ?: return
        viewModelScope.launch {
            when (val result = fileRepository.readFullText(target, limits.textFullLoadMax, effectiveCharset)) {
                is FwResult.Success -> {
                    cachedPreviewContent = result.data
                    updateReady {
                        it.copy(previewContent = result.data, previewTooLarge = false)
                    }
                }
                is FwResult.Failure -> {
                    // 文件过大无法加载富文本预览时，降级到流式纯文本并标记提示横幅
                    cachedPreviewContent = null
                    updateReady {
                        it.copy(
                            isSpecialModeActive = false,
                            previewContent = null,
                            previewTooLarge = result.error is FwError.TooLarge || result.error is FwError.OutOfMemory
                        )
                    }
                }
            }
        }
    }

    private fun computeSpecialMode(fileName: String): SpecialViewMode {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return when (ext) {
            "md", "markdown", "mdown", "mkd" -> SpecialViewMode.MARKDOWN
            "csv", "tsv" -> SpecialViewMode.CSV
            else -> SpecialViewMode.NONE
        }
    }

    fun saveEdit(
        formatting: FormattingPreferences? = null,
        onSuccess: () -> Unit = {},
        onFailure: (FwError) -> Unit = {},
        onNeedSaveAs: () -> Unit = {}
    ) {
        val current = _uiState.value as? TextViewerUiState.Editing ?: return
        if (current.isSaving) return
        val target = activeUri ?: run {
            onNeedSaveAs()
            return
        }
        viewModelScope.launch {
            _uiState.update { state ->
                if (state is TextViewerUiState.Editing) state.copy(isSaving = true) else state
            }
            val shouldFormat = formatting != null && formatting.formatOnSave
            val textToSave = if (shouldFormat) {
                withContext(dispatchers.default) {
                    TextFormatHelper.format(current.text, title, formatting)
                }
            } else {
                current.text
            }
            when (val result = fileRepository.saveText(target, textToSave, effectiveCharset)) {
                is FwResult.Success -> {
                    editOriginalText = textToSave
                    cachedPreviewContent = textToSave
                    formattedForPendingSaveAs = false
                    // 保持 isSaving=true 直至 indexFile 完成状态切换，避免中间窗口接受用户输入后被重建索引覆盖
                    _uiState.value = TextViewerUiState.Editing(
                        title = title,
                        text = textToSave,
                        isSaving = true,
                        isDirty = false,
                        isFormattable = current.isFormattable,
                        editRevision = ++editRevisionCounter
                    )
                    onSuccess()
                    // 用户刚保存的合法编辑不再误触发安全扫描拦截
                    indexFile(skipSecurityScan = true)
                }
                is FwResult.Failure -> {
                    if (result.error is FwError.PermissionDenied || result.error is FwError.UriExpired) {
                        formattedForPendingSaveAs = shouldFormat
                        _uiState.value = TextViewerUiState.Editing(
                            title = title,
                            text = textToSave,
                            isSaving = false,
                            isDirty = textToSave != editOriginalText,
                            isFormattable = current.isFormattable,
                            editRevision = if (shouldFormat) ++editRevisionCounter else current.editRevision
                        )
                        onNeedSaveAs()
                    } else {
                        _uiState.value = TextViewerUiState.Editing(
                            title = title,
                            text = textToSave,
                            isSaving = false,
                            isDirty = textToSave != editOriginalText,
                            isFormattable = current.isFormattable,
                            editRevision = if (shouldFormat) ++editRevisionCounter else current.editRevision
                        )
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
        val stateSnapshot = _uiState.value
        if (stateSnapshot is TextViewerUiState.Editing) {
            if (stateSnapshot.isSaving) return
            viewModelScope.launch {
                _uiState.update { state ->
                    if (state is TextViewerUiState.Editing) state.copy(isSaving = true) else state
                }
                val shouldFormat = formatting != null && formatting.formatOnSave && !formattedForPendingSaveAs
                val textToSave = if (shouldFormat) {
                    withContext(dispatchers.default) {
                        TextFormatHelper.format(stateSnapshot.text, title, formatting)
                    }
                } else {
                    stateSnapshot.text
                }
                when (val result = fileRepository.saveText(newUri, textToSave, effectiveCharset)) {
                    is FwResult.Success -> {
                        activeUri = newUri
                        memoryText = null
                        memoryLines = null
                        editOriginalText = textToSave
                        cachedPreviewContent = textToSave
                        formattedForPendingSaveAs = false
                        val finalTitle = newTitle ?: try {
                            fileRepository.getDescriptor(newUri).displayName
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            newUri.lastPathSegment ?: title
                        }
                        title = finalTitle
                        _uiState.value = TextViewerUiState.Editing(
                            title = title,
                            text = textToSave,
                            isSaving = true,
                            isDirty = false,
                            isFormattable = isCodeFormattable(title),
                            editRevision = ++editRevisionCounter
                        )
                        onSuccess()
                        indexFile(skipSecurityScan = true)
                    }
                    is FwResult.Failure -> {
                        _uiState.value = TextViewerUiState.Editing(
                            title = title,
                            text = textToSave,
                            isSaving = false,
                            isDirty = textToSave != editOriginalText,
                            isFormattable = stateSnapshot.isFormattable,
                            editRevision = if (shouldFormat) ++editRevisionCounter else stateSnapshot.editRevision
                        )
                        onFailure(result.error)
                    }
                }
            }
            return
        }

        // 浏览态主动「另存为」导出
        if (stateSnapshot !is TextViewerUiState.Ready) return
        viewModelScope.launch {
            val content = if (memoryText != null) {
                memoryText!!
            } else {
                val src = activeUri ?: run { onFailure(FwError.NotFound()); return@launch }
                when (val r = fileRepository.readFullText(src, limits.textFullLoadMax, effectiveCharset)) {
                    is FwResult.Success -> r.data
                    is FwResult.Failure -> {
                        onFailure(r.error)
                        return@launch
                    }
                }
            }
            when (val res = fileRepository.saveText(newUri, content, effectiveCharset)) {
                is FwResult.Success -> onSuccess()
                is FwResult.Failure -> onFailure(res.error)
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun isCodeFormattable(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in FORMATTABLE_EXTENSIONS
    }

    private fun publishReady(reloadPreview: Boolean = true) {
        val specialMode = computeSpecialMode(title)
        val previewExceedsLimit = memoryText == null && totalBytes > limits.textFullLoadMax
        val initialSpecialActive = when {
            specialMode == SpecialViewMode.NONE -> false
            previewExceedsLimit -> false
            userSpecialModePreference != null -> userSpecialModePreference!!
            else -> true
        }
        val existingPreview = when {
            memoryText != null -> memoryText
            !reloadPreview -> cachedPreviewContent
            else -> null
        }
        _uiState.value = TextViewerUiState.Ready(
            title = title,
            totalLines = totalLines,
            totalBytes = totalBytes,
            charsetName = effectiveCharset.name(),
            isAutoCharset = overrideCharset == null,
            supportsEncodingSwitch = activeUri != null,
            canEdit = memoryText != null || totalBytes <= limits.textFullLoadMax,
            canSave = true,
            search = SearchState.Idle,
            revision = dataRevision,
            specialViewMode = specialMode,
            isSpecialModeActive = initialSpecialActive,
            previewContent = existingPreview,
            previewTooLarge = specialMode != SpecialViewMode.NONE && previewExceedsLimit,
            isTruncatedByReadCap = truncatedByReadCap,
            readHardCapBytes = limits.readHardCap,
            isFormattable = isCodeFormattable(title),
            syntaxLanguage = detectedSyntaxLanguage
        )
        if (initialSpecialActive && existingPreview == null && memoryText == null && activeUri != null) {
            loadPreviewContent()
        }
    }

    private inline fun updateReady(transform: (TextViewerUiState.Ready) -> TextViewerUiState.Ready) {
        _uiState.update { current ->
            if (current is TextViewerUiState.Ready) transform(current) else current
        }
    }

    companion object {
        val PAGE_LINES = Limits.LINE_INDEX_ANCHOR_STEP
        val CHARSET_OPTIONS = listOf("UTF-8", "GB18030", "Big5", "Shift_JIS", "UTF-16LE", "UTF-16BE")
        private val FORMATTABLE_EXTENSIONS = setOf(
            "json", "jsonc", "geojson", "xml", "html", "htm", "xhtml", "svg", "plist", "pom",
            "sql", "kt", "kts", "java", "c", "cpp", "cc", "h", "hpp", "cs",
            "js", "mjs", "cjs", "jsx", "ts", "mts", "cts", "tsx", "css", "scss", "less",
            "go", "rs", "php", "dart", "swift", "gradle", "groovy"
        )
        private const val CHARSET_PROBE_BYTES = 16 * 1024
        const val SAFE_IPC_TEXT_MAX_BYTES = 256L * 1024L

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
                require(modelClass.isAssignableFrom(TextViewerViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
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
