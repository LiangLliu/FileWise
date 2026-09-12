package com.lianglliu.filewise.core.data.file

import android.net.Uri
import com.lianglliu.filewise.core.common.DefaultDispatcherProvider
import com.lianglliu.filewise.core.common.DispatcherProvider
import com.lianglliu.filewise.core.common.FwError
import com.lianglliu.filewise.core.common.FwResult
import com.lianglliu.filewise.core.domain.filetype.FileTypeResolver
import com.lianglliu.filewise.core.domain.security.FileSecurityScanner
import com.lianglliu.filewise.core.domain.security.SecurityScanResult
import com.lianglliu.filewise.core.model.FileDescriptor
import com.lianglliu.filewise.core.model.ViewerType
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

interface FileRepository {
    suspend fun getDescriptor(uri: Uri): FileDescriptor
    suspend fun resolveViewerType(uri: Uri): ViewerType
    suspend fun scanSecurity(uri: Uri): SecurityScanResult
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

    override suspend fun getDescriptor(uri: Uri): FileDescriptor = withContext(dispatchers.io) {
        dataSource.getFileDescriptor(uri)
    }

    override suspend fun scanSecurity(uri: Uri): SecurityScanResult = withContext(dispatchers.io) {
        val descriptor = dataSource.getFileDescriptor(uri)
        val header = dataSource.readHeaderBytes(uri, 4096)
        val sampleText = if (header != null && header.isNotEmpty()) {
            runCatching { String(header, StandardCharsets.UTF_8) }.getOrNull()
        } else null
        securityScanner.scan(
            headerBytes = header,
            textSample = sampleText,
            fileName = descriptor.displayName
        )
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

    override suspend fun openStream(uri: Uri): FwResult<InputStream> = withContext(dispatchers.io) {
        try {
            val stream = dataSource.openInputStream(uri)
            if (stream != null) {
                FwResult.Success(stream)
            } else {
                FwResult.Failure(FwError.NotFound("Cannot open stream for $uri"))
            }
        } catch (e: SecurityException) {
            // SAF 临时授权失效（进程死亡后恢复）
            FwResult.Failure(FwError.UriExpired)
        } catch (t: Throwable) {
            FwResult.Failure(FwError.Io(t.message))
        }
    }

    override suspend fun readHeader(uri: Uri, maxBytes: Int): FwResult<ByteArray> = withContext(dispatchers.io) {
        try {
            val header = dataSource.readHeaderBytes(uri, maxBytes)
            if (header != null) FwResult.Success(header)
            else FwResult.Failure(FwError.NotFound("Cannot read header of $uri"))
        } catch (e: SecurityException) {
            FwResult.Failure(FwError.UriExpired)
        } catch (t: Throwable) {
            FwResult.Failure(FwError.Io(t.message))
        }
    }

    override suspend fun readFullText(
        uri: Uri,
        maxBytes: Long,
        charset: Charset
    ): FwResult<String> = withContext(dispatchers.io) {
        try {
            // 第一道闸：先查尺寸，未通过绝不打开流读取（威胁模型 T1）
            val sizeBytes = dataSource.getFileDescriptor(uri).sizeBytes
            if (sizeBytes > maxBytes) {
                return@withContext FwResult.Failure(FwError.TooLarge(sizeBytes, maxBytes))
            }

            // 第二道闸：有界读取（防 provider 谎报尺寸 / 尺寸未知）
            val stream = dataSource.openInputStream(uri)
                ?: return@withContext FwResult.Failure(FwError.NotFound())
            stream.use { s ->
                val bytes = readBounded(s, maxBytes)
                if (bytes.size > maxBytes) {
                    FwResult.Failure(FwError.TooLarge(bytes.size.toLong(), maxBytes))
                } else {
                    val descriptor = dataSource.getFileDescriptor(uri)
                    val textSample = String(bytes.take(minOf(bytes.size, 8192)).toByteArray(), charset)
                    val scanResult = securityScanner.scan(
                        headerBytes = bytes.take(minOf(bytes.size, 4096)).toByteArray(),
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
        } catch (e: SecurityException) {
            FwResult.Failure(FwError.UriExpired)
        } catch (e: java.io.FileNotFoundException) {
            FwResult.Failure(FwError.NotFound())
        } catch (t: Throwable) {
            FwResult.Failure(FwError.Io(t.message))
        }
    }

    private fun readBounded(stream: InputStream, maxBytes: Long): ByteArray {
        val out = java.io.ByteArrayOutputStream(minOf(maxBytes, 1024L * 1024L).toInt())
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val toRead = minOf(buffer.size.toLong(), maxBytes - total + 1).toInt()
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
        try {
            val bytes = content.toByteArray(charset)
            val outputStream = dataSource.openOutputStream(uri)
                ?: return@withContext FwResult.Failure(FwError.PermissionDenied("Cannot open output stream for writing to $uri"))
            outputStream.use { out ->
                out.write(bytes)
                out.flush()
            }
            FwResult.Success(Unit)
        } catch (e: SecurityException) {
            FwResult.Failure(FwError.UriExpired)
        } catch (t: Throwable) {
            FwResult.Failure(FwError.Io(t.message))
        }
    }
}
