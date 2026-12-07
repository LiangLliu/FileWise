package com.lianglliu.filewise.core.designsystem

/**
 * 双向文本隔离（docs/engineering/build-and-quality.md & docs/engineering/i18n-and-a11y.md）：用户内容（文件名、JSON 键值等）可能含 RTL 字符，
 * 使用 Unicode FSI (U+2068) ... PDI (U+2069) 根据内容首强字符独立隔离方向，
 * 既保护整体布局不被破坏，又不扭曲原生 RTL 文件名显示。
 */
fun String.bidiIsolate(): String = "\u2068$this\u2069"
