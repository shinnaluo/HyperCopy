package io.github.hypercopy.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 批量动作按钮分行：一行最多两个，顺序不变。
 *
 * 四个动作挤一行时每个只剩七十多 dp，「批量换应用」/「App for all」放不下。
 */
class BulkActionRowsTest {

    @Test
    fun `四个动作切成两行`() {
        val rows = bulkActionRows(listOf("启用", "停用", "批量换应用", "移动"))
        assertEquals(listOf(listOf("启用", "停用"), listOf("批量换应用", "移动")), rows)
    }

    @Test
    fun `三个动作时最后一行只剩一个`() {
        val rows = bulkActionRows(listOf("启用", "停用", "移动"))
        assertEquals(listOf(listOf("启用", "停用"), listOf("移动")), rows)
    }

    @Test
    fun `没有动作时不产出空行`() {
        assertEquals(emptyList<List<String>>(), bulkActionRows(emptyList<String>()))
    }
}
