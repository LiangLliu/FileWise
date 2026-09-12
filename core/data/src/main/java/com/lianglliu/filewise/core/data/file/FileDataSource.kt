package com.lianglliu.filewise.core.data.file

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import com.lianglliu.filewise.core.model.FileDescriptor
import java.io.InputStream
import java.io.OutputStream

interface FileDataSource {
    fun getFileDescriptor(uri: Uri): FileDescriptor
    fun openInputStream(uri: Uri): InputStream?
    fun openOutputStream(uri: Uri): OutputStream?
    fun readHeaderBytes(uri: Uri, maxBytes: Int = 512): ByteArray?
}

class ContentResolverFileDataSource(
    private val contentResolver: ContentResolver
) : FileDataSource {

    override fun getFileDescriptor(uri: Uri): FileDescriptor {
        var displayName = uri.lastPathSegment ?: "unknown_file"
        var sizeBytes = -1L
        val mimeType = contentResolver.getType(uri)

        try {
            contentResolver.query(uri, null, null, null, null)?.use { cursor: Cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                        displayName = cursor.getString(nameIndex)
                    }
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        sizeBytes = cursor.getLong(sizeIndex)
                    }
                }
            }
        } catch (_: Throwable) {}

        if (sizeBytes < 0) {
            try {
                contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    sizeBytes = afd.length
                }
            } catch (_: Throwable) {}
        }

        return FileDescriptor(
            uriString = uri.toString(),
            displayName = displayName,
            sizeBytes = maxOf(sizeBytes, 0L),
            mimeType = mimeType
        )
    }

    // SecurityException 必须上抛：SAF 临时授权失效要由 Repository 映射为 FwError.UriExpired，
    // 在此吞掉会让授权过期降级成误导性的“文件不存在”。
    override fun openInputStream(uri: Uri): InputStream? {
        return try { contentResolver.openInputStream(uri) } catch (e: SecurityException) { throw e } catch (_: Throwable) { null }
    }

    override fun openOutputStream(uri: Uri): OutputStream? {
        return try { contentResolver.openOutputStream(uri, "wt") } catch (e: SecurityException) { throw e } catch (_: Throwable) { null }
    }

    override fun readHeaderBytes(uri: Uri, maxBytes: Int): ByteArray? {
        return try {
            contentResolver.openInputStream(uri)?.use { stream ->
                val buffer = ByteArray(maxBytes)
                val read = stream.read(buffer)
                if (read <= 0) ByteArray(0) else buffer.copyOf(read)
            }
        } catch (e: SecurityException) { throw e } catch (_: Throwable) { null }
    }
}
