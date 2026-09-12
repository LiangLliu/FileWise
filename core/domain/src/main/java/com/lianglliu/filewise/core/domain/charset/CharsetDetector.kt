package com.lianglliu.filewise.core.domain.charset

import java.nio.charset.Charset

interface CharsetDetector {
    fun detect(bytes: ByteArray): Charset
}
