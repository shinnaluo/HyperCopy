package io.github.hypercopy.ui.pages.rules

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 合并行「部分选中」的判定。
 *
 * 合并行只要有一条被勾上就整行铺底色，看着像整组已选；但 [toggleSelection] 的语义是
 * 「全选才整组取消，否则补齐」，半选时点一下反而会多选一条。标签得有，判定也得只在半选时成立。
 */
class PartialSelectionTest {

    @Test
    fun `half selected cell is partial`() {
        assertTrue(isPartiallySelected(1, 3))
        assertTrue(isPartiallySelected(2, 3))
    }

    @Test
    fun `nothing or everything selected is not partial`() {
        assertFalse(isPartiallySelected(0, 3))
        assertFalse(isPartiallySelected(3, 3))
    }

    @Test
    fun `single rule cell never reports partial`() {
        // 单条规则的格子不存在「半选」，条数为 1 时一律不挂标签
        assertFalse(isPartiallySelected(0, 1))
        assertFalse(isPartiallySelected(1, 1))
    }
}
