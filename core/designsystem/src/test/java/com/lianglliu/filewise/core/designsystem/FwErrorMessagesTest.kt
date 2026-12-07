package com.lianglliu.filewise.core.designsystem

import com.lianglliu.filewise.core.common.FwError
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FwErrorMessagesTest {

    private lateinit var originalLocale: Locale

    @Before
    fun setUp() {
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
    }

    @Test
    fun formatBytes_coversAllUnitsAndClampsNegative() {
        assertEquals("0 B", formatBytes(-100L))
        assertEquals("0 B", formatBytes(0L))
        assertEquals("512 B", formatBytes(512L))
        assertEquals("1.0 KB", formatBytes(1024L))
        assertEquals("1.5 MB", formatBytes(1024L * 1536L))
        assertEquals("2.00 GB", formatBytes(2L * 1024L * 1024L * 1024L))
    }

    @Test
    fun formatPixels_formatsMegapixelsAndSmallCounts() {
        assertEquals("0", formatPixels(-5L))
        assertEquals("12,345", formatPixels(12_345L))
        assertEquals("40 MP", formatPixels(40_000_000L))
        assertEquals("100 MP", formatPixels(100_000_000L))
    }

    @Test
    fun bidiIsolate_wrapsWithFirstStrongIsolateMarkers() {
        val wrapped = "config.json".bidiIsolate()
        assertEquals("\u2068config.json\u2069", wrapped)
    }

    @Test
    fun securityThreat_mapsKnownThreatCodeToLocalizedStringResource() {
        val known = FwError.SecurityThreat(
            threatName = "EICAR-Standard-AV-Test",
            threatType = "VIRUS_SIGNATURE",
            description = "fallback",
            isDisguisedBinary = false,
            threatCode = "EICAR_SIGNATURE"
        )
        val body = known.bodyText() as UiText.StringResource
        assertEquals(R.string.err_security_threat_body, body.resId)
        assertEquals("EICAR-Standard-AV-Test", body.args[0])
        val descArg = body.args[1] as UiText.StringResource
        assertEquals(R.string.threat_desc_eicar, descArg.resId)

        val unknown = FwError.SecurityThreat(
            threatName = "Custom",
            threatType = "CUSTOM",
            description = "custom fallback",
            isDisguisedBinary = false,
            threatCode = "UNMAPPED_CODE"
        )
        val unknownBody = unknown.bodyText() as UiText.StringResource
        val fallbackArg = unknownBody.args[1] as UiText.DynamicString
        assertEquals("custom fallback", fallbackArg.value)
    }

    @Test
    fun ioAndOomErrors_haveDistinctTitlesAndBodies() {
        val ioTitle = (FwError.Io("disk").titleText() as UiText.StringResource).resId
        val oomTitle = (FwError.OutOfMemory.titleText() as UiText.StringResource).resId
        val ioBody = (FwError.Io("disk").bodyText() as UiText.StringResource).resId
        val oomBody = (FwError.OutOfMemory.bodyText() as UiText.StringResource).resId
        assertTrue(ioTitle != oomTitle)
        assertTrue(ioBody != oomBody)
    }
}
