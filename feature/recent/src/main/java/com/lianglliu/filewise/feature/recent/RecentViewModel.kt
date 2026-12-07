package com.lianglliu.filewise.feature.recent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lianglliu.filewise.core.data.recent.RecentFilesRepository
import com.lianglliu.filewise.core.model.RecentFileItem
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RecentViewModel(
    private val recentFilesRepository: RecentFilesRepository
) : ViewModel() {

    /** 首次 DataStore 发射前为 null，避免冷启动时短暂闪烁“暂无最近文件”。 */
    val recentFilesState: StateFlow<List<RecentFileItem>?> = recentFilesRepository.recentFiles
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = null
        )

    val recentFiles: StateFlow<List<RecentFileItem>> = recentFilesState
        .map { it.orEmpty() }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    val isLoading: StateFlow<Boolean> = recentFilesState
        .map { it == null }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = true
        )

    fun removeRecent(uriString: String) = viewModelScope.launch {
        recentFilesRepository.removeRecent(uriString)
    }

    /** 撤销移除最近文件（配合 Snackbar Undo，按原时间戳恢复排序）。 */
    fun restoreRecent(item: RecentFileItem) {
        viewModelScope.launch {
            recentFilesRepository.restoreRecent(item)
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            recentFilesRepository.clearAll()
        }
    }

    companion object {
        fun provideFactory(recentFilesRepository: RecentFilesRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(RecentViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return RecentViewModel(recentFilesRepository) as T
                }
            }
    }
}
