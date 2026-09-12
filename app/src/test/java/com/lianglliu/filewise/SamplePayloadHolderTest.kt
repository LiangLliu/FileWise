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
}
