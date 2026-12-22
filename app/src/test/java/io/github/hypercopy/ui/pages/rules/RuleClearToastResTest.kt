package io.github.hypercopy.ui.pages.rules

import io.github.hypercopy.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 删除 / 清空后的提示：只有真留下快照才提「可以恢复」。
 *
 * 快照写盘失败时「更多」里没有恢复入口，那时候还说「可以恢复」就是把用户引到一个不存在的按钮上。
 */
class RuleClearToastResTest {

    @Test
    fun 有快照时删除提示带可恢复说法() {
        assertEquals(R.string.rule_delete_done_undoable, ruleDeleteDoneRes(true))
    }

    @Test
    fun 没有快照时删除提示不提可恢复() {
        assertEquals(R.string.rule_delete_done, ruleDeleteDoneRes(false))
    }

    @Test
    fun 有快照时清空提示带可恢复说法() {
        assertEquals(R.string.rule_clear_done_undoable, ruleClearDoneRes(true))
    }

    @Test
    fun 没有快照时清空提示不提可恢复() {
        assertEquals(R.string.rule_clear_done, ruleClearDoneRes(false))
    }

    @Test
    fun 两种口径必须是两条不同文案() {
        assertNotEquals(R.string.rule_delete_done_undoable, R.string.rule_delete_done)
        assertNotEquals(R.string.rule_clear_done_undoable, R.string.rule_clear_done)
        assertNotEquals(ruleDeleteDoneRes(true), ruleDeleteDoneRes(false))
        assertNotEquals(ruleClearDoneRes(true), ruleClearDoneRes(false))
    }
}
