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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ImageViewerUiState {
    data object Loading : ImageViewerUiState
    data class Ready(
        val title: String,
        val bitmap: Bitmap,
        val originalWidth: Int = bitmap.width,
        val originalHeight: Int = bitmap.height,
        val sizeBytes: Long = 0L,
        val mimeType: String? = null
    ) : ImageViewerUiState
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
            val descriptor = try {
                fileRepository.getDescriptor(uri)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            val title = descriptor?.displayName ?: uri.lastPathSegment ?: ""
            val sizeBytes = descriptor?.sizeBytes ?: 0L
            val mimeType = descriptor?.mimeType
            var decodeError: FwError? = null
            val loaded = withContext(dispatchers.io) {
                try {
                    BitmapLoader.loadWithMeta(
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
                } catch (e: CancellationException) {
                    throw e
                } catch (e: BitmapLoader.ImageTooLargeException) {
                    decodeError = FwError.ImageTooLarge(e.width, e.height, e.maxRejectPixels)
                    null
                } catch (_: OutOfMemoryError) {
                    decodeError = FwError.OutOfMemory
                    null
                } catch (t: Throwable) {
                    if (decodeError == null) {
                        decodeError = FwError.Io(t.message ?: "image decode failed")
                    }
                    null
                }
            }
            _uiState.value = when {
                decodeError != null -> ImageViewerUiState.Error(decodeError)
                loaded != null -> ImageViewerUiState.Ready(
                    title = title,
                    bitmap = loaded.bitmap,
                    originalWidth = loaded.originalWidth,
                    originalHeight = loaded.originalHeight,
                    sizeBytes = sizeBytes,
                    mimeType = mimeType
                )
                else -> ImageViewerUiState.Error(FwError.DecodeFailed("image"))
            }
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
                require(modelClass.isAssignableFrom(ImageViewerViewModel::class.java)) {
                    "Unknown ViewModel class: ${modelClass.name}"
                }
                return ImageViewerViewModel(uri, fileRepository, dispatchers, limits) as T
            }
        }
    }
}
