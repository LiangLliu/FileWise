package com.lianglliu.filewise.feature.viewer.hex

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.common.FwError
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
import kotlinx.coroutines.launch

sealed interface HexViewerUiState {
    data object Loading : HexViewerUiState
    data class Ready(
        val title: String,
        val totalBytes: Long,
        val pageCount: Int,
        /** 数据版本：内容重载后自增，驱动分页缓存失效。 */
        val revision: Int = 0
    ) : HexViewerUiState
    data class Error(val error: FwError) : HexViewerUiState
}

/**
 * 十六进制查看器：[Limits.HEX_PAGE_BYTES] 每页、LRU [Limits.HEX_PAGE_CACHE] 页缓存、
 * 在途去重 + 视口邻近预取，与流式文本查看器同一套分页策略。
 */
class HexViewerViewModel(
    private val uri: Uri,
    private val fileRepository: FileRepository,
    private val dispatchers: DispatcherProvider,
    private val limits: Limits = Limits.DEFAULT
) : ViewModel() {

    private val _uiState = MutableStateFlow<HexViewerUiState>(HexViewerUiState.Loading)
    val uiState: StateFlow<HexViewerUiState> = _uiState.asStateFlow()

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
        for (p in (centerPage - 1)..(centerPage + 2)) {
            if (p < 0 || p >= pageCount) continue
            viewModelScope.launch { runCatching { pageDump(p) } }
        }
    }

    private val pageCount: Int
        get() {
            val ready = _uiState.value as? HexViewerUiState.Ready ?: return 1
            return ready.pageCount
        }

    suspend fun pageDump(page: Int): List<HexLine> {
        synchronized(pageLock) { pageCache[page] }?.let { return it }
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
                return emptyList() // 单页 IO 失败渲染空页，滚动可重试
            }
            synchronized(pageLock) { pageCache[page] = lines }
            lines
        } finally {
            synchronized(pageLock) { inFlightPages.remove(page) }
        }
    }

    private suspend fun loadPageFromDisk(page: Int): List<HexLine> {
        val offset = page.toLong() * Limits.HEX_PAGE_BYTES
        val bytes = byteReader.readWindow(
            openStream = { fileRepository.openStream(uri).getOrNull() },
            offset = offset,
            maxBytes = Limits.HEX_PAGE_BYTES.toLong()
        ) ?: return emptyList()
        return dumper.dump(bytes, startOffset = offset)
    }

    private fun load() {
        viewModelScope.launch {
            try {
                val descriptor = fileRepository.getDescriptor(uri)
                title = descriptor.displayName
                _uiState.value = HexViewerUiState.Ready(
                    title = title,
                    totalBytes = descriptor.sizeBytes,
                    pageCount = pageCountFor(descriptor.sizeBytes),
                    revision = dataRevision
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                val fwError = when (e) {
                    is SecurityException -> FwError.PermissionDenied(e.message ?: "Permission denied")
                    is java.io.FileNotFoundException -> FwError.NotFound(e.message ?: "File not found")
                    else -> FwError.Io(e.message ?: "Failed to read file")
                }
                _uiState.value = HexViewerUiState.Error(fwError)
            }
        }
    }

    private fun pageCountFor(totalBytes: Long): Int =
        if (totalBytes <= 0) 1 else ((totalBytes + Limits.HEX_PAGE_BYTES - 1) / Limits.HEX_PAGE_BYTES).toInt()

    companion object {
        fun provideFactory(
            uri: Uri,
            fileRepository: FileRepository,
            dispatchers: DispatcherProvider,
            limits: Limits
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return HexViewerViewModel(uri, fileRepository, dispatchers, limits) as T
            }
        }
    }
}
