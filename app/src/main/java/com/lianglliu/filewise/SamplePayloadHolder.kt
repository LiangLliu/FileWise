package com.lianglliu.filewise

import java.util.concurrent.atomic.AtomicReference

/**
 * 进程内示例/剪贴板内容桥（原子单次消费）。
 *
 * Intent extra 受 Binder 事务 ~1MB 上限约束，直接携带大文本会在
 * startActivity 时抛 TransactionTooLargeException；改走进程内存单例，
 * ViewerActivity 仅在非 URI 启动时消费一次。
 */
object SamplePayloadHolder {

    data class SamplePayload(
        val title: String,
        val content: String,
        val isJson: Boolean
    )

    private val pending = AtomicReference<SamplePayload?>(null)

    fun publish(payload: SamplePayload) {
        pending.set(payload)
    }

    /** 原子读取并清空，防止并发或多次消费。 */
    fun consume(): SamplePayload? = pending.getAndSet(null)

    /** 文本是否按 JSON 打开（零整串拷贝扫描，避免把 INI `[section]` 或日志 `[2026-...]` 误判为 JSON）。 */
    fun isJsonLike(text: String): Boolean {
        val len = text.length
        var start = 0
        if (start < len && text[start] == '\uFEFF') start++
        while (start < len && text[start].isWhitespace()) start++
        var end = len - 1
        while (end >= start && text[end].isWhitespace()) end--
        if (end - start < 1) return false
        val first = text[start]
        val last = text[end]
        if (!((first == '{' && last == '}') || (first == '[' && last == ']'))) return false
        var secondIdx = start + 1
        while (secondIdx <= end && text[secondIdx].isWhitespace()) secondIdx++
        if (secondIdx > end) return false
        val second = text[secondIdx]
        return if (first == '{') {
            second == '"' || second == '}'
        } else {
            when {
                second == '{' || second == '[' || second == '"' || second == ']' -> true
                text.startsWith("true", secondIdx) ||
                    text.startsWith("false", secondIdx) ||
                    text.startsWith("null", secondIdx) -> true
                second == '-' || second.isDigit() -> {
                    // 拒绝日志时间戳如 `[2026-01-01]` / `[12:30:00]`，仅取前 64 字符匹配数字前缀
                    val probeEnd = minOf(end + 1, secondIdx + 64)
                    val probe = text.substring(secondIdx, probeEnd)
                    val numMatch = JSON_NUMBER_PREFIX.find(probe) ?: return false
                    val afterIdx = secondIdx + numMatch.value.length
                    if (afterIdx > end) return true
                    val after = text[afterIdx]
                    after == ',' || after == ']' || after.isWhitespace()
                }
                else -> false
            }
        }
    }

    private val JSON_NUMBER_PREFIX = Regex("""^-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?""")
}
