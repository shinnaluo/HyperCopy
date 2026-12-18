package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * 删分组之后，组内规则的 `groupKey` 必须真的清掉。
 *
 * 以前只删分组表，规则上还留着指向已删分组的 key：列表看着是「其他」，
 * 但那个组一旦被重建（恢复备份、重新导入分组表），规则会自己跳回去。
 */
class GroupDetachTest {

    private fun rule(id: String, groupKey: String?) = RuleConfig(
        id = id,
        name = id,
        matchRegex = "x",
        parameterRegex = "",
        target = RuleTarget(type = RuleTargetType.Url, template = "", packageName = "com.example"),
        groupKey = groupKey,
    )

    @Test
    fun `组内规则清掉 key`() {
        val rules = listOf(rule("a", "netdisk.baidu"), rule("b", "netdisk.baidu"))
        val detached = detachGroupKey(rules, "netdisk.baidu")
        detached.forEach { assertNull(it.groupKey) }
        assertEquals(listOf("a", "b"), detached.map { it.id })
    }

    @Test
    fun `别的组和未分组的规则不动`() {
        val other = rule("c", "netdisk.quark")
        val ungrouped = rule("d", null)
        val detached = detachGroupKey(listOf(rule("a", "netdisk.baidu"), other, ungrouped), "netdisk.baidu")
        assertEquals("netdisk.quark", detached[1].groupKey)
        assertNull(detached[2].groupKey)
        // 没有命中的对象应原样返回同一个实例，避免无谓的重建
        assertSame(other, detached[1])
        assertSame(ungrouped, detached[2])
    }

    @Test
    fun `空分组 id 不动任何规则`() {
        val rules = listOf(rule("a", "netdisk.baidu"), rule("b", null))
        assertSame(rules, detachGroupKey(rules, ""))
        assertSame(rules, detachGroupKey(rules, "   "))
    }

    @Test
    fun `其它字段保持不变`() {
        val source = RuleConfig(
            id = "a",
            name = "百度网盘",
            groupKey = "netdisk.baidu",
            matchRegex = "pan\\.baidu\\.com",
            parameterRegex = "",
            target = RuleTarget(type = RuleTargetType.Url, template = "", packageName = "com.baidu.netdisk"),
            enabled = false,
        )
        val detached = detachGroupKey(listOf(source), "netdisk.baidu").single()
        assertNull(detached.groupKey)
        assertEquals(source.copy(groupKey = null), detached)
    }
}
