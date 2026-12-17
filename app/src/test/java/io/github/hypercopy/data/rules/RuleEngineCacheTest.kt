package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * 规则编译缓存的回归用例。
 *
 * 这里钉的是「缓存换批之后绝不返回上一批的结果」——这不是性能问题：返回错批等于
 * 拿别的规则的触发正则去匹配当前剪贴板内容，复制一条淘宝链接却跳去上一条规则对应的 App。
 */
class RuleEngineCacheTest {

    /**
     * 「只挑一条」的口径：和运行时、诊断页用的是同一个函数（[resolveRuleCandidates] 传 limit = 1）。
     * 早先这里另有一个 findRule 简化版，只按「启用 + 命中 + 已安装」取第一条，
     * 不认浏览器让位、也不认解析型规则提取不到捕获组时的退让，结论和实际执行的可能不一样。
     */
    private fun firstMatch(text: String, rules: List<RuleConfig>): RuleConfig? =
        resolveRuleCandidates(text, rules, null, limit = 1).firstOrNull()?.rule

    private fun rule(name: String, pattern: String, packageName: String) = RuleConfig(
        name = name,
        matchRegex = pattern,
        parameterRegex = "",
        target = RuleTarget(type = RuleTargetType.Url, template = "\${input}", packageName = packageName),
    )

    private val taobao = rule("淘宝短链", "e\\.cn/.+", "com.taobao.taobao")
    private val jd = rule("京东短链", "3\\.cn/.+", "com.jingdong.app.mall")

    @Test
    fun compiledResultsFollowRequestedList() {
        val first = listOf(taobao)
        val second = listOf(jd)

        assertSame("同一实例应直接复用编译结果", compileRules(first), compileRules(first))
        assertEquals(listOf(taobao), compileRules(first).map { it.rule })
        assertEquals(listOf(jd), compileRules(second).map { it.rule })
    }

    @Test
    fun cachedBatchNeverLeaksIntoNextBatch() {
        val taobaoLink = "https://e.cn/AbCdEf"
        val jdLink = "https://3.cn/1aBcDe"

        assertEquals(taobao, firstMatch(taobaoLink, listOf(taobao)))
        // 换成京东规则后，淘宝链接必须立刻变成「没有规则命中」，而不是沿用上一条
        assertNull(firstMatch(taobaoLink, listOf(jd)))
        assertEquals(jd, firstMatch(jdLink, listOf(jd)))
    }

    @Test
    fun sameContentNewInstanceStillWorks() {
        // 仓库每次读规则都新建列表：内容一样、实例不同，不能因为「看着一样」就返回空或旧结果
        assertEquals(listOf(jd), compileRules(listOf(jd)).map { it.rule })
        assertEquals(listOf(jd), compileRules(listOf(jd)).map { it.rule })
    }

    @Test
    fun invalidTriggerRegexNeverMatches() {
        val broken = rule("坏正则", "e\\.cn/([", "com.taobao.taobao")
        assertEquals(null, firstMatch("https://e.cn/AbCdEf", listOf(broken)))
    }

    @Test
    fun disabledRuleIsSkipped() {
        val disabled = taobao.copy(enabled = false)
        assertEquals(null, firstMatch("https://e.cn/AbCdEf", listOf(disabled)))
    }
}