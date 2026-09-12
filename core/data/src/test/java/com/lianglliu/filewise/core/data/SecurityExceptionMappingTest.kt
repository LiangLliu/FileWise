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
}
