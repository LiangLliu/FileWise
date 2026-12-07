package com.lianglliu.filewise.core.data

import android.content.ContentResolver
import android.net.Uri
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.data.file.ContentResolverFileDataSource
import com.lianglliu.filewise.core.data.file.DefaultFileRepository
import com.lianglliu.filewise.core.domain.filetype.FileTypeResolver
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.kotlin.whenever
import java.io.FileNotFoundException
import java.util.concurrent.CancellationException

/**
 * 锁定 UriExpired 生产路径：ContentResolver 抛出的 SecurityException 必须穿透
 * FileDataSource（不得被吞成 null），并由 Repository 映射为 FwError.UriExpired。
 */
class SecurityExceptionMappingTest {

    private val resolver: ContentResolver = mock(ContentResolver::class.java)
    private val uri: Uri = mock(Uri::class.java)
    private val dataSource = ContentResolverFileDataSource(resolver)

    private fun dispatchers(scheduler: kotlinx.coroutines.test.TestCoroutineScheduler) =
        object : DispatcherProvider {
            override val default = StandardTestDispatcher(scheduler)
            override val io = StandardTestDispatcher(scheduler)
            override val main = StandardTestDispatcher(scheduler)
        }

    @Test
    fun dataSource_rethrowsSecurityException() {
        whenever(resolver.openInputStream(uri)).thenThrow(SecurityException("grant revoked"))
        try {
            dataSource.openInputStream(uri)
            throw AssertionError("expected SecurityException")
        } catch (expected: SecurityException) {
            // pass
        }
    }

    @Test
    fun repository_mapsSecurityExceptionToUriExpired() = runTest {
        whenever(resolver.openInputStream(uri)).thenThrow(SecurityException("grant revoked"))
        val repository = DefaultFileRepository(dataSource, FileTypeResolver(), dispatchers(testScheduler))

        val result = repository.readFullText(uri, maxBytes = 1024)

        assertTrue(result.errorOrNull() is FwError.UriExpired)
    }

    @Test
    fun repository_mapsFileNotFoundToNotFound() = runTest {
        whenever(resolver.openInputStream(uri)).thenThrow(FileNotFoundException("gone"))
        val repository = DefaultFileRepository(dataSource, FileTypeResolver(), dispatchers(testScheduler))

        val result = repository.readFullText(uri, maxBytes = 1024)

        // FileNotFoundException 在 SecurityException 之后捕获：文件被删除 ≠ 授权过期
        assertTrue(result.errorOrNull() is FwError.NotFound)
    }

    @Test
    fun dataSource_blocksFileUriPointingIntoAppSandboxAndMapsToPermissionDenied() = runTest {
        val sandboxDir = java.io.File(System.getProperty("java.io.tmpdir"), "filewise_sandbox_test")
        val restrictedDataSource = ContentResolverFileDataSource(resolver, appDataDir = sandboxDir)
        val evilUri = mock(Uri::class.java)
        whenever(evilUri.scheme).thenReturn("file")
        whenever(evilUri.path).thenReturn(java.io.File(sandboxDir, "datastore/user_prefs.pb").path)

        val repository = DefaultFileRepository(restrictedDataSource, FileTypeResolver(), dispatchers(testScheduler))
        val result = repository.readFullText(evilUri, maxBytes = 1024)
        assertTrue("Expected PermissionDenied, got ${result.errorOrNull()}", result.errorOrNull() is FwError.PermissionDenied)
    }

    @Test
    fun dataSource_blocksProcSelfFileUri() = runTest {
        val procUri = mock(Uri::class.java)
        whenever(procUri.scheme).thenReturn("file")
        whenever(procUri.path).thenReturn("/proc/self/environ")

        val repository = DefaultFileRepository(dataSource, FileTypeResolver(), dispatchers(testScheduler))
        val result = repository.readHeader(procUri, maxBytes = 256)
        assertTrue(result.errorOrNull() is FwError.PermissionDenied)
    }

    @Test
    fun dataSource_readHeaderBytes_loopsAcrossShortReads() {
        val payload = ByteArray(100) { it.toByte() }
        val trickleStream = object : java.io.InputStream() {
            private var pos = 0
            override fun read(): Int = if (pos < payload.size) payload[pos++].toInt() and 0xFF else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pos >= payload.size) return -1
                val n = minOf(7, len, payload.size - pos)
                System.arraycopy(payload, pos, b, off, n)
                pos += n
                return n
            }
        }
        whenever(resolver.openInputStream(uri)).thenReturn(trickleStream)

        val header = dataSource.readHeaderBytes(uri, maxBytes = 64)
        org.junit.Assert.assertEquals(64, header?.size)
        org.junit.Assert.assertArrayEquals(payload.copyOf(64), header)
    }

    @Test
    fun dataSource_openOutputStream_fallsBackFromWtToRwtAndW() {
        val out = java.io.ByteArrayOutputStream()
        whenever(resolver.openOutputStream(uri, "wt")).thenThrow(IllegalArgumentException("wt unsupported"))
        whenever(resolver.openOutputStream(uri, "rwt")).thenThrow(UnsupportedOperationException("rwt unsupported"))
        whenever(resolver.openOutputStream(uri, "w")).thenReturn(out)

        val stream = dataSource.openOutputStream(uri)
        org.junit.Assert.assertSame(out, stream)
    }
}
