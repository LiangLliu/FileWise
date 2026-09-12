package com.lianglliu.filewise.feature.viewer.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.lianglliu.filewise.core.domain.image.computeInSampleSize
import java.io.InputStream

/**
 * 两段式安全解码：
 * 1. inJustDecodeBounds 探尺寸，超过 [maxRejectPixels] 直接拒绝（T3 解压炸弹防护）；
 * 2. 按 [maxDecodePixels] 计算 inSampleSize 降采样后正式解码。
 * 全程不把整图原尺寸载入内存。
 */
object BitmapLoader {

    class ImageTooLargeException(val width: Int, val height: Int, val maxRejectPixels: Long) : Exception()

    suspend fun load(
        openStream: suspend () -> InputStream?,
        maxRejectPixels: Long,
        maxDecodePixels: Long
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val probeStream = openStream() ?: return null
        probeStream.use { input -> BitmapFactory.decodeStream(input, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        if (bounds.outWidth.toLong() * bounds.outHeight > maxRejectPixels) {
            throw ImageTooLargeException(bounds.outWidth, bounds.outHeight, maxRejectPixels)
        }

        val options = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDecodePixels)
            inPreferredConfig = Bitmap.Config.RGB_565 // 查看器场景省一半内存；透明图自动回退 ARGB
        }
        val decodeStream = openStream() ?: return null
        return decodeStream.use { input -> BitmapFactory.decodeStream(input, null, options) }
    }
}
