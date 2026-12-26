package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 规则库体检要查全三条正则：触发、提取、参数。
 *
 * 以前只查触发正则：提取正则或参数正则写坏时，触发照样命中，但捕获组拿不到，
 * 表现成「点了没反应」「跳到首页」；这类规则在体检里一直显示正常，只有重新导入一次
 * 才会被拦下来。这里盯住这一点。
 */
class RuleAuditTest {

    private val installed = setOf("com.example.app")

    private fun rule(
        matchRegex: String = "^magnet:\\?xt=urn:btih:([A-Za-z0-9]+)$",
        extraction: List<String> = emptyList(),
        parameterRegex: String = "",
        template: String = "https://115.com/?url=\${1}",
    ) = RuleConfig(
        name = "115 磁力",
        matchRegex = matchRegex,
        extractionRegexes = extraction,
        parameterRegex = parameterRegex,
        target = RuleTarget(
            type = RuleTargetType.Url,
            template = template,
            packageName = "com.example.app",
        ),
    )

    @Test
    fun `提取正则写坏要报出来`() {
        val issues = auditRules(listOf(rule(extraction = listOf("(["))), installed)
        assertEquals(1, issues.size)
        assertEquals(RuleAuditKind.PatternInvalid, issues.first().kind)
        assertEquals("([", issues.first().detail)
    }

    @Test
    fun `参数正则写坏也要报出来`() {
        val issues = auditRules(listOf(rule(parameterRegex = "a(")), installed)
        assertEquals(1, issues.size)
        assertEquals(RuleAuditKind.PatternInvalid, issues.first().kind)
        assertEquals("a(", issues.first().detail)
    }

    @Test
    fun `正则都正常时不报问题`() {
        val healthy = rule(
            extraction = listOf("btih:([A-Za-z0-9]+)"),
            parameterRegex = "xt=([^&]+)",
        )
        assertTrue(auditRules(listOf(healthy), installed).isEmpty())
    }

    @Test
    fun `停用的规则不进体检`() {
        val disabled = rule(extraction = listOf("([")).copy(enabled = false)
        assertTrue(auditRules(listOf(disabled), installed).isEmpty())
    }

    @Test
    fun `触发正则坏了只报一条不重复报提取正则`() {
        val both = rule(matchRegex = "^magnet:([", extraction = listOf("(["))
        val issues = auditRules(listOf(both), installed)
        assertEquals(1, issues.size)
        assertEquals("^magnet:([", issues.first().detail)
    }
}
