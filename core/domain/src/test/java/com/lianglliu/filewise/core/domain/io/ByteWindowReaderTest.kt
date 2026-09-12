package com.lianglliu.filewise.core.domain.io

import com.lianglliu.filewise.core.model.Limits
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class ByteWindowReaderTest {

    private val reader = ByteWindowReader()
    private val data = (0 until 1000).map { it.toByte() }.toByteArray()

    private fun opener(): suspend () -> java.io.InputStream? = { ByteArrayInputStream(data) }

    @Test
    fun readsFromOffset_upToMaxBytes() = runTest {
        val window = reader.readWindow(opener(), offset = 100, maxBytes = 10)
        assertEquals(10, window!!.size)
        assertEquals(100, window[0].toInt())
        assertEquals(109, window[9].toInt())
    }

    @Test
    fun windowBeyondEof_returnsTruncatedTail() = runTest {
        val window = reader.readWindow(opener(), offset = 990, maxBytes = Limits.TEXT_WINDOW_MAX_BYTES)
        assertEquals(10, window!!.size)
    }

    @Test
    fun offsetPastEof_returnsEmptyArray() = runTest {
        val window = reader.readWindow(opener(), offset = 5000, maxBytes = 16)
        assertTrue(window!!.isEmpty())
    }

    @Test
    fun openFailure_returnsNull() = runTest {
        assertNull(reader.readWindow({ null }, offset = 0, maxBytes = 16))
    }
}
