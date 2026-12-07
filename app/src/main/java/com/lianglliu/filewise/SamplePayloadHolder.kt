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

    /** 文本是否按 JSON 打开（避免把 INI `[section]` 或日志 `[2026-...]` 误判为 JSON）。 */
    fun isJsonLike(text: String): Boolean {
        val trimmed = text.removePrefix("\uFEFF").trim()
        if (trimmed.length < 2) return false
        val first = trimmed.first()
        val last = trimmed.last()
        if (!((first == '{' && last == '}') || (first == '[' && last == ']'))) return false
        val rest = trimmed.drop(1).trimStart()
        val second = rest.firstOrNull() ?: return false
        return if (first == '{') {
            second == '"' || second == '}'
        } else {
            when {
                second == '{' || second == '[' || second == '"' || second == ']' -> true
                rest.startsWith("true") || rest.startsWith("false") || rest.startsWith("null") -> true
                second == '-' || second.isDigit() -> {
                    // 拒绝日志时间戳如 `[2026-01-01]` / `[12:30:00]`
                    val numMatch = JSON_NUMBER_PREFIX.find(rest) ?: return false
                    val after = rest.getOrNull(numMatch.value.length)
                    after == null || after == ',' || after == ']' || after.isWhitespace()
                }
                else -> false
            }
        }
    }

    private val JSON_NUMBER_PREFIX = Regex("""^-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?""")
}
