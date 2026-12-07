package com.lianglliu.filewise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SamplePayloadHolderTest {

    @Test
    fun publishAndConsume_returnsPayloadAndClearsPending() {
        // Ensure clean state
        SamplePayloadHolder.consume()

        val payload = SamplePayloadHolder.SamplePayload(
            title = "sample.json",
            content = "{\"key\":\"value\"}",
            isJson = true
        )

        SamplePayloadHolder.publish(payload)

        // First consume returns the published payload
        val consumed = SamplePayloadHolder.consume()
        assertEquals("sample.json", consumed?.title)
        assertEquals("{\"key\":\"value\"}", consumed?.content)
        assertTrue(consumed?.isJson == true)

        // Subsequent consume returns null (one-shot delivery semantics)
        val secondConsume = SamplePayloadHolder.consume()
        assertNull(secondConsume)
    }

    @Test
    fun consume_whenNothingPublished_returnsNull() {
        SamplePayloadHolder.consume() // clear any leftovers
        assertNull(SamplePayloadHolder.consume())
    }

    @Test
    fun isJsonLike_acceptsJsonAndRejectsIniAndTimestampLogs() {
        assertTrue(SamplePayloadHolder.isJsonLike("""{"a":1}"""))
        assertTrue(SamplePayloadHolder.isJsonLike("\uFEFF  [1, 2, 3]  "))
        assertTrue(SamplePayloadHolder.isJsonLike("{}"))
        assertTrue(SamplePayloadHolder.isJsonLike("[]"))
        assertTrue(SamplePayloadHolder.isJsonLike("""[{"k":"v"}]"""))

        org.junit.Assert.assertFalse(SamplePayloadHolder.isJsonLike("[section]\nkey=val"))
        org.junit.Assert.assertFalse(SamplePayloadHolder.isJsonLike("[2026-01-01]"))
        org.junit.Assert.assertFalse(SamplePayloadHolder.isJsonLike("[2026-01-01 12:00:00] INFO start"))
        org.junit.Assert.assertFalse(SamplePayloadHolder.isJsonLike("{notjson}"))
        org.junit.Assert.assertFalse(SamplePayloadHolder.isJsonLike(""))
    }
}
