package io.github.hypercopy

import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleTarget
import io.github.hypercopy.data.rules.RuleTargetType
import io.github.hypercopy.ui.pages.rules.RuleAppCell
import io.github.hypercopy.ui.pages.rules.SelectionCorners
import io.github.hypercopy.ui.pages.rules.adjacentRowSelected
import io.github.hypercopy.ui.pages.rules.mergedRowCorners
import io.github.hypercopy.ui.pages.rules.selectionCorners
import io.github.hypercopy.ui.pages.rules.showsChildRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 连续选中的几行要拼成一个圆角矩形。
 *
 * 分组视图里「一个 App + 它展开的几条规则」经常整段一起选中。每行各自带 12dp 圆角时，
 * 接缝处上下两个圆角挤在一起会排出一串小凹口，蓝色选中块看起来像被咬过。
 * 只有整段的首行留上圆角、末行留下圆角，中间的行削平，整段才是一个干净的圆角矩形。
 */
class SelectionCornersTest {

    private fun rule(id: String) = RuleConfig(
        id = id,
        name = id,
        matchRegex = "x",
        parameterRegex = "",
        target = RuleTarget(type = RuleTargetType.Url, template = ""),
    )

    private fun cell(packageName: String, tier: Int, vararg ids: String) = RuleAppCell(
        packageName = packageName,
        label = packageName,
        rules = ids.map { rule(it) },
        tier = tier,
    )

    @Test
    fun `单独一条选中 两头都是圆的`() {
        assertEquals(SelectionCorners(top = true, bottom = true), selectionCorners(false, false))
    }

    @Test
    fun `连着下一条时下角削平`() {
        assertEquals(SelectionCorners(top = true, bottom = false), selectionCorners(false, true))
    }

    @Test
    fun `上一条也选中时上角削平`() {
        assertEquals(SelectionCorners(top = false, bottom = true), selectionCorners(true, false))
    }

    @Test
    fun `夹在中间的行两头都削平`() {
        assertEquals(SelectionCorners(top = false, bottom = false), selectionCorners(true, true))
    }

    @Test
    fun `合并行展开时下角只看第一条子规则`() {
        // 展开后紧贴在下面的是子规则，同一张卡里下一条候选在更下面，不该越过去连
        assertEquals(
            SelectionCorners(top = true, bottom = false),
            mergedRowCorners(
                previousSelected = false,
                nextSelected = false,
                expanded = true,
                firstChildSelected = true,
            ),
        )
        // 第一条子规则没选中：合并行和下面断开，下角要留圆
        assertEquals(
            SelectionCorners(top = true, bottom = true),
            mergedRowCorners(
                previousSelected = false,
                nextSelected = true,
                expanded = true,
                firstChildSelected = false,
            ),
        )
    }

    @Test
    fun `合并行折叠时下角看下一条候选`() {
        assertEquals(
            SelectionCorners(top = true, bottom = false),
            mergedRowCorners(
                previousSelected = false,
                nextSelected = true,
                expanded = false,
                firstChildSelected = false,
            ),
        )
        // 第一条子规则选着但没展开：看不见的行不能拿来连
        assertEquals(
            SelectionCorners(top = false, bottom = true),
            mergedRowCorners(
                previousSelected = true,
                nextSelected = false,
                expanded = false,
                firstChildSelected = true,
            ),
        )
    }

    @Test
    fun `展开的合并行被删到只剩一条规则时不再重复渲染`() {
        // 展开状态按「组 | 包名 | 层」记在页面里：在展开状态下把其中一条规则批量删掉之后，
        // 这个键还指着那一行，而它只剩一条规则了。照旧画子行，同一条规则会出现两遍
        // （合并行编号 1、子行编号 1.1），看着像规则重复。
        assertTrue(showsChildRows(expanded = true, ruleCount = 2))
        assertFalse(showsChildRows(expanded = true, ruleCount = 1))
        assertFalse(showsChildRows(expanded = false, ruleCount = 3))
        // 只剩一条规则时下面没有子行，下角要跟着同一张卡里的下一条候选走，不能削平
        assertEquals(
            SelectionCorners(top = true, bottom = false),
            mergedRowCorners(
                previousSelected = false,
                nextSelected = true,
                expanded = showsChildRows(expanded = true, ruleCount = 1),
                firstChildSelected = true,
            ),
        )
    }

    @Test
    fun `卡片边上的行不往下连`() {
        val cells = listOf(cell("a", 1, "r1"), cell("b", 1, "r2"))
        val selected = setOf("r1", "r2")
        assertFalse(adjacentRowSelected(cells, 0, -1, selected) { false })
        assertFalse(adjacentRowSelected(cells, 1, 1, selected) { false })
    }

    @Test
    fun `同一层相邻的两条候选连着`() {
        val cells = listOf(cell("a", 1, "r1"), cell("b", 1, "r2"))
        val selected = setOf("r1", "r2")
        assertTrue(adjacentRowSelected(cells, 1, -1, selected) { false })
        assertTrue(adjacentRowSelected(cells, 0, 1, selected) { false })
        // 只有一条选中，接缝处就是段落边界
        assertFalse(adjacentRowSelected(cells, 0, 1, setOf("r1")) { false })
    }

    @Test
    fun `跨优先级层不算相邻`() {
        // 中间隔着「第二优先级」小标题，两行的底色不能连成一整块
        val cells = listOf(cell("a", 1, "r1"), cell("b", 2, "r2"))
        val selected = setOf("r1", "r2")
        assertFalse(adjacentRowSelected(cells, 1, -1, selected) { false })
        assertFalse(adjacentRowSelected(cells, 0, 1, selected) { false })
    }

    @Test
    fun `往上看的是展开合并行的最后一条子规则`() {
        // 上一条候选展开了：紧贴在下面的是它的最后一条子规则，不是合并行本身
        val cells = listOf(cell("a", 1, "r1", "r2"), cell("b", 1, "r3"))
        assertTrue(adjacentRowSelected(cells, 1, -1, setOf("r2", "r3")) { it.packageName == "a" })
        assertFalse(adjacentRowSelected(cells, 1, -1, setOf("r1", "r3")) { it.packageName == "a" })
        // 没展开时看合并行自己：任意一条子规则选中都算
        assertTrue(adjacentRowSelected(cells, 1, -1, setOf("r1", "r3")) { false })
    }
}
