package com.lianglliu.filewise.core.designsystem

/**
 * 双向文本隔离（docs/04 §3.2）：用户内容（文件名等）可能含 RTL 字符，
 * 用 LRI...PDI 隔离后不会破坏整体 LTR 布局。LTR 场景下不可见、无副作用。
 */
fun String.bidiIsolate(): String = "\u2066$this\u2069"
