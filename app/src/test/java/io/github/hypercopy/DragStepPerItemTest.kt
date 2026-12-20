package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 排序拖拽的行距得按「让位的那张卡」算，而不是被拖那张。
 *
 * 历史一：整页只有一个 `ruleItemStepPx`，每条卡片量到高度都往上写，最后谁被量到就按谁算。
 * 历史二：按被拖那张的高度算，卡片高度不一致时仍然会漂——越过一张更高的邻居时，
 * 阈值还按自己的高度算，卡片先被手指顶开一段再突然归位。
 * 现在改成累计「已让位卡片」的实际高度：位移 = 手指位移 − 已让位高度，卡片才跟着手指走。
 * 另外卡片之间的间距是 `spacedBy(SpacingMd)` 给的，页面里却又写了一份 `12.dp` 去换算，
 * 改了间距不会有人提醒这份副本。
 *
 * 这几个数（谁在被拖 / 走了多远 / 已让出多高）连同复位都搬到了 RuleDragState：
 * 以前散在页面里，清零要在三处各抄一遍。这段换算挪过去之后有了真单测（RuleDragStateTest）。
 */
class DragStepPerItemTest {

    private fun source(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private val page: String by lazy {
        source("src/main/java/io/github/hypercopy/ui/pages/rules/RulesPage.kt")
    }
    private val sections: String by lazy {
        source("src/main/java/io/github/hypercopy/ui/pages/rules/RuleListSections.kt")
    }
    private val state: String by lazy {
        source("src/main/java/io/github/hypercopy/ui/pages/rules/RuleDragState.kt")
    }

    @Test
    fun `步长按让位那张的高度算`() {
        if (page.isEmpty()) return
        assertFalse(
            "整页共用一个 ruleItemStepPx 就是「最后量到的那张说了算」，卡片高度并不一致",
            page.contains("ruleItemStepPx"),
        )
        assertTrue(
            "行距要按规则 id 取各自测到的高度",
            page.contains("val ruleItemHeights = remember { mutableStateMapOf<String, Float>() }"),
        )
        assertTrue(
            "行距解析只能有一处：实测值优先，量不到才回落兜底",
            page.contains("ruleItemHeights[id]?.takeIf { it > 0f } ?: fallbackRuleItemStepPx"),
        )
        assertTrue(
            "换位的阈值要取邻居那张的行距",
            state.contains("stepPx(other)"),
        )
        assertFalse(
            "别再用步数乘单一步长：邻居高度不一样，乘出来的位移一定偏",
            page.contains("dragMovedSteps"),
        )
        assertFalse(
            "步数乘步长这套换算在状态对象里也不许复活",
            state.contains("dragMovedSteps"),
        )
    }

    @Test
    fun `累计位移的复位只剩一处`() {
        if (page.isEmpty()) return
        // 以前拖拽开始、拖拽结束、退出排序态各抄一遍清零；加一个字段就得记着补三处。
        // 现在清零只在 RuleDragState.reset 里，begin 也复用同一份
        assertFalse(
            "页面不该再自己清这几个数",
            page.contains("dragMovedPx = 0f"),
        )
        assertEquals(
            "清零的写法只能有一处，否则又是几份要同步",
            1,
            Regex("movedPx = 0f").findAll(state).count(),
        )
        assertTrue("拖拽开始走 begin", page.contains("dragState.begin(ruleId)"))
        assertEquals(
            "退出排序态、拖拽结束两处都要复位",
            2,
            Regex("dragState\\.reset\\(\\)").findAll(page).count(),
        )
    }

    @Test
    fun `卡片间距只认列表自己的 token`() {
        if (page.isEmpty()) return
        assertTrue(
            "卡片间距要跟 LazyColumn 的 spacedBy(SpacingMd) 同源",
            page.contains("with(density) { SpacingMd.toPx() }"),
        )
        assertFalse(
            "别再另抄一份 12.dp：改间距时会悄悄和拖拽换算走散",
            page.contains("12.dp.toPx()"),
        )
        assertTrue(
            "列表本身也得还在用同一个 token",
            page.contains("Arrangement.spacedBy(SpacingMd)"),
        )
    }

    @Test
    fun `高度没变就不回填，别每帧把快照表弄脏`() {
        if (page.isEmpty()) return
        // onGloballyPositioned 每轮布局都会回调；同值写回也会让 SnapshotStateMap 记一次写，
        // 而拖拽时组合里正读着这张表，等于拖多久就多重组多少遍列表
        assertTrue(
            "回填前要先比一下旧值，只有真变了才写",
            page.contains("ruleItemHeights[ruleId] != heightPx"),
        )
    }

    @Test
    fun `量到的高度按规则 id 回填`() {
        if (sections.isEmpty()) return
        assertTrue(
            "回填要带上规则 id，否则页面分不清是谁的高度",
            sections.contains("onItemHeightMeasured: (String, Float) -> Unit"),
        )
        assertTrue(
            "调用处要传 rule.id",
            sections.contains("onItemHeightMeasured(rule.id, coordinates.size.height + itemSpacingPx)"),
        )
        assertTrue(
            "拖拽位移要减掉已让位卡片的总高，卡片才贴在手指下",
            sections.contains("dragOffsetY(draggingRuleId, rule.id, dragTotalOffsetY, dragMovedPx)"),
        )
        assertFalse(
            "步数 × 单一步长这种换算不许再出现",
            sections.contains("dragMovedSteps"),
        )
    }
}
