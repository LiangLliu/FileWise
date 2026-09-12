package com.lianglliu.filewise.core.domain.image

/**
 * BitmapFactory 的 inSampleSize 计算（T3 解压炸弹防护的降采样环节）。
 * 取 2 的幂，使解码后像素数不超过 [maxPixels]；已达标返回 1。
 */
fun computeInSampleSize(width: Int, height: Int, maxPixels: Long): Int {
    var sampleSize = 1
    if (width <= 0 || height <= 0) return sampleSize
    var pixels = width.toLong() * height
    while (pixels / (sampleSize.toLong() * sampleSize) > maxPixels) {
        sampleSize *= 2
    }
    return sampleSize
}
