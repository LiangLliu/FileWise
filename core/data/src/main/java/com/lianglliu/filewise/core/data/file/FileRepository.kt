package com.lianglliu.filewise.core.data.file

import android.net.Uri
import com.lianglliu.filewise.core.common.DefaultDispatcherProvider
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.domain.charset.HeuristicCharsetDetector
import com.lianglliu.filewise.core.domain.filetype.FileTypeResolver
import com.lianglliu.filewise.core.domain.security.FileSecurityScanner
import com.lianglliu.filewise.core.domain.security.SecurityScanResult
import com.lianglliu.filewise.core.model.FileDescriptor
import com.lianglliu.filewise.core.model.ViewerType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

data class UriInspection(
    val descriptor: FileDescriptor,
    val viewerType: ViewerType,
    val securityResult: SecurityScanResult
)

interface FileRepository {
    suspend fun getDescriptor(uri: Uri): FileDescriptor
    suspend fun resolveViewerType(uri: Uri): ViewerType
    suspend fun scanSecurity(uri: Uri): SecurityScanResult
    /** 单次 IPC 联合预检：一次读取描述符与 8KB 头部，同时完成安全扫描与类型判定。 */
    suspend fun inspectUri(uri: Uri): FwResult<UriInspection> = try {
        val descriptor = getDescriptor(uri)
        val security = scanSecurity(uri)
        val type = resolveViewerType(uri)
        FwResult.Success(UriInspection(descriptor, type, security))
    } catch (e: CancellationException) {
        throw e
    } catch (e: InternalSandboxAccessException) {
        FwResult.Failure(FwError.PermissionDenied(e.message))
    } catch (_: SecurityException) {
        FwResult.Failure(FwError.UriExpired)
    } catch (_: FileNotFoundException) {
        FwResult.Failure(FwError.NotFound())
    } catch (t: Throwable) {
        FwResult.Failure(FwError.Io(t.message))
    }
    suspend fun openStream(uri: Uri): FwResult<InputStream>
    /** 读取文件头部字节，用于字符集探测等；不消耗完整流。 */
    suspend fun readHeader(uri: Uri, maxBytes: Int): FwResult<ByteArray>
    /**
     * 全量读取文本。先查 [FileDescriptor.sizeBytes] 预检（T1 防御：绝不先读大文件再判断），
     * 再做带字节上限的有界读取兜底流式 provider 谎报尺寸的情况。
     */
    suspend fun readFullText(
        uri: Uri,
        maxBytes: Long,
        charset: Charset = StandardCharsets.UTF_8
    ): FwResult<String>
    suspend fun saveText(
        uri: Uri,
        content: String,
        charset: Charset = StandardCharsets.UTF_8
    ): FwResult<Unit>
}

