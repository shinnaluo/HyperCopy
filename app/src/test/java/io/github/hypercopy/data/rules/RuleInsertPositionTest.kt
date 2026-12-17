package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 新规则落在数组的什么位置。
 *
 * 这是「界面标的优先级」和「实际第一个跳谁」能不能对上的一环：直接追加到整库末尾的话，
 * 同一组的规则在数组里不再相邻，「同层按使用频率排序」只认相邻段，新规则就永远不参与排序。
 */
class RuleInsertPositionTest {

    private fun rule(id: String, groupKey: String?, priority: Int = 1) = RuleConfig(
        id = id,
        name = id,
        matchRegex = "a",
        parameterRegex = "",
        target = RuleTarget(type = RuleTargetType.Url, template = "app://$id", packageName = "pkg.$id"),
        groupKey = groupKey,
        priority = priority,
    )

    @Test
    fun insertsAfterTheLastRuleOfTheSameGroup() {
        val rules = listOf(rule("net1", "netdisk"), rule("tb1", "taobao"), rule("net2", "netdisk"))
        val merged = insertIntoGroup(rules, rule("new", "netdisk"))
        assertEquals(listOf("net1", "tb1", "net2", "new"), merged.map { it.id })
    }

    @Test
    fun unknownGroupIsAppended() {
        val rules = listOf(rule("a", "netdisk"), rule("b", "taobao"))
        val merged = insertIntoGroup(rules, rule("c", "fresh"))
        assertEquals(listOf("a", "b", "c"), merged.map { it.id })
    }

    @Test
    fun ruleWithoutGroupIsAppended() {
        val rules = listOf(rule("a", "netdisk"))
        val merged = insertIntoGroup(rules, rule("b", null))
        assertEquals(listOf("a", "b"), merged.map { it.id })
    }

    @Test
    fun otherRulesKeepTheirOrder() {
        val rules = listOf(rule("a", "g1"), rule("b", "g1"), rule("c", "g2"), rule("d", "g1"))
        val merged = insertIntoGroup(rules, rule("x", "g1"))
        assertEquals(listOf("a", "b", "c", "d", "x"), merged.map { it.id })
    }
}
