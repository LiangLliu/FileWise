package com.lianglliu.filewise.feature.viewer.image

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.data.file.FileRepository
import com.lianglliu.filewise.core.model.Limits
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ImageViewerUiState {
    data object Loading : ImageViewerUiState
    data class Ready(val title: String, val bitmap: Bitmap) : ImageViewerUiState
    data class Error(val error: FwError) : ImageViewerUiState
}

class ImageViewerViewModel(
    private val uri: Uri,
    private val fileRepository: FileRepository,
    private val dispatchers: DispatcherProvider,
    private val limits: Limits = Limits.DEFAULT
) : ViewModel() {

    private val _uiState = MutableStateFlow<ImageViewerUiState>(ImageViewerUiState.Loading)
    val uiState: StateFlow<ImageViewerUiState> = _uiState.asStateFlow()

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            val descriptor = runCatching { fileRepository.getDescriptor(uri) }.getOrNull()
            val title = descriptor?.displayName ?: uri.lastPathSegment ?: ""
            var decodeError: FwError? = null
            val bitmap = withContext(dispatchers.io) {
                try {
                    BitmapLoader.load(
                        openStream = {
                            when (val res = fileRepository.openStream(uri)) {
                                is FwResult.Success -> res.data
                                is FwResult.Failure -> {
                                    decodeError = res.error
                                    null
                                }
                            }
                        },
                        maxRejectPixels = Limits.IMAGE_MAX_PIXELS_REJECT,
                        maxDecodePixels = limits.imageMaxPixelsDecoded
                    )
                } catch (e: BitmapLoader.ImageTooLargeException) {
                    decodeError = FwError.ImageTooLarge(e.width, e.height, e.maxRejectPixels)
                    null
                } catch (_: Throwable) {
                    if (decodeError == null) {
                        decodeError = FwError.Io("image decode failed")
                    }
                    null
                }
            }
            _uiState.value = when {
                decodeError != null -> ImageViewerUiState.Error(decodeError)
                bitmap != null -> ImageViewerUiState.Ready(title, bitmap)
                else -> ImageViewerUiState.Error(FwError.Unknown())
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        val current = _uiState.value
        if (current is ImageViewerUiState.Ready && !current.bitmap.isRecycled) {
            current.bitmap.recycle()
        }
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
                return ImageViewerViewModel(uri, fileRepository, dispatchers, limits) as T
            }
        }
    }
}
