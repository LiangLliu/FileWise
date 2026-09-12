package com.lianglliu.filewise.core.model

data class RecentFileItem(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
    val viewerType: ViewerType,
    val timestamp: Long
)
