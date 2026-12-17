package io.github.hypercopy.ui.pages.history

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HistoryCopyTextTest {
    @Test
    fun `有链接时复制链接`() {
        assertEquals("https://a.b/c", historyCopyText("https://a.b/c"))
    }

    @Test
    fun `链接为空时不复制别的东西`() {
        assertNull(historyCopyText(""))
    }

    @Test
    fun `只有空白也不算链接`() {
        assertNull(historyCopyText("   "))
    }
}
