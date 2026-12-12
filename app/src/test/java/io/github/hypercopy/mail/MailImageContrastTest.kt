package io.github.hypercopy.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 图片码增强的单测。
 *
 * 只测能脱离 Bitmap 跑的那部分：亮度换算、对比度窗口、拉伸映射。
 * 真正调识别器的部分要靠真机，JVM 里没有 ML Kit。
 */
class MailImageContrastTest {

    private fun histogramOf(vararg pairs: Pair<Int, Int>): IntArray {
        val histogram = IntArray(256)
        pairs.forEach { (value, count) -> histogram[value] = count }
        return histogram
    }

    @Test
    fun luminanceOfPureColors() {
        assertEquals(0, luminanceOf(0xFF000000.toInt()))
        assertEquals(255, luminanceOf(0xFFFFFFFF.toInt()))
        // 绿色在感知亮度里权重最高，红色最低
        assertEquals(149, luminanceOf(0xFF00FF00.toInt()))
        assertEquals(76, luminanceOf(0xFFFF0000.toInt()))
    }

    @Test
    fun contrastWindowTrimsFlatBackground() {
        // 98% 纯白底 + 2% 浅灰字：不切尾巴的话区间几乎是 255..255，拉伸等于没做
        val histogram = histogramOf(255 to 9800, 200 to 200)
        assertNull(contrastWindow(histogram, 10_000, 2, 24))
    }

    @Test
    fun contrastWindowKeepsRealSpread() {
        // 白底 + 中灰字：切掉 2% 尾巴后区间仍然有层次
        val histogram = histogramOf(255 to 9000, 128 to 800, 60 to 500)
        val window = contrastWindow(histogram, 10_300, 2, 24)
        assertEquals(60, window?.first)
        assertEquals(255, window?.last)
    }

    @Test
    fun contrastWindowRejectsEmptyHistogram() {
        assertNull(contrastWindow(IntArray(256), 0))
        assertNull(contrastWindow(IntArray(10), 100))
    }

    @Test
    fun stretchMapsWindowToFullRange() {
        val window = 60..180
        assertEquals(0, stretchLuminance(60, window))
        assertEquals(255, stretchLuminance(180, window))
        assertEquals(127, stretchLuminance(120, window))
    }

    @Test
    fun stretchClampsOutsideWindow() {
        val window = 60..180
        assertEquals(0, stretchLuminance(10, window))
        assertEquals(255, stretchLuminance(250, window))
    }

    @Test
    fun stretchWithDegenerateWindowKeepsValue() {
        assertEquals(128, stretchLuminance(128, 128..128))
    }
}