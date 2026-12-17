package io.github.hypercopy.ui.pages.rules

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 单选一条、整格全选、再点一次取消。
 *
 * 「编辑模式」和「勾选」共用同一个批量态，这层语义错了就会出现
 * 「按返回只关了一半」「点编辑把已勾的清空」这类现象。
 */
class SelectionToggleTest {

    @Test
    fun togglesSingleRuleOn() {
        assertEquals(setOf("a"), toggleSelection(emptySet(), setOf("a")))
    }

    @Test
    fun togglesSingleRuleOff() {
        assertEquals(setOf("b"), toggleSelection(setOf("a", "b"), setOf("a")))
    }

    @Test
    fun wholeCellSelectsEveryRuleInIt() {
        assertEquals(setOf("a", "b", "c"), toggleSelection(setOf("a"), setOf("b", "c")))
    }

    @Test
    fun wholeCellUnselectsOnlyWhenEveryRuleWasSelected() {
        // 只勾了一半的格子，再点整格还是「补齐」，不是「清空」
        assertEquals(setOf("a", "b", "c"), toggleSelection(setOf("a"), setOf("a", "b", "c")))
        assertEquals(emptySet<String>(), toggleSelection(setOf("a", "b", "c"), setOf("a", "b", "c")))
    }
}
