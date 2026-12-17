package io.github.hypercopy.ui.pages.rules

import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleTarget
import io.github.hypercopy.data.rules.RuleTargetType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 搜索 / 快筛在多选态下还生不生效。
 *
 * 多选态一旦把搜索也跳过，勾一条就整页变回全部分类的规则，「全选」也跟着从
 * 「选搜索结果」变成「选整个分类」；但「启用 / 停用」两档必须让位，否则刚停用的
 * 那条当场消失，勾选框跟着跳。
 */
class VisibleRulesTest {

    private fun rule(id: String, name: String, enabled: Boolean = true) = RuleConfig(
        id = id,
        name = name,
        enabled = enabled,
        matchRegex = "a",
        parameterRegex = "",
        target = RuleTarget(type = RuleTargetType.Url, template = "app://$id", packageName = "pkg.$id"),
        groupKey = "g",
        priority = 1,
    )

    private val rules = listOf(
        rule("t1", "淘宝短链"),
        rule("t2", "淘宝口令"),
        rule("n1", "网盘云取", enabled = false),
    )

    private fun show(
        search: String = "",
        filter: RuleQuickFilter = RuleQuickFilter.All,
        batchMode: Boolean = false,
        conflicts: Set<String> = emptySet(),
    ) = visibleRules(rules, search, filter, batchMode, conflicts) { null }.map { it.id }

    @Test
    fun searchStillAppliesWhileSelecting() {
        assertEquals(listOf("t1", "t2"), show(search = "淘宝", batchMode = true))
    }

    @Test
    fun duplicateFilterStillAppliesWhileSelecting() {
        assertEquals(listOf("n1"), show(filter = RuleQuickFilter.Duplicated, batchMode = true, conflicts = setOf("n1")))
    }

    @Test
    fun enabledFilterIsRelaxedWhileSelecting() {
        assertEquals(listOf("t1", "t2", "n1"), show(filter = RuleQuickFilter.Disabled, batchMode = true))
        assertEquals(listOf("t1", "t2", "n1"), show(filter = RuleQuickFilter.Enabled, batchMode = true))
    }

    @Test
    fun disabledFilterWorksOutsideSelection() {
        assertEquals(listOf("n1"), show(filter = RuleQuickFilter.Disabled))
        assertEquals(listOf("t1", "t2"), show(filter = RuleQuickFilter.Enabled))
    }

    @Test
    fun emptyListBlamesTheSearchNotTheCategory() {
        assertEquals(RuleEmptyReason.Filtered, emptyReason("淘宝没有这个词", RuleQuickFilter.All))
        assertEquals(RuleEmptyReason.NoRules, emptyReason("   ", RuleQuickFilter.All))
        assertEquals(RuleEmptyReason.Filtered, emptyReason("", RuleQuickFilter.Disabled))
    }

    @Test
    fun selectAllCoversOnlyTheSearchResult() {
        val visible = show(search = "网盘", batchMode = true)
        assertEquals(listOf("n1"), visible)
    }
}
