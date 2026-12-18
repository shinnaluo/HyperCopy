package io.github.hypercopy.data.rules

import org.junit.Assert.assertSame
import org.junit.Test

/**
 * 规则重排不该让正则重新编译。
 *
 * 「按使用次数排序」每次都重建列表（`ArrayList`），如果编译缓存只认「列表实例」，
 * 那么每跳一次、下一次复制就整库重编一遍正则——几十毫秒的固定开销正好压在
 * 「复制完等岛弹出来」这条路上。缓存按规则实例记之后，重排只是换了个容器。
 */
class RuleCompileCacheTest {

    private fun rule(id: String, trigger: String) = RuleConfig(
        id = id,
        name = id,
        matchRegex = trigger,
        parameterRegex = "",
        target = RuleTarget(type = RuleTargetType.Url, template = "https://example.com/{input}", packageName = "com.example"),
    )

    @Test
    fun `重排后的新列表复用同一条规则的编译结果`() {
        val first = rule("a", "a\\.example")
        val second = rule("b", "b\\.example")
        val compiledA = compileRules(listOf(first, second)).associateBy { it.rule.id }
        // 同样的实例、换成新列表（就是 orderRulesByUsage 干的事）
        val compiledB = compileRules(listOf(second, first)).associateBy { it.rule.id }
        assertSame(compiledA.getValue("a"), compiledB.getValue("a"))
        assertSame(compiledA.getValue("b"), compiledB.getValue("b"))
    }

    @Test
    fun `规则被改动后是新实例 要重新编译`() {
        val before = rule("a", "a\\.example")
        val first = compileRules(listOf(before)).single()
        val after = before.copy(matchRegex = "b\\.example")
        val second = compileRules(listOf(after)).single()
        // 新实例走新编译，命中语义跟着变
        assertSame(after, second.rule)
        assert(first !== second)
    }
}
