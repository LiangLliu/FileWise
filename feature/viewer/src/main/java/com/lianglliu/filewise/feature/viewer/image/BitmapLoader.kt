package com.lianglliu.filewise.feature.viewer.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import com.lianglliu.filewise.core.domain.image.computeInSampleSize
import java.io.BufferedInputStream
import java.io.InputStream

/**
 * 两段式安全解码 + 零依赖 JPEG EXIF 方向校正：
 * 1. inJustDecodeBounds 探尺寸，超过 [maxRejectPixels] 直接拒绝（T3 解压炸弹防护）；
 * 2. 同步解析 JPEG APP1 EXIF Orientation，确保竖拍照片方向正确；
 * 3. 按 [maxDecodePixels] 计算 inSampleSize 降采样后使用 ARGB_8888 解码（无 RGB_565 色带）。
 */
object BitmapLoader {

    data class LoadedBitmap(
        val bitmap: Bitmap,
        val originalWidth: Int,
        val originalHeight: Int
    )

    class ImageTooLargeException(val width: Int, val height: Int, val maxRejectPixels: Long) : Exception()

    suspend fun load(
        openStream: suspend () -> InputStream?,
        maxRejectPixels: Long,
        maxDecodePixels: Long
    ): Bitmap? = loadWithMeta(openStream, maxRejectPixels, maxDecodePixels)?.bitmap

    suspend fun loadWithMeta(
        openStream: suspend () -> InputStream?,
        maxRejectPixels: Long,
        maxDecodePixels: Long
    ): LoadedBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val probeStream = openStream() ?: return null
        val orientation: Int
        probeStream.use { raw ->
            val buffered = BufferedInputStream(raw, 64 * 1024)
            buffered.mark(64 * 1024)
            orientation = readJpegExifOrientation(buffered)
            try {
                buffered.reset()
            } catch (_: Throwable) {
            }
            BitmapFactory.decodeStream(buffered, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        if (bounds.outWidth.toLong() * bounds.outHeight > maxRejectPixels) {
            throw ImageTooLargeException(bounds.outWidth, bounds.outHeight, maxRejectPixels)
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDecodePixels)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decodeStream = openStream() ?: return null
        val decoded = decodeStream.use { input -> BitmapFactory.decodeStream(input, null, options) }
            ?: return null

        val oriented = applyExifOrientation(decoded, orientation)
        val swapped = orientation in 5..8
        val origW = if (swapped) bounds.outHeight else bounds.outWidth
        val origH = if (swapped) bounds.outWidth else bounds.outHeight
        return LoadedBitmap(
            bitmap = oriented,
            originalWidth = origW,
            originalHeight = origH
        )
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            2 -> matrix.setScale(-1f, 1f)
            3 -> matrix.setRotate(180f)
            4 -> { matrix.setRotate(180f); matrix.postScale(-1f, 1f) }
            5 -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            6 -> matrix.setRotate(90f)
            7 -> { matrix.setRotate(-90f); matrix.postScale(-1f, 1f) }
            8 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return try {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } catch (_: OutOfMemoryError) {
            bitmap
        }
    }

    /** 极简无依赖 JPEG EXIF Orientation 解析（失败安全返回 1 = Normal）。 */
    internal fun readJpegExifOrientation(input: InputStream): Int {
        return try {
            val header = ByteArray(64 * 1024)
            var total = 0
            while (total < header.size) {
                val r = input.read(header, total, header.size - total)
                if (r == -1) break
                total += r
            }
            if (total < 12) return 1
            if (u8(header, 0) != 0xFF || u8(header, 1) != 0xD8) return 1 // 非 JPEG

            var offset = 2
            while (offset + 4 <= total) {
                if (u8(header, offset) != 0xFF) break
                val marker = u8(header, offset + 1)
                if (marker == 0xDA || marker == 0xD9) break // SOS / EOI
                val segLen = (u8(header, offset + 2) shl 8) or u8(header, offset + 3)
                if (segLen < 2 || offset + 2 + segLen > total) break
                if (marker == 0xE1 && segLen >= 14) { // APP1
                    val p = offset + 4
                    if (header[p] == 'E'.code.toByte() && header[p + 1] == 'x'.code.toByte() &&
                        header[p + 2] == 'i'.code.toByte() && header[p + 3] == 'f'.code.toByte() &&
                        header[p + 4] == 0.toByte() && header[p + 5] == 0.toByte()
                    ) {
                        return parseTiffOrientation(header, p + 6, offset + 2 + segLen)
                    }
                }
                offset += 2 + segLen
            }
            1
        } catch (_: Throwable) {
            1
        }
    }

    private fun parseTiffOrientation(buf: ByteArray, tiffStart: Int, limit: Int): Int {
        if (tiffStart + 8 > limit) return 1
        val littleEndian = when {
            buf[tiffStart] == 'I'.code.toByte() && buf[tiffStart + 1] == 'I'.code.toByte() -> true
            buf[tiffStart] == 'M'.code.toByte() && buf[tiffStart + 1] == 'M'.code.toByte() -> false
            else -> return 1
        }
        val ifdOffset = readU32(buf, tiffStart + 4, littleEndian)
        val ifdPos = tiffStart + ifdOffset
        if (ifdPos < tiffStart || ifdPos + 2 > limit) return 1
        val entries = readU16(buf, ifdPos, littleEndian)
        for (i in 0 until entries) {
            val entryPos = ifdPos + 2 + i * 12
            if (entryPos + 12 > limit) break
            val tag = readU16(buf, entryPos, littleEndian)
            if (tag == 0x0112) {
                val value = readU16(buf, entryPos + 8, littleEndian)
                return if (value in 1..8) value else 1
            }
        }
        return 1
    }

    private fun u8(buf: ByteArray, idx: Int): Int = buf[idx].toInt() and 0xFF

    private fun readU16(buf: ByteArray, idx: Int, le: Boolean): Int =
        if (le) u8(buf, idx) or (u8(buf, idx + 1) shl 8)
        else (u8(buf, idx) shl 8) or u8(buf, idx + 1)

    private fun readU32(buf: ByteArray, idx: Int, le: Boolean): Int =
        if (le) u8(buf, idx) or (u8(buf, idx + 1) shl 8) or (u8(buf, idx + 2) shl 16) or (u8(buf, idx + 3) shl 24)
        else (u8(buf, idx) shl 24) or (u8(buf, idx + 1) shl 16) or (u8(buf, idx + 2) shl 8) or u8(buf, idx + 3)
}
