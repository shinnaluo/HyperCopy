package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleSkipPreviewTest {
    @Test
    fun `没有跳过就什么都不摆`() {
        val preview = ruleSkipPreview(emptyList())
        assertTrue(preview.lines.isEmpty())
        assertEquals(0, preview.rest)
    }

    @Test
    fun `没到上限时全部摆出来`() {
        val preview = ruleSkipPreview(listOf("A：正则写不通", "B：没有目标"))
        assertEquals(listOf("A：正则写不通", "B：没有目标"), preview.lines)
        assertEquals(0, preview.rest)
    }

    @Test
    fun `正好到上限时不多报余数`() {
        val preview = ruleSkipPreview(List(5) { "条目$it" })
        assertEquals(5, preview.lines.size)
        assertEquals(0, preview.rest)
    }

    @Test
    fun `超上限时前五条加余数`() {
        val preview = ruleSkipPreview(List(8) { "条目$it" })
        assertEquals(5, preview.lines.size)
        assertEquals(3, preview.rest)
        assertEquals("条目0", preview.lines.first())
    }
}
