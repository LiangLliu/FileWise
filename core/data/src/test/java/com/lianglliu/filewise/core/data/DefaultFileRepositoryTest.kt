package com.lianglliu.filewise.core.data

import android.net.Uri
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.data.file.DefaultFileRepository
import com.lianglliu.filewise.core.data.file.FileDataSource
import com.lianglliu.filewise.core.domain.filetype.FileTypeResolver
import com.lianglliu.filewise.core.model.FileDescriptor
import com.lianglliu.filewise.core.model.ViewerType
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.charset.Charset

class FakeFileDataSource : FileDataSource {
    var descriptor = FileDescriptor("content://dummy", "sample.json", 100, "application/json")
    var fileBytes: ByteArray = ByteArray(0)
    var streamOpenCount: Int = 0
    var securityOnOpen: Boolean = false

    override fun getFileDescriptor(uri: Uri): FileDescriptor = descriptor
    override fun openInputStream(uri: Uri): InputStream? {
        streamOpenCount++
        if (securityOnOpen) throw SecurityException("grant revoked")
        return ByteArrayInputStream(fileBytes)
    }
    override fun openOutputStream(uri: Uri): java.io.OutputStream? = java.io.ByteArrayOutputStream()
    override fun readHeaderBytes(uri: Uri, maxBytes: Int): ByteArray? {
        val limit = minOf(fileBytes.size, maxBytes)
        return fileBytes.copyOf(limit)
    }
}

class DefaultFileRepositoryTest {

    private fun dispatchers(scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) = object : DispatcherProvider {
        override val default = StandardTestDispatcher(scheduler)
        override val io = StandardTestDispatcher(scheduler)
        override val main = StandardTestDispatcher(scheduler)
    }

    @Test
    fun readFullText_success() = runTest {
        val fakeSource = FakeFileDataSource().apply {
            fileBytes = "{\"status\":\"ok\"}".toByteArray()
        }
        val repository = DefaultFileRepository(fakeSource, FileTypeResolver(), dispatchers(testScheduler))
        val result = repository.readFullText(mock(Uri::class.java), 1024)

        assertTrue(result is FwResult.Success)
        assertEquals("{\"status\":\"ok\"}", (result as FwResult.Success).data)
    }

    @Test
    fun readFullText_tooLarge_failsWithoutOpeningStream() {
        runTest {
            val fakeSource = FakeFileDataSource().apply {
                descriptor = FileDescriptor("content://dummy", "huge.log", 500_000_000L, "text/plain")
            }
            val repository = DefaultFileRepository(fakeSource, FileTypeResolver(), dispatchers(testScheduler))
            val result = repository.readFullText(mock(Uri::class.java), 16L * 1024 * 1024)

            // T1 防御：尺寸预检未通过时绝不打开流
            assertEquals(0, fakeSource.streamOpenCount)
            assertTrue(result.errorOrNull() is FwError.TooLarge)
        }
    }

    @Test
    fun readFullText_lyingProvider_boundedByMaxBytes() = runTest {
        val fakeSource = FakeFileDataSource().apply {
            // 谎报小尺寸，实际字节远超 maxBytes
            descriptor = FileDescriptor("content://dummy", "liar.bin", 10L, "application/octet-stream")
            fileBytes = ByteArray(100_000)
        }
        val repository = DefaultFileRepository(fakeSource, FileTypeResolver(), dispatchers(testScheduler))
        val result = repository.readFullText(mock(Uri::class.java), 1024L)

        assertTrue(result.errorOrNull() is FwError.TooLarge)
    }

    @Test
    fun readFullText_securityException_mapsToUriExpired() = runTest {
        val fakeSource = FakeFileDataSource().apply {
            fileBytes = "x".toByteArray()
            securityOnOpen = true
        }
        val repository = DefaultFileRepository(fakeSource, FileTypeResolver(), dispatchers(testScheduler))
        val result = repository.readFullText(mock(Uri::class.java), 1024)

        assertTrue(result.errorOrNull() is FwError.UriExpired)
    }

    @Test
    fun readFullText_decodesWithProvidedCharset() = runTest {
        val charset = Charset.forName("GB18030")
        val fakeSource = FakeFileDataSource().apply {
            fileBytes = "你好世界".toByteArray(charset)
        }
        val repository = DefaultFileRepository(fakeSource, FileTypeResolver(), dispatchers(testScheduler))
        val result = repository.readFullText(mock(Uri::class.java), 1024, charset)

        assertEquals("你好世界", (result as FwResult.Success).data)
    }

    @Test
    fun readHeader_returnsPrefix() = runTest {
        val fakeSource = FakeFileDataSource().apply {
            fileBytes = ByteArray(2048) { it.toByte() }
        }
        val repository = DefaultFileRepository(fakeSource, FileTypeResolver(), dispatchers(testScheduler))
        val result = repository.readHeader(mock(Uri::class.java), 512)

        assertEquals(512, (result as FwResult.Success).data.size)
    }

