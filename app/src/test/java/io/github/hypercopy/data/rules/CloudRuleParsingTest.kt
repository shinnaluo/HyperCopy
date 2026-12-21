package io.github.hypercopy.data.rules

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * 云端规则解析后的最后一道门：没有匹配条件的规则不许当成功。
 *
 * 真 JSON 解析在单测里跑不起来（`org.json` 是空实现、构造器直接抛），所以这里直接对着
 * 解析产物断言；JSON 那一层只做源码接线检查。
 */
class CloudRuleParsingTest {

    private fun rule(
        matchRegex: String = "",
        triggerRegexes: List<String> = emptyList(),
    ) = RuleConfig(
        name = "夸克网盘",
        matchRegex = matchRegex,
        parameterRegex = "",
        triggerRegexes = triggerRegexes,
        target = RuleTarget(type = RuleTargetType.Url, template = "https://example.com"),
    )

    private fun assertParseFailed(rule: RuleConfig?) {
        try {
            usableCloudRule(rule)
            fail("应当报解析失败")
        } catch (e: CloudRuleException) {
            assertEquals(CloudRuleError.ParseFailed, e.error)
        }
    }

    @Test
    fun 解析结果为空报解析失败() = assertParseFailed(null)

    @Test
    fun 匹配正则和触发器都为空报解析失败() = assertParseFailed(rule())

    @Test
    fun 触发器里只有空白也算没有匹配条件() = assertParseFailed(rule(triggerRegexes = listOf("", "  ")))

    @Test
    fun 有匹配正则的规则放行() {
        val parsed = rule(matchRegex = """https?://pan\.quark\.cn/s/\w+""")
        assertSame(parsed, usableCloudRule(parsed))
    }

    @Test
    fun 只写触发器没写匹配正则的规则也放行() {
        val parsed = rule(triggerRegexes = listOf("""https://example\.com/\w+"""))
        assertSame(parsed, usableCloudRule(parsed))
    }

    @Test
    fun 两条下载路径都走带校验的解析() {
        val source = File("src/main/java/io/github/hypercopy/data/rules/CloudRulesRepository.kt")
            .readText()
            .replace(Regex("""/\*.*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")
        assertEquals(2, source.split("parseCloudRuleContent(raw)").size - 1)
        assertTrue(!source.contains("parseRuleContent"))
    }
}
