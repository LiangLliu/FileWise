package com.lianglliu.filewise.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LimitsTest {
    @Test
    fun defaultLimits_haveExpectedBaselineValues() {
        val limits = Limits.DEFAULT
        assertEquals(2 * 1024 * 1024L, limits.textFullLoadMax)
        assertEquals(16 * 1024 * 1024L, limits.jsonTreeMax)
        assertEquals(8 * 1024 * 1024L, limits.jsonPrettyMax)
        assertEquals(512, Limits.JSON_MAX_DEPTH)
        assertEquals(50, Limits.RECENT_MAX)
    }

    @Test
    fun limits_scaleWithMemoryClass() {
        val lowEnd = Limits.forMemoryClass(64)
        val highEnd = Limits.forMemoryClass(512)
        assertTrue(lowEnd.textFullLoadMax < Limits.DEFAULT.textFullLoadMax)
        assertTrue(highEnd.textFullLoadMax > Limits.DEFAULT.textFullLoadMax)
    }
}
