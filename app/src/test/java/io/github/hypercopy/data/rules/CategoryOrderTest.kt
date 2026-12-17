package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * 拖动重排只动它自己那一类，别把别的分类跟着挪位；也认得出「拖了等于没拖」。
 */
class CategoryOrderTest {

    private fun rule(id: String, category: RuleCategory) = RuleConfig(
        id = id,
        name = id,
        category = category,
        matchRegex = "a",
        parameterRegex = "",
        target = RuleTarget(type = RuleTargetType.Url, template = "app://$id", packageName = "pkg.$id"),
        groupKey = "g",
        priority = 1,
    )

    private val link = setOf(RuleCategory.Link)

    @Test
    fun reordersOnlyTheSelectedCategory() {
        val rules = listOf(rule("l1", RuleCategory.Link), rule("s1", RuleCategory.Text), rule("l2", RuleCategory.Link))
        val ordered = applyCategoryOrder(rules, link, listOf("l2", "l1"))
        assertEquals(listOf("l2", "s1", "l1"), ordered.map { it.id })
    }

    @Test
    fun unchangedOrderReturnsTheSameList() {
        val rules = listOf(rule("l1", RuleCategory.Link), rule("l2", RuleCategory.Link))
        val ordered = applyCategoryOrder(rules, link, listOf("l1", "l2"))
        assertSame(rules, ordered)
    }

    @Test
    fun duplicateIdsDoNotSwallowOtherRules() {
        val rules = listOf(rule("l1", RuleCategory.Link), rule("l2", RuleCategory.Link), rule("l3", RuleCategory.Link))
        val ordered = applyCategoryOrder(rules, link, listOf("l3", "l3", "l1"))
        assertEquals(listOf("l3", "l1", "l2"), ordered.map { it.id })
    }

    @Test
    fun unknownIdsAreIgnored() {
        val rules = listOf(rule("l1", RuleCategory.Link), rule("l2", RuleCategory.Link))
        val ordered = applyCategoryOrder(rules, link, listOf("gone", "l2", "l1"))
        assertEquals(listOf("l2", "l1"), ordered.map { it.id })
    }
}
