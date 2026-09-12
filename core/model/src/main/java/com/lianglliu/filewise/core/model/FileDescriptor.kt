package com.lianglliu.filewise.core.model

data class FileDescriptor(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String?,
    val isWritable: Boolean = false,
    val lastModified: Long = 0L
)
