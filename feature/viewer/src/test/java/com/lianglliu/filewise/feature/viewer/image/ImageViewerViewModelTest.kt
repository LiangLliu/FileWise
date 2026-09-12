package com.lianglliu.filewise.feature.viewer.image

import android.net.TestUri
import android.net.Uri
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.data.file.FileRepository
import com.lianglliu.filewise.core.model.FileDescriptor
import com.lianglliu.filewise.core.model.Limits
import com.lianglliu.filewise.core.model.ViewerType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.charset.Charset

@OptIn(ExperimentalCoroutinesApi::class)
class ImageViewerViewModelTest {

    private val mainDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun testDispatchers(scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) =
        object : DispatcherProvider {
            private val unconfined = UnconfinedTestDispatcher(scheduler)
            override val default = unconfined
            override val io = unconfined
            override val main = unconfined
        }

    private class FakeImageRepository(
        private val streamResult: FwResult<InputStream>
    ) : FileRepository {
        override suspend fun getDescriptor(uri: Uri): FileDescriptor =
            FileDescriptor(uri.toString(), "photo.png", 1024, "image/png")

        override suspend fun resolveViewerType(uri: Uri): ViewerType = ViewerType.IMAGE
        override suspend fun scanSecurity(uri: Uri): com.lianglliu.filewise.core.domain.security.SecurityScanResult =
            com.lianglliu.filewise.core.domain.security.SecurityScanResult.Safe
        override suspend fun openStream(uri: Uri): FwResult<InputStream> = streamResult

        override suspend fun readHeader(uri: Uri, maxBytes: Int): FwResult<ByteArray> =
            FwResult.Success(ByteArray(0))

        override suspend fun readFullText(uri: Uri, maxBytes: Long, charset: Charset): FwResult<String> =
            FwResult.Success("")

        override suspend fun saveText(uri: Uri, content: String, charset: Charset): FwResult<Unit> =
            FwResult.Success(Unit)
    }

    @Test
    fun load_streamFailure_setsErrorState() = runTest {
        val repo = FakeImageRepository(FwResult.Failure(FwError.NotFound("File deleted")))
        val uri = TestUri("content://dummy/photo.png")

        val vm = ImageViewerViewModel(
            uri = uri,
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT
        )

        advanceUntilIdle()
        val state = vm.uiState.value
        assertTrue(state is ImageViewerUiState.Error)
        val errorState = state as ImageViewerUiState.Error
        assertEquals(FwError.NotFound("File deleted"), errorState.error)
    }

    @Test
    fun load_corruptImage_setsErrorState() = runTest {
        // 传递非图片空字节流，BitmapLoader 会因尺寸无法识别返回 null，ViewModel 归类为 Unknown 或 Io 错误
        val repo = FakeImageRepository(FwResult.Success(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4))))
        val uri = TestUri("content://dummy/corrupt.png")

        val vm = ImageViewerViewModel(
            uri = uri,
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT
        )

        advanceUntilIdle()
        val state = vm.uiState.value
        assertTrue(state is ImageViewerUiState.Error)
    }
}
