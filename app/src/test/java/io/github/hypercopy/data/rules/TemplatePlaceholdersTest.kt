package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemplatePlaceholdersTest {
    @Test
    fun `内置变量与合法序号都不报`() {
        val issues = templateIssues(
            template = "https://x.com/s/\${r1}?pwd=\${code}&u=\${r2_1}&raw=\${raw:input}",
            extractionRegexes = listOf("""/s/(\w+)""", """id=(\d+)"""),
        )
        assertTrue(issues.isEmpty())
    }

    @Test
    fun `变量名拼错要报不认识`() {
        val issues = templateIssues("https://x.com/\${urll}", listOf("""(a)"""))
        assertEquals(listOf(TemplateIssue("urll", TemplateIssueReason.UnknownKey)), issues)
    }

    @Test
    fun `引用不存在的提取序号要报越界`() {
        val issues = templateIssues("https://x.com/\${r2}", listOf("""(a)"""))
        assertEquals(listOf(TemplateIssue("r2", TemplateIssueReason.OutOfRange)), issues)
    }

    @Test
    fun `组号超过实际捕获组数要报越界`() {
        // 第一条正则只有一个组，${r1_2} 永远取不到
        val issues = templateIssues("https://x.com/\${r1_2}", listOf("""abc(\w+)"""))
        assertEquals(listOf(TemplateIssue("r1_2", TemplateIssueReason.OutOfRange)), issues)
    }

    @Test
    fun `正则编译不过时不误报组号`() {
        val issues = templateIssues("https://x.com/\${r1_9}", listOf("""(unclosed"""))
        assertTrue(issues.isEmpty())
    }

    @Test
    fun `老键按累加组数判定上下界`() {
        // 两条正则各一组：${p1}、${p2} 取得到，${p3} 取不到
        val ok = templateIssues("https://x.com/\${p1}/\${p2}", listOf("""(a)""", """(b)"""))
        assertTrue(ok.isEmpty())
        val bad = templateIssues("https://x.com/\${p3}", listOf("""(a)""", """(b)"""))
        assertEquals(listOf(TemplateIssue("p3", TemplateIssueReason.OutOfRange)), bad)
    }

    @Test
    fun `正则编译不过时老键也不误报`() {
        // 第一条正则写不通，总组数就不知道了：以前按 0 累加，${p2} 会被误报越界，
        // 用户照着提示去改模板，改完还是取不到——提示本身就是错的
        val issues = templateIssues(
            "https://x.com/\${p2}",
            listOf("""(unclosed""", """(b)"""),
        )
        assertTrue(issues.isEmpty())
    }

    @Test
    fun `同一个占位符重复出现只报一次`() {
        val issues = templateIssues("\${bad}/a/\${bad}", emptyList())
        assertEquals(listOf(TemplateIssue("bad", TemplateIssueReason.UnknownKey)), issues)
    }

    @Test
    fun `序号位数多到溢出时按越界报而不是崩`() {
        // `${r99999999999}` 手输模板就能打出来，toInt 会抛 NumberFormatException——
        // 编辑器里输一行字就闪退，比报个「越界」难受得多
        val issues = templateIssues(
            "https://x.com/\${r99999999999}/\${r99999999999_1}/\${p99999999999}",
            listOf("""(a)"""),
        )
        assertEquals(3, issues.size)
        assertTrue(issues.all { it.reason == TemplateIssueReason.OutOfRange })
    }
}