class DefaultFileRepository(
    private val dataSource: FileDataSource,
    private val fileTypeResolver: FileTypeResolver = FileTypeResolver(),
    private val dispatchers: DispatcherProvider = DefaultDispatcherProvider(),
    private val securityScanner: FileSecurityScanner = FileSecurityScanner()
) : FileRepository {

    private val writeLocks = ConcurrentHashMap<String, Mutex>()

    override suspend fun getDescriptor(uri: Uri): FileDescriptor = withContext(dispatchers.io) {
        dataSource.getFileDescriptor(uri)
    }

    override suspend fun scanSecurity(uri: Uri): SecurityScanResult = withContext(dispatchers.io) {
        try {
            val descriptor = dataSource.getFileDescriptor(uri)
            val header = dataSource.readHeaderBytes(uri, SECURITY_SCAN_HEADER_BYTES)
            val sampleText = if (header != null && header.isNotEmpty()) {
                val detected = HeuristicCharsetDetector().detect(header)
                runCatching { String(header, detected) }.getOrNull()
            } else null
            securityScanner.scan(
                headerBytes = header,
                textSample = sampleText,
                fileName = descriptor.displayName
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            throw e
        } catch (_: Throwable) {
            SecurityScanResult.Safe
        }
    }

    override suspend fun resolveViewerType(uri: Uri): ViewerType = withContext(dispatchers.io) {
        val descriptor = dataSource.getFileDescriptor(uri)
        val header = dataSource.readHeaderBytes(uri, 512)
        fileTypeResolver.resolve(
            mimeType = descriptor.mimeType,
            fileName = descriptor.displayName,
            headerBytes = header
        )
    }

    override suspend fun inspectUri(uri: Uri): FwResult<UriInspection> = withContext(dispatchers.io) {
        try {
            val descriptor = dataSource.getFileDescriptor(uri)
            val header = dataSource.readHeaderBytes(uri, SECURITY_SCAN_HEADER_BYTES)
                ?: return@withContext FwResult.Failure(FwError.NotFound("Cannot open stream for $uri"))
            val sampleText = if (header.isNotEmpty()) {
                val detected = HeuristicCharsetDetector().detect(header)
                runCatching { String(header, detected) }.getOrNull()
            } else null
            val securityResult = securityScanner.scan(
                headerBytes = header,
                textSample = sampleText,
                fileName = descriptor.displayName
            )
            val viewerType = fileTypeResolver.resolve(
                mimeType = descriptor.mimeType,
                fileName = descriptor.displayName,
                headerBytes = header
            )
            FwResult.Success(UriInspection(descriptor, viewerType, securityResult))
        } catch (e: CancellationException) {
            throw e
        } catch (e: InternalSandboxAccessException) {
            FwResult.Failure(FwError.PermissionDenied(e.message))
        } catch (_: SecurityException) {
            FwResult.Failure(FwError.UriExpired)
        } catch (_: FileNotFoundException) {
            FwResult.Failure(FwError.NotFound())
        } catch (_: OutOfMemoryError) {
            FwResult.Failure(FwError.OutOfMemory)
        } catch (t: Throwable) {
            FwResult.Failure(FwError.Io(t.message))
        }
    }

    override suspend fun openStream(uri: Uri): FwResult<InputStream> = withContext(dispatchers.io) {
        var opened: InputStream? = null
        try {
            currentCoroutineContext().ensureActive()
            val stream = dataSource.openInputStream(uri)
            opened = stream
            currentCoroutineContext().ensureActive()
            if (stream != null) {
                opened = null // 移交调用方负责关闭
                FwResult.Success(stream)
            } else {
                FwResult.Failure(FwError.NotFound("Cannot open stream for $uri"))
            }
        } catch (e: CancellationException) {
            closeQuietly(opened)
            throw e
        } catch (e: InternalSandboxAccessException) {
            closeQuietly(opened)
            FwResult.Failure(FwError.PermissionDenied(e.message))
        } catch (_: SecurityException) {
            closeQuietly(opened)
            FwResult.Failure(FwError.UriExpired)
        } catch (_: FileNotFoundException) {
            closeQuietly(opened)
            FwResult.Failure(FwError.NotFound())
        } catch (_: OutOfMemoryError) {
            closeQuietly(opened)
            FwResult.Failure(FwError.OutOfMemory)
        } catch (t: Throwable) {
            closeQuietly(opened)
            FwResult.Failure(FwError.Io(t.message))
        }
    }

    override suspend fun readHeader(uri: Uri, maxBytes: Int): FwResult<ByteArray> = withContext(dispatchers.io) {
        try {
            val header = dataSource.readHeaderBytes(uri, maxBytes)
            if (header != null) FwResult.Success(header)
            else FwResult.Failure(FwError.NotFound("Cannot read header of $uri"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: InternalSandboxAccessException) {
            FwResult.Failure(FwError.PermissionDenied(e.message))
        } catch (_: SecurityException) {
            FwResult.Failure(FwError.UriExpired)
        } catch (_: FileNotFoundException) {
            FwResult.Failure(FwError.NotFound())
        } catch (_: OutOfMemoryError) {
            FwResult.Failure(FwError.OutOfMemory)
        } catch (t: Throwable) {
            FwResult.Failure(FwError.Io(t.message))
        }
    }

    override suspend fun readFullText(
        uri: Uri,
        maxBytes: Long,
        charset: Charset
    ): FwResult<String> = withContext(dispatchers.io) {
        require(maxBytes >= 0L) { "maxBytes must be non-negative" }
        try {
            val ctx = currentCoroutineContext()
            ctx.ensureActive()
            // 第一道闸：先查尺寸，未通过绝不打开流读取（威胁模型 T1）
            val descriptor = dataSource.getFileDescriptor(uri)
            if (descriptor.sizeBytes > maxBytes) {
                return@withContext FwResult.Failure(FwError.TooLarge(descriptor.sizeBytes, maxBytes))
            }

            // 第二道闸：有界读取（防 provider 谎报尺寸 / 尺寸未知）
            val stream = dataSource.openInputStream(uri)
                ?: return@withContext FwResult.Failure(FwError.NotFound())
            stream.use { s ->
                val bytes = readBounded(s, maxBytes) { ctx.ensureActive() }
                if (bytes.size.toLong() > maxBytes) {
                    FwResult.Failure(FwError.TooLarge(bytes.size.toLong(), maxBytes))
                } else {
                    val sampleTextLen = minOf(bytes.size, SECURITY_SCAN_HEADER_BYTES)
                    val headerLen = minOf(bytes.size, 4096)
                    val textSample = String(bytes, 0, sampleTextLen, charset)
                    val scanResult = securityScanner.scan(
                        headerBytes = if (headerLen == bytes.size) bytes else bytes.copyOf(headerLen),
                        textSample = textSample,
                        fileName = descriptor.displayName
                    )
                    if (scanResult is SecurityScanResult.ThreatDetected) {
                        FwResult.Failure(scanResult.toFwError())
                    } else {
                        FwResult.Success(String(bytes, charset))
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: InternalSandboxAccessException) {
            FwResult.Failure(FwError.PermissionDenied(e.message))
        } catch (_: SecurityException) {
            FwResult.Failure(FwError.UriExpired)
        } catch (_: FileNotFoundException) {
            FwResult.Failure(FwError.NotFound())
        } catch (_: OutOfMemoryError) {
            FwResult.Failure(FwError.OutOfMemory)
        } catch (t: Throwable) {
            FwResult.Failure(FwError.Io(t.message))
        }
    }

    private fun readBounded(
        stream: InputStream,
        maxBytes: Long,
        checkCancelled: () -> Unit
    ): ByteArray {
        val initialCap = minOf(maxBytes, 1024L * 1024L).toInt().coerceAtLeast(0)
        val out = ByteArrayOutputStream(initialCap)
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            checkCancelled()
            val remainingPlusOne = if (maxBytes == Long.MAX_VALUE) {
                buffer.size.toLong()
            } else {
                (maxBytes - total).coerceAtMost(buffer.size.toLong() - 1) + 1L
            }
            val toRead = minOf(buffer.size.toLong(), remainingPlusOne).toInt().coerceAtLeast(1)
            val read = stream.read(buffer, 0, toRead)
            if (read == -1) break
            out.write(buffer, 0, read)
            total += read
            if (total > maxBytes) break
        }
        return out.toByteArray()
    }

    override suspend fun saveText(
        uri: Uri,
        content: String,
        charset: Charset
    ): FwResult<Unit> = withContext(dispatchers.io) {
        val lock = writeLocks.computeIfAbsent(uri.toString()) { Mutex() }
        lock.withLock {
            try {
                currentCoroutineContext().ensureActive()
                val bytes = content.toByteArray(charset)
                val outputStream = dataSource.openOutputStream(uri)
                    ?: return@withLock FwResult.Failure(
                        FwError.PermissionDenied("Cannot open output stream for writing to $uri")
                    )
                outputStream.use { out ->
                    out.write(bytes)
                    out.flush()
                }
                FwResult.Success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: InternalSandboxAccessException) {
                FwResult.Failure(FwError.PermissionDenied(e.message))
            } catch (_: SecurityException) {
                FwResult.Failure(FwError.PermissionDenied("Write permission denied for $uri"))
            } catch (_: FileNotFoundException) {
                FwResult.Failure(FwError.NotFound())
            } catch (_: OutOfMemoryError) {
                FwResult.Failure(FwError.OutOfMemory)
            } catch (t: Throwable) {
                FwResult.Failure(FwError.Io(t.message))
            }
        }
    }

    private fun closeQuietly(stream: InputStream?) {
        try {
            stream?.close()
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val SECURITY_SCAN_HEADER_BYTES = 8192
    }
}
