package com.lianglliu.filewise.core.model

class Limits(val memoryClassMb: Int = 128) {
    private val effectiveMemoryClassMb: Int = memoryClassMb.coerceAtLeast(16)
    private val f: Float = (effectiveMemoryClassMb / 128f).coerceIn(0.5f, 3f)
    private val budgetBytes: Long = (effectiveMemoryClassMb * 0.25f).toLong().coerceAtLeast(16L) * MB
    private fun scaled(baseBytes: Long): Long = (baseBytes * f).toLong()

    val textFullLoadMax: Long = scaled(2 * MB)
    val readHardCap: Long = minOf(budgetBytes, 512 * MB)
    val jsonTreeMax: Long = scaled(16 * MB)
    val jsonPrettyMax: Long = scaled(8 * MB)
    val jsonMaxTokenBytes: Long = scaled(16 * MB)
    val imageMaxPixelsDecoded: Long = (40_000_000L * f).toLong()

    companion object {
        private const val MB = 1024L * 1024L
        val DEFAULT = Limits(128)
        fun forMemoryClass(memoryClassMb: Int): Limits = Limits(memoryClassMb)

        const val JSON_MAX_DEPTH = 512
        const val JSON_MAX_NODES = 200_000
        const val LINE_MAX_BYTES = 64 * 1024
        const val IMAGE_MAX_PIXELS_REJECT = 100_000_000L
        const val RECENT_MAX = 50
        const val RENDER_LINE_CHARS_WRAPPED = 10_000
        const val RENDER_LINE_BYTES_NOWRAP = 100 * 1024
        const val FIRST_SCREEN_LINES = 200
        const val LINE_INDEX_ANCHOR_STEP = 512
        const val TEXT_WINDOW_MAX_BYTES = 512 * 1024L
        const val SEARCH_MAX_MATCHES = 500
        const val SEARCH_SCAN_BLOCK_LINES = 4096
        const val PAGE_CACHE_PAGES = 9
        const val CANCEL_CHECK_BYTES = 64 * 1024
        const val PROGRESS_THROTTLE_MS = 100L
        const val CANCEL_DEADLINE_MS = 200L
        const val SEARCH_DEBOUNCE_MS = 300L
        const val HEX_PAGE_BYTES = 4 * 1024
        const val HEX_PAGE_CACHE = 32
        const val MAGIC_BYTES_LEN = 512
        const val DISPLAY_NAME_MAX_CHARS = 128
    }
}
