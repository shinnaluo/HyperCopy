package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 覆盖已有规则时，开关状态沿用本地那份。
 *
 * `enabled` 是唯一纯属用户意愿的字段：他手动关掉某条规则（跳错了、暂时不想用），
 * 之后导入规则包 / 下载云端规则本意是拿新内容，不该让被关掉的规则自己复活。
 */
class ImportKeepEnabledTest {

    private fun rule(
        id: String = "r1",
        name: String = "淘宝",
        enabled: Boolean = true,
        template: String = "https://a.example/{input}",
        matchRegex: String = "https?://a\\.example/.*",
    ) = RuleConfig(
        id = id,
        name = name,
        enabled = enabled,
        matchRegex = matchRegex,
        parameterRegex = "",
        target = RuleTarget(type = RuleTargetType.Url, template = template, packageName = "com.taobao"),
        createdAt = 0L,
    )

    @Test
    fun `本地停用，导入后仍然停用`() {
        val local = rule(enabled = false)
        val incoming = rule(template = "https://b.example/{input}")
        val merged = RuleTransfer.keepLocalEnabled(incoming, local)
        assertFalse(merged.enabled)
        // 内容仍然是新的那份
        assertEquals("https://b.example/{input}", merged.target.template)
    }

    @Test
    fun `本地启用，包里写停用也不改本地`() {
        val merged = RuleTransfer.keepLocalEnabled(rule(enabled = false), rule(enabled = true))
        assertTrue(merged.enabled)
    }

    @Test
    fun `开关本来就一致时原样返回新规则`() {
        val local = rule()
        val incoming = rule(template = "https://c.example/{input}")
        val merged = RuleTransfer.keepLocalEnabled(incoming, local)
        assertEquals(incoming, merged)
    }

    @Test
    fun `导入计数与真实结果同口径`() {
        val local = rule(enabled = false)
        val plan = RuleImportPlan(rules = listOf(rule(template = "https://x.example/{input}")), skipped = emptyList())
        val counted = RuleTransfer.countImport(plan, listOf(local))
        // 内容确实变了：算 1 条覆盖
        assertEquals(1, counted.updated)
        assertEquals(0, counted.added)
    }

    @Test
    fun `只差开关时算作没变化`() {
        val local = rule(enabled = false)
        val plan = RuleImportPlan(rules = listOf(rule(enabled = true)), skipped = emptyList())
        val counted = RuleTransfer.countImport(plan, listOf(local))
        assertEquals(0, counted.updated)
        assertEquals(1, counted.unchanged)
    }
}
