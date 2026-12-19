package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 排序拖拽的步长得按「被拖的那张卡」算。
 *
 * 历史：整页只有一个 `ruleItemStepPx`，每条卡片量到高度都往上写，最后谁被量到就按谁算。
 * 而详情列表的卡片高度并不统一——有命中次数的规则多一行「命中 N 次」，比没有的高出一行。
 * 于是拖着一条高卡往上走，手指移过两行、列表只挪一行（或反过来）。
 * 另外卡片之间的间距是 `spacedBy(SpacingMd)` 给的，页面里却又写了一份 `12.dp` 去换算，
 * 改了间距不会有人提醒这份副本。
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

    @Test
    fun `步长按被拖那条自己的高度算`() {
        if (page.isEmpty()) return
        assertFalse(
            "整页共用一个 ruleItemStepPx 就是「最后量到的那张说了算」，卡片高度并不一致",
            page.contains("ruleItemStepPx"),
        )
        assertTrue(
            "拖拽步长要按规则 id 取各自测到的高度",
            page.contains("val ruleItemHeights = remember { mutableStateMapOf<String, Float>() }"),
        )
        assertTrue(
            "dragRule 里要按当前被拖的规则取高度",
            page.contains("ruleItemHeights[ruleId]?.takeIf { it > 0f }"),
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
            "拖拽位移只能减「被拖那条」的步长",
            sections.contains("dragTotalOffsetY - dragMovedSteps * draggedItemStepPx"),
        )
    }
}
