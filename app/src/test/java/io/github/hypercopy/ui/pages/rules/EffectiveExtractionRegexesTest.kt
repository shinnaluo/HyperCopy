package io.github.hypercopy.ui.pages.rules

import io.github.hypercopy.data.rules.TemplateIssueReason
import io.github.hypercopy.data.rules.templateIssues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「会存进规则的取码正则」与「模板占位符体检」必须用同一份口径。
 *
 * 以前体检拿的是编辑器里的原始行数：多留一行空的，体检就以为有第二条正则，
 * `${r2}` 明明取不到值也不报警（拼出缺参数的链接）；反过来所有行都空着时，
 * 体检不知道保存时会补默认 `.*(.+).*`，`${r1_1}` 又被误报成序号超范围。
 */
class EffectiveExtractionRegexesTest {

    @Test
    fun `不用提取时没有正则`() {
        assertTrue(effectiveExtractionRegexes(listOf("(a)"), usesExtraction = false).isEmpty())
    }

    @Test
    fun `空白行被丢掉`() {
        assertEquals(listOf("(a)", "(b)"), effectiveExtractionRegexes(listOf("(a)", "  ", "(b)"), true))
    }

    @Test
    fun `一行不剩时补默认正则`() {
        assertEquals(listOf(".*(.+).*"), effectiveExtractionRegexes(listOf("", "   "), true))
    }

    @Test
    fun `多留一行空行不该让 r2 蒙混过关`() {
        val saved = effectiveExtractionRegexes(listOf("""(\w+)""", ""), true)
        val issues = templateIssues("https://x.com/\${r2}", saved)
        assertEquals(1, issues.size)
        assertEquals(TemplateIssueReason.OutOfRange, issues.first().reason)
    }

    @Test
    fun `全部留空时 r1_1 不该被误报`() {
        val saved = effectiveExtractionRegexes(listOf(""), true)
        assertTrue(templateIssues("https://x.com/\${r1_1}", saved).isEmpty())
    }
}
