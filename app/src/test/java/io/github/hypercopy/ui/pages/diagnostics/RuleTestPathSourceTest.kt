package io.github.hypercopy.ui.pages.diagnostics

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 诊断页通用测试的「链接」那一档，必须走运行时那条选规则的路。
 *
 * 这里以前另有一个简化版（取第一条「启用 + 命中 + 已安装」的规则），和真实链路有两处结论不同：
 * 通用浏览器兜底规则本来要让位给专属 App（淘宝短链只给淘宝），解析型规则提取不到捕获组时
 * 本来要继续往下退让。简化版会把这两条都报成「命中」，用户照着诊断结论排查，
 * 排查的其实是另一条路。所以直接对着源码守一句：只许调 [resolveRuleCandidates]，
 * 而且要把「哪些包算通用浏览器」传进去。
 *
 * 读不到源文件时（不在模块目录下跑）直接跳过，不让它变成一条假失败。
 */
class RuleTestPathSourceTest {

    private val file = File("src/main/java/io/github/hypercopy/ui/pages/diagnostics/RuleTestSection.kt")

    @Test
    fun `链接档走运行时同一个选规则函数`() {
        if (!file.exists()) return
        val source = file.readText()
        assertTrue(
            "诊断页的链接档必须调用 resolveRuleCandidates()，和 ClipboardTextHandler 同一套判定",
            source.contains("resolveRuleCandidates("),
        )
        assertFalse(
            "不要再退回「取第一条命中」的简化写法：它不认浏览器让位和提取失败退让",
            source.contains("findRule("),
        )
    }

    @Test
    fun `浏览器兜底的判定要传进去`() {
        if (!file.exists()) return
        val source = file.readText()
        assertTrue(
            "必须传 isGenericBrowser，否则浏览器兜底规则会被当成专属命中的结论报出来",
            source.contains("isGenericBrowser"),
        )
        assertTrue(
            "浏览器判定要和运行时用同一份实现（SystemLinkHandler.isGenericWebPackage）",
            source.contains("isGenericWebPackage"),
        )
    }
}
