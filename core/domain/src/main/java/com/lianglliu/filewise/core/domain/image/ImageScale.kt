package com.lianglliu.filewise.core.domain.image

/**
 * BitmapFactory 的 inSampleSize 计算（T3 解压炸弹防护的降采样环节）。
 * 取 2 的幂，按 Android `BitmapFactory` 对各边下限为 1 的实际解码尺寸计算，
 * 确保解码像素数不超过 [maxPixels]、单边尺寸不超过 [maxDimension]（防 GPU 纹理超限崩溃），
 * 且永不发生整型溢出或除零异常。
 */
fun computeInSampleSize(
    width: Int,
    height: Int,
    maxPixels: Long,
    maxDimension: Int = DEFAULT_MAX_DIMENSION
): Int {
    if (width <= 0 || height <= 0 || maxPixels <= 0L) return 1
    val safeMaxDim = maxDimension.coerceAtLeast(1).toLong()
    var sampleSize = 1
    while (sampleSize < MAX_SAMPLE_SIZE) {
        val sampledW = (width / sampleSize).coerceAtLeast(1).toLong()
        val sampledH = (height / sampleSize).coerceAtLeast(1).toLong()
        if (sampledW * sampledH <= maxPixels && sampledW <= safeMaxDim && sampledH <= safeMaxDim) break
        sampleSize = sampleSize shl 1
    }
    return sampleSize
}

private const val DEFAULT_MAX_DIMENSION = 16_384
private const val MAX_SAMPLE_SIZE = 1 shl 30