    @Test
    fun resolveViewerType_identifiesJson() = runTest {
        val fakeSource = FakeFileDataSource().apply {
            descriptor = FileDescriptor("content://dummy", "config.json", 50, "application/json")
            fileBytes = "{\"version\": 1}".toByteArray()
        }
        val repository = DefaultFileRepository(fakeSource, FileTypeResolver(), dispatchers(testScheduler))
        val type = repository.resolveViewerType(mock(Uri::class.java))

        assertEquals(ViewerType.JSON, type)
    }

    @Test
    fun scanSecurity_detectsDisguisedElfExecutable() = runTest {
        val fakeSource = FakeFileDataSource().apply {
            descriptor = FileDescriptor("content://dummy", "innocent.txt", 100, "text/plain")
            fileBytes = byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 0x02, 0x01, 0x01, 0x00)
        }
        val repository = DefaultFileRepository(fakeSource, FileTypeResolver(), dispatchers = dispatchers(testScheduler))
        val scan = repository.scanSecurity(mock(Uri::class.java))

        assertTrue(scan is com.lianglliu.filewise.core.domain.security.SecurityScanResult.ThreatDetected)
    }

    @Test
    fun readFullText_blocksMaliciousEicarPayload() = runTest {
        val fakeSource = FakeFileDataSource().apply {
            descriptor = FileDescriptor("content://dummy", "virus_test.txt", 100, "text/plain")
            fileBytes = "X5O!P%@AP[4\\PZX54(P^)7CC)7}\$EICAR-STANDARD-ANTIVIRUS-TEST-FILE!\$H+H*".toByteArray()
        }
        val repository = DefaultFileRepository(fakeSource, FileTypeResolver(), dispatchers = dispatchers(testScheduler))
        val result = repository.readFullText(mock(Uri::class.java), 1024)

        assertTrue(result is FwResult.Failure)
        val error = (result as FwResult.Failure).error
        assertTrue(error is FwError.SecurityThreat)
        assertEquals("EICAR-Standard-AV-Test", (error as FwError.SecurityThreat).threatName)
    }

    @Test
    fun inspectUri_returnsDescriptorTypeAndSecurityInSinglePass() = runTest {
        val fakeSource = FakeFileDataSource().apply {
            descriptor = FileDescriptor("content://dummy", "data.json", 42, "application/json")
            fileBytes = """{"ok":true}""".toByteArray()
        }
        val repository = DefaultFileRepository(fakeSource, FileTypeResolver(), dispatchers = dispatchers(testScheduler))
        val inspection = repository.inspectUri(mock(Uri::class.java))
        assertTrue(inspection is FwResult.Success)
        val info = (inspection as FwResult.Success).data
        assertEquals("data.json", info.descriptor.displayName)
        assertEquals(ViewerType.JSON, info.viewerType)
        assertEquals(com.lianglliu.filewise.core.domain.security.SecurityScanResult.Safe, info.securityResult)
    }

    @Test
    fun readFullText_longMaxValueCap_doesNotOverflowToNegative() = runTest {
        val fakeSource = FakeFileDataSource().apply {
            descriptor = FileDescriptor("content://dummy", "ok.txt", 5, "text/plain")
            fileBytes = "hello".toByteArray()
        }
        val repository = DefaultFileRepository(fakeSource, FileTypeResolver(), dispatchers = dispatchers(testScheduler))
        val result = repository.readFullText(mock(Uri::class.java), Long.MAX_VALUE)
        assertTrue(result is FwResult.Success)
        assertEquals("hello", (result as FwResult.Success).data)
    }

    @Test
    fun repository_propagatesCancellationExceptionWithoutSwallowing() = runTest {
        val cancellingSource = object : FileDataSource {
            override fun getFileDescriptor(uri: Uri) = throw kotlinx.coroutines.CancellationException("cancelled")
            override fun openInputStream(uri: Uri) = throw kotlinx.coroutines.CancellationException("cancelled")
            override fun openOutputStream(uri: Uri) = throw kotlinx.coroutines.CancellationException("cancelled")
            override fun readHeaderBytes(uri: Uri, maxBytes: Int) = throw kotlinx.coroutines.CancellationException("cancelled")
        }
        val repository = DefaultFileRepository(cancellingSource, FileTypeResolver(), dispatchers = dispatchers(testScheduler))
        var caught = false
        try {
            repository.readHeader(mock(Uri::class.java), 128)
        } catch (_: kotlinx.coroutines.CancellationException) {
            caught = true
        }
        assertTrue("CancellationException must never be swallowed into FwResult.Failure", caught)
    }

    @Test
    fun readFullText_mapsOutOfMemoryErrorToFwErrorOom() = runTest {
        val oomSource = object : FileDataSource {
            override fun getFileDescriptor(uri: Uri) = FileDescriptor("content://dummy", "a.txt", 10, "text/plain")
            override fun openInputStream(uri: Uri): InputStream? = throw OutOfMemoryError("simulated OOM")
            override fun openOutputStream(uri: Uri) = null
            override fun readHeaderBytes(uri: Uri, maxBytes: Int) = ByteArray(0)
        }
        val repository = DefaultFileRepository(oomSource, FileTypeResolver(), dispatchers = dispatchers(testScheduler))
        val result = repository.readFullText(mock(Uri::class.java), 1024)
        assertEquals(FwError.OutOfMemory, result.errorOrNull())
    }
}
