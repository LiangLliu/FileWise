package com.lianglliu.filewise.feature.recent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lianglliu.filewise.core.data.recent.RecentFilesRepository
import com.lianglliu.filewise.core.model.RecentFileItem
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RecentViewModel(
    private val recentFilesRepository: RecentFilesRepository
) : ViewModel() {

    val recentFiles: StateFlow<List<RecentFileItem>> = recentFilesRepository.recentFiles
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    fun removeRecent(uriString: String) {
        viewModelScope.launch {
            recentFilesRepository.removeRecent(uriString)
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
                    return RecentViewModel(recentFilesRepository) as T
                }
            }
    }
}
