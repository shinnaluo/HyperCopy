package io.github.hypercopy.clipboard.privileged

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 小窗落位：只给 `windowingMode=5` 时 HyperOS 给的是约屏宽三分之一的默认尺寸，
 * 磁力链接那种一长串内容会被直接截断。这里盯住算出来的框：
 * 比默认明显大、水平居中、不越出可用区、横竖屏各用一套比例。
 */
class FreeformBoundsTest {

    /** 小米 14 竖屏：1200 × 2600，状态栏与手势条先从可用区里扣掉。 */
    private val portrait = FreeformBounds.compute(areaLeft = 0, areaTop = 96, areaWidth = 1200, areaHeight = 2400)

    @Test
    fun `竖屏宽度明显大于系统默认的三分之一屏宽`() {
        assertEquals(1032, portrait.width)
        assertTrue("要明显比默认宽", portrait.width > 1200 / 2)
    }

    @Test
    fun `竖屏高度留出顶部与底部余量`() {
        assertEquals(1776, portrait.height)
        assertTrue("底部不能压到可用区外", portrait.bottom <= 96 + 2400)
        assertTrue("要留顶部呼吸", portrait.top > 96)
    }

    @Test
    fun `水平居中于可用区`() {
        val leftGap = portrait.left
        val rightGap = 1200 - portrait.right
        assertTrue("左右留白要相等", kotlin.math.abs(leftGap - rightGap) <= 1)
    }

    @Test
    fun `横屏用另一套比例并保持居中`() {
        val landscape = FreeformBounds.compute(areaLeft = 0, areaTop = 0, areaWidth = 2600, areaHeight = 1200)
        assertEquals(1716, landscape.width)
        assertEquals(1032, landscape.height)
        assertEquals(442, landscape.left)
        assertTrue(landscape.bottom <= 1200)
    }

    @Test
    fun `可用区原点不是零时按可用区算`() {
        val box = FreeformBounds.compute(areaLeft = 0, areaTop = 120, areaWidth = 1200, areaHeight = 2400)
        assertEquals(84, box.left)
        assertEquals(120 + 240, box.top)
        assertTrue(box.bottom <= 120 + 2400)
    }

    @Test
    fun `极端小的可用区也不会算出越界或零尺寸`() {
        val box = FreeformBounds.compute(areaLeft = 0, areaTop = 0, areaWidth = 1, areaHeight = 1)
        assertTrue(box.width >= 1)
        assertTrue(box.height >= 1)
        assertTrue(box.right <= 1)
        assertTrue(box.bottom <= 1)
    }

    @Test
    fun `多组屏幕尺寸都落在可用区内`() {
        val screens = listOf(
            intArrayOf(1080, 2400),
            intArrayOf(1200, 2670),
            intArrayOf(1440, 3200),
            intArrayOf(2400, 1080),
        )
        screens.forEach { (w, h) ->
            val box = FreeformBounds.compute(0, 0, w, h)
            assertTrue("宽度越界：$w×$h", box.left >= 0 && box.right <= w)
            assertTrue("高度越界：$w×$h", box.top >= 0 && box.bottom <= h)
            assertTrue("不该退化成贴边：$w×$h", box.width < w || box.height < h)
        }
    }
}
