package io.github.hypercopy

import io.github.hypercopy.ui.pages.rules.RuleDragState
import io.github.hypercopy.ui.pages.rules.dragOffsetY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 拖拽几何的真单测：邻居高度不等时，位移要按「让位那张」累计。
 *
 * 之前这段逻辑是页面里的一个局部函数，只能靠扫源码断言；换成 RuleDragState 之后
 * 换位规则、累计量、复位都能直接喂数据验。
 */
class RuleDragStateTest {

    private class Board(val ids: MutableList<String>, val heights: Map<String, Float>) {
        fun neighborOf(id: String, direction: Int): String? {
            val index = ids.indexOf(id)
            if (index < 0) return null
            return ids.getOrNull(index + direction)
        }

        fun stepOf(id: String): Float = heights[id] ?: 0f

        fun move(id: String, direction: Int): Boolean {
            val from = ids.indexOf(id)
            if (from < 0) return false
            val to = from + direction
            if (to !in ids.indices) return false
            ids.add(to, ids.removeAt(from))
            return true
        }
    }


    /** 位移只由公开状态算出来，跟页面渲染走同一条公式。 */
    private fun offsetOf(state: RuleDragState, ruleId: String): Float =
        dragOffsetY(state.draggingRuleId, ruleId, state.totalOffsetY, state.movedPx)

    @Test
    fun `往下拖按邻居的高度累计，不等高也对得上手指`() {
        val board = Board(mutableListOf("a", "b", "c"), mapOf("a" to 200f, "b" to 100f, "c" to 150f))
        val state = RuleDragState()
        state.begin("a")

        state.drag("a", 120f, board::neighborOf, board::stepOf, board::move)
        // 越过 b（100）就够了，多出来的 20 留在卡片位移里
        assertEquals(listOf("b", "a", "c"), board.ids)
        assertEquals(20f, offsetOf(state, "a"), 0.001f)

        state.drag("a", 100f, board::neighborOf, board::stepOf, board::move)
        // 累计 220，减掉已让出的 100 还有 120，不够越过 c 的 150
        assertEquals(listOf("b", "a", "c"), board.ids)
        assertEquals(120f, offsetOf(state, "a"), 0.001f)

        state.drag("a", 100f, board::neighborOf, board::stepOf, board::move)
        // 再走 100，累计 320 − 100 = 220 ≥ 150，换到 c 后面
        assertEquals(listOf("b", "c", "a"), board.ids)
        assertEquals(70f, offsetOf(state, "a"), 0.001f)
    }

    @Test
    fun `往上拖同样按邻居的高度累计`() {
        val board = Board(mutableListOf("a", "b", "c"), mapOf("a" to 80f, "b" to 140f, "c" to 200f))
        val state = RuleDragState()
        state.begin("c")

        state.drag("c", -150f, board::neighborOf, board::stepOf, board::move)
        assertEquals(listOf("a", "c", "b"), board.ids)
        assertEquals(-10f, offsetOf(state, "c"), 0.001f)
    }

    @Test
    fun `没越过邻居就不换位，位移等于手指位移`() {
        val board = Board(mutableListOf("a", "b"), mapOf("a" to 100f, "b" to 100f))
        val state = RuleDragState()
        state.begin("a")

        state.drag("a", 60f, board::neighborOf, board::stepOf, board::move)
        assertEquals(listOf("a", "b"), board.ids)
        assertEquals(60f, offsetOf(state, "a"), 0.001f)
    }

    @Test
    fun `步长为零不换位也不会死循环`() {
        val board = Board(mutableListOf("a", "b"), mapOf("a" to 100f, "b" to 0f))
        val state = RuleDragState()
        state.begin("a")

        state.drag("a", 500f, board::neighborOf, board::stepOf, board::move)
        assertEquals(listOf("a", "b"), board.ids)
        assertEquals(500f, offsetOf(state, "a"), 0.001f)
    }

    @Test
    fun `只有被拖那张有位移，其余恒为零`() {
        val state = RuleDragState()
        assertNull(state.draggingRuleId)

        state.begin("a")
        state.drag("a", 30f, { _, _ -> null }, { 100f }, { _, _ -> false })
        assertEquals(30f, offsetOf(state, "a"), 0.001f)
        assertEquals(0f, offsetOf(state, "b"), 0.001f)

        state.reset()
        assertNull(state.draggingRuleId)
        assertEquals(0f, offsetOf(state, "a"), 0.001f)
    }
}
