package com.lianglliu.filewise.feature.viewer.hex

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.data.file.FileRepository
import com.lianglliu.filewise.core.domain.hex.HexDumper
import com.lianglliu.filewise.core.domain.hex.HexLine
import com.lianglliu.filewise.core.domain.io.ByteWindowReader
import com.lianglliu.filewise.core.model.Limits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

sealed interface HexViewerUiState {
    data object Loading : HexViewerUiState
    data class Ready(
        val title: String,
        val totalBytes: Long,
        val pageCount: Int,
        val isEmpty: Boolean = false,
        /** 数据版本：内容重载后自增，驱动分页缓存失效。 */
        val revision: Int = 0
    ) : HexViewerUiState
    data class Error(val error: FwError) : HexViewerUiState
}

/**
 * 十六进制查看器：[Limits.HEX_PAGE_BYTES] 每页、LRU [Limits.HEX_PAGE_CACHE] 页缓存、
 * 在途去重 + 视口邻近预取 + 响应式分页快照（支持按行虚拟化与精确偏移跳转）。
 */
class HexViewerViewModel(
    private val uri: Uri,
    private val fileRepository: FileRepository,
    private val dispatchers: DispatcherProvider,
    @Suppress("UNUSED_PARAMETER")
    private val limits: Limits = Limits.DEFAULT
) : ViewModel() {

    private val _uiState = MutableStateFlow<HexViewerUiState>(HexViewerUiState.Loading)
    val uiState: StateFlow<HexViewerUiState> = _uiState.asStateFlow()

    private val _loadedPages = MutableStateFlow<Map<Int, List<HexLine>>>(emptyMap())
    val loadedPages: StateFlow<Map<Int, List<HexLine>>> = _loadedPages.asStateFlow()

    private val _failedPages = MutableStateFlow<Set<Int>>(emptySet())
    val failedPages: StateFlow<Set<Int>> = _failedPages.asStateFlow()

    private class TerminalFwErrorException(val error: FwError) : IOException()

    private val byteReader = ByteWindowReader(dispatchers.io)
    private val dumper = HexDumper()

    private var title: String = ""
    private var dataRevision: Int = 0

    private val pageLock = Any()
    private val pageCache = object : LinkedHashMap<Int, List<HexLine>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, List<HexLine>>): Boolean =
            size > Limits.HEX_PAGE_CACHE
    }
    private val inFlightPages = mutableMapOf<Int, Deferred<List<HexLine>>>()

    init {
        load()
    }

    fun ensurePages(centerPage: Int) {
        val count = pageCount
        for (p in (centerPage - 1)..(centerPage + 2)) {
            if (p < 0 || p >= count) continue
            viewModelScope.launch {
                try {
                    pageDump(p)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
            }
        }
    }

    private val pageCount: Int
        get() {
            val ready = _uiState.value as? HexViewerUiState.Ready ?: return 1
            return ready.pageCount
        }

    fun retryPage(page: Int) {
        if (page < 0 || page >= pageCount) return
        _failedPages.update { it - page }
        viewModelScope.launch {
            try {
                pageDump(page)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
        }
    }

    suspend fun pageDump(page: Int): List<HexLine> {
        if (page < 0) return emptyList()
        val requestRev = synchronized(pageLock) {
            pageCache[page]?.let { return it }
            dataRevision
        }
        val deferred = synchronized(pageLock) {
            inFlightPages.getOrPut(page) {
                viewModelScope.async(start = CoroutineStart.LAZY) { loadPageFromDisk(page) }.also { job ->
                    job.invokeOnCompletion {
                        synchronized(pageLock) {
                            if (inFlightPages[page] === job) {
                                inFlightPages.remove(page)
                            }
                        }
                    }
                }
            }
        }
        val lines = try {
            deferred.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: TerminalFwErrorException) {
            _uiState.value = HexViewerUiState.Error(e.error)
            return emptyList()
        } catch (_: Throwable) {
            _failedPages.update { it + page }
            return emptyList()
        }
        synchronized(pageLock) {
            if (dataRevision == requestRev) {
                pageCache[page] = lines
                _loadedPages.value = pageCache.toMap()
            }
        }
        _failedPages.update { it - page }
        return lines
    }

    private suspend fun loadPageFromDisk(page: Int): List<HexLine> {
        val offset = page.toLong() * Limits.HEX_PAGE_BYTES
        val bytes = byteReader.readWindow(
            openStream = {
                when (val res = fileRepository.openStream(uri)) {
                    is FwResult.Success -> res.data
                    is FwResult.Failure -> {
                        if (res.error is FwError.UriExpired ||
                            res.error is FwError.PermissionDenied ||
                            res.error is FwError.NotFound
                        ) {
                            throw TerminalFwErrorException(res.error)
                        }
                        throw IOException("Failed to open stream: ${res.error}")
                    }
                }
            },
            offset = offset,
            maxBytes = Limits.HEX_PAGE_BYTES.toLong()
        ) ?: throw IOException("Null byte window at offset $offset")
        return dumper.dump(bytes, startOffset = offset)
    }

    private fun load() {
        viewModelScope.launch {
            try {
                val descriptor = fileRepository.getDescriptor(uri)
                title = descriptor.displayName
                var effectiveBytes = descriptor.sizeBytes
                var isEmptyFile = effectiveBytes == 0L
                if (effectiveBytes <= 0L) {
                    when (val opened = fileRepository.openStream(uri)) {
                        is FwResult.Success -> {
                            val counted = withContext(dispatchers.io) {
                                opened.data.use { stream ->
                                    val buf = ByteArray(32 * 1024)
                                    var total = 0L
                                    while (total < limits.readHardCap) {
                                        val toRead = minOf(buf.size.toLong(), limits.readHardCap - total).toInt()
                                        val r = stream.read(buf, 0, toRead)
                                        if (r == -1) break
                                        total += r
                                    }
                                    total
                                }
                            }
                            effectiveBytes = counted
                            isEmptyFile = counted == 0L
                        }
                        is FwResult.Failure -> {
                            _uiState.value = HexViewerUiState.Error(opened.error)
                            return@launch
                        }
                    }
                }
                val pages = if (isEmptyFile) 0 else pageCountFor(effectiveBytes)
                _uiState.value = HexViewerUiState.Ready(
                    title = title,
                    totalBytes = effectiveBytes,
                    pageCount = pages,
                    isEmpty = isEmptyFile,
                    revision = dataRevision
                )
                if (!isEmptyFile && pages > 0) {
                    ensurePages(0)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val fwError = when (e) {
                    is SecurityException -> FwError.UriExpired
                    is java.io.FileNotFoundException -> FwError.NotFound(e.message ?: "File not found")
                    else -> FwError.Io(e.message ?: "Failed to read file")
                }
                _uiState.value = HexViewerUiState.Error(fwError)
            }
        }
    }

    private fun pageCountFor(totalBytes: Long): Int {
        if (totalBytes <= 0L) return 1
        return ((totalBytes + Limits.HEX_PAGE_BYTES - 1L) / Limits.HEX_PAGE_BYTES)
            .coerceAtMost(Int.MAX_VALUE.toLong())
            .toInt()
    }

    companion object {
        fun provideFactory(
            uri: Uri,
            fileRepository: FileRepository,
            dispatchers: DispatcherProvider,
            limits: Limits
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                require(modelClass.isAssignableFrom(HexViewerViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return HexViewerViewModel(uri, fileRepository, dispatchers, limits) as T
            }
        }
    }
}
