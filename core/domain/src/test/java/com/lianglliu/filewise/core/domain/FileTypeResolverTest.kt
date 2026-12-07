package com.lianglliu.filewise.core.domain

import com.lianglliu.filewise.core.domain.filetype.FileTypeResolver
import com.lianglliu.filewise.core.model.ViewerType
import org.junit.Assert.assertEquals
import org.junit.Test

class FileTypeResolverTest {
    private val resolver = FileTypeResolver()

    @Test
    fun resolvesMimeTypeDirectly() {
        assertEquals(ViewerType.JSON, resolver.resolve("application/json", "test", null))
        assertEquals(ViewerType.TEXT, resolver.resolve("text/plain", "test", null))
        assertEquals(ViewerType.IMAGE, resolver.resolve("image/png", "test", null))
    }

    @Test
    fun resolvesByExtensionWhenMimeIsOctetStream() {
        assertEquals(ViewerType.JSON, resolver.resolve("application/octet-stream", "data.json", null))
        assertEquals(ViewerType.TEXT, resolver.resolve("application/octet-stream", "app.log", null))
        assertEquals(ViewerType.TEXT, resolver.resolve(null, "config.yaml", null))
    }

    @Test
    fun resolvesByMagicBytesWhenUnknown() {
        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        assertEquals(ViewerType.IMAGE, resolver.resolve(null, "unknown_file", pngBytes))

        val textBytes = "hello world\nthis is a log".toByteArray(Charsets.UTF_8)
        assertEquals(ViewerType.TEXT, resolver.resolve(null, "unknown_file", textBytes))

        val jsonBytes = "{\"key\": \"value\"}".toByteArray(Charsets.UTF_8)
        assertEquals(ViewerType.JSON, resolver.resolve(null, "unknown_file", jsonBytes))

        val bomJsonBytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + jsonBytes
        assertEquals(ViewerType.JSON, resolver.resolve(null, "unknown_file", bomJsonBytes))

        val utf16LeText = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "hello".toByteArray(Charsets.UTF_16LE)
        assertEquals(ViewerType.TEXT, resolver.resolve(null, "unknown_file", utf16LeText))
    }

    @Test
    fun resolvesCommonDeveloperExtensions() {
        val developerFiles = listOf(
            "Main.kt", "Service.java", "script.py", "native.cpp", "lib.rs", "server.go",
            "schema.sql", "run.sh", "layout.xml", "index.html", "README.md", "data.csv",
            "Dockerfile", ".gitignore", ".env", "styles.css", "app.ts"
        )
        for (file in developerFiles) {
            assertEquals("Failed for $file", ViewerType.TEXT, resolver.resolve(null, file, null))
        }
        assertEquals(ViewerType.TEXT, resolver.resolve(null, "package.jsonc", null))
        assertEquals(ViewerType.TEXT, resolver.resolve(null, "events.jsonl", null))
        assertEquals(ViewerType.JSON, resolver.resolve(null, "map.geojson", null))
    }

    @Test
    fun resolvesDisguisedExecutableToHexEvenIfNamedTextOrJson() {
        val elfBytes = byteArrayOf(0x7F, 0x45, 0x4C, 0x46, 0x02, 0x01, 0x01, 0x00)
        assertEquals(ViewerType.HEX, resolver.resolve("text/plain", "readme.txt", elfBytes))
        assertEquals(ViewerType.HEX, resolver.resolve("application/json", "config.json", elfBytes))

        val dexBytes = "dex\n035\u0000".toByteArray(Charsets.US_ASCII)
        assertEquals(ViewerType.HEX, resolver.resolve(null, "log.txt", dexBytes))
    }
}
