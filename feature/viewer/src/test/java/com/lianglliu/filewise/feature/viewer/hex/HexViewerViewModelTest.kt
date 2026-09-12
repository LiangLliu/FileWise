package com.lianglliu.filewise.feature.viewer.hex

import android.net.TestUri
import android.net.Uri
import com.lianglliu.filewise.core.common.DispatcherProvider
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
class HexViewerViewModelTest {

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

    private class FakeHexRepository(
        private val fileBytes: ByteArray = byteArrayOf(0x00, 0x01, 0x02, 0x03, 0x41, 0x42, 0x43)
    ) : FileRepository {
        override suspend fun getDescriptor(uri: Uri): FileDescriptor =
            FileDescriptor(uri.toString(), "data.bin", fileBytes.size.toLong(), "application/octet-stream")

        override suspend fun resolveViewerType(uri: Uri): ViewerType = ViewerType.HEX
        override suspend fun scanSecurity(uri: Uri): com.lianglliu.filewise.core.domain.security.SecurityScanResult =
            com.lianglliu.filewise.core.domain.security.SecurityScanResult.Safe
        override suspend fun openStream(uri: Uri): FwResult<InputStream> =
            FwResult.Success(ByteArrayInputStream(fileBytes))

        override suspend fun readHeader(uri: Uri, maxBytes: Int): FwResult<ByteArray> =
            FwResult.Success(fileBytes.take(maxBytes).toByteArray())

        override suspend fun readFullText(uri: Uri, maxBytes: Long, charset: Charset): FwResult<String> =
            FwResult.Success("")

        override suspend fun saveText(uri: Uri, content: String, charset: Charset): FwResult<Unit> =
            FwResult.Success(Unit)
    }

    @Test
    fun load_initializesReadyStateWithCorrectPages() = runTest {
        val bytes = ByteArray(8192) { it.toByte() } // 8KB -> 2 pages of 4KB
        val repo = FakeHexRepository(bytes)
        val uri = TestUri("content://dummy/data.bin")

        val vm = HexViewerViewModel(
            uri = uri,
            fileRepository = repo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT
        )

        advanceUntilIdle()
        val state = vm.uiState.value
        assertTrue(state is HexViewerUiState.Ready)
        val ready = state as HexViewerUiState.Ready
        assertEquals("data.bin", ready.title)
        assertEquals(8192L, ready.totalBytes)
        assertEquals(2, ready.pageCount)

        val page0 = vm.pageDump(0)
        assertTrue(page0.isNotEmpty())
        assertEquals(0L, page0[0].offset)
    }

    @Test
    fun load_whenRepositoryThrows_transitionsToError() = runTest {
        val failingRepo = object : FileRepository by FakeHexRepository() {
            override suspend fun getDescriptor(uri: Uri): FileDescriptor =
                throw SecurityException("Access revoked")
        }
        val uri = TestUri("content://dummy/revoked.bin")
        val vm = HexViewerViewModel(
            uri = uri,
            fileRepository = failingRepo,
            dispatchers = testDispatchers(testScheduler),
            limits = Limits.DEFAULT
        )
        advanceUntilIdle()
        val state = vm.uiState.value
        assertTrue(state is HexViewerUiState.Error)
        val errorState = state as HexViewerUiState.Error
        assertTrue(errorState.error is com.lianglliu.filewise.core.common.FwError.PermissionDenied)
    }
}
