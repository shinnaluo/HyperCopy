package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 首页状态卡的高度只许有一个来源。
 *
 * 窄屏以前靠 `aspectRatio(1f)` 撑成正方形——高度跟着屏幕宽度走，折叠屏展开到 580dp 时
 * 状态卡会长到 270dp 高，而右边两张数字格只分到一半高度，字号放大就装不下。
 * 现在宽屏、窄屏都按同一个 `StatCardHeight` 排。
 */
class HomeStatusLayoutTest {

    private val source: String by lazy {
        val file = File("src/main/java/io/github/hypercopy/ui/pages/home/HomeCards.kt")
        if (!file.exists()) "" else file.readText()
    }

    @Test
    fun `状态卡不再按宽度定高`() {
        if (source.isEmpty()) return
        assertFalse("别再用成本卡宽度换高度", source.contains("aspectRatio("))
    }

    @Test
    fun `首页三张卡都用同一个行高`() {
        if (source.isEmpty()) return
        // 行高从「六处调用各传一遍」改成「两张卡自己各带一次」：调用方只决定宽度，
        // 新增第四张卡也不会漏传
        assertEquals("MainStatusCard 与 StatCard 各带一次", 2, occurrences("height(StatCardHeight)"))
    }

    private fun occurrences(needle: String): Int {
        var count = 0
        var index = source.indexOf(needle)
        while (index >= 0) {
            count++
            index = source.indexOf(needle, index + needle.length)
        }
        return count
    }
}
