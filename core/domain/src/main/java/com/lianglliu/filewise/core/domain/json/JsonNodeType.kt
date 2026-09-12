package com.lianglliu.filewise.core.domain.json

enum class JsonNodeType(val code: Byte) {
    OBJECT(1),
    ARRAY(2),
    STRING(3),
    NUMBER(4),
    BOOLEAN(5),
    NULL(6);

    companion object {
        private val values = entries.toTypedArray()
        fun fromCode(code: Byte): JsonNodeType = values.firstOrNull { it.code == code } ?: NULL
    }
}
