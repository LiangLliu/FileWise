package com.lianglliu.filewise.core.domain

import com.lianglliu.filewise.core.domain.image.computeInSampleSize
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageScaleTest {

    @Test
    fun smallImage_keepsSampleSizeOne() {
        assertEquals(1, computeInSampleSize(1920, 1080, maxPixels = 40_000_000L))
    }

    @Test
    fun hugeImage_downscalesByPowerOfTwo() {
        // 30000×30000 = 9 亿像素；sampleSize=8 时解码像素 3750²≈14M ≤ 40M
        assertEquals(8, computeInSampleSize(30_000, 30_000, maxPixels = 40_000_000L))
    }

    @Test
    fun boundary_pixelsExactlyAtLimit_staysOne() {
        // 4000×10000 = 40M，恰好等于上限 → 不缩
        assertEquals(1, computeInSampleSize(4_000, 10_000, maxPixels = 40_000_000L))
    }

    @Test
    fun degenerateDimensions_returnOne() {
        assertEquals(1, computeInSampleSize(0, 0, maxPixels = 40_000_000L))
        assertEquals(1, computeInSampleSize(-1, 100, maxPixels = 40_000_000L))
        assertEquals(1, computeInSampleSize(100, 100, maxPixels = 0L))
    }

    @Test
    fun extremeAspectRatio_clampsAxisToAvoidGpuTextureCrash() {
        val sample = computeInSampleSize(1, 100_000_000, maxPixels = 40_000_000L)
        // Must downscale enough that 100M / sample <= 16384 (and total pixels <= 40M)
        assertEquals(true, 100_000_000L / sample <= 16_384L)
        assertEquals(0, sample and (sample - 1)) // power of two
    }
}
