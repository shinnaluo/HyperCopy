package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 报告里必须能看出「短信是不是被拦截规则吞了」。
 *
 * 拦截和验证码是同一条入口上的前后两步（`SmsIntake.handle`）：命中规则且动作是「不处理」时
 * 直接 `return false`，后面的验证码提取整个不执行。所以用户拿一份「验证码收不到」的诊断报告
 * 来问时，报告里若只有填入和邮箱两条链路，第一嫌疑（拦截规则）连一个字都没有，
 * 只能反过来问「你是不是配了拦截」。
 */
class DiagnosticsReportBlockSourceTest {

    private fun source(path: String): String =
        File("src/main/java/io/github/hypercopy/$path").takeIf { it.exists() }?.readText().orEmpty()

    private val page = source("ui/pages/diagnostics/DiagnosticsPage.kt")
    private val detail = source("ui/pages/diagnostics/DiagnosticsDetailCards.kt")
    private val intake = source("sms/SmsIntake.kt")

    @Test
    fun `拦截确实会掐断验证码提取`() {
        // 这条前提变了（比如拦截改成只打标记不再 return false），报告的这行结论就该重写
        assertTrue(intake.contains("if (hit.action == BlockAction.Skip)"))
        assertTrue(intake.contains("return false"))
    }

    @Test
    fun `报告里有拦截这一行`() {
        listOf(
            "smsBlockEnabled: Boolean",
            "smsBlockRules: Int",
            "smsBlockLastAt: Long",
        ).forEach { assertTrue("buildReportText 缺少参数：$it", page.contains(it)) }
        listOf(
            "R.string.diagnostics_report_block_off",
            "R.string.diagnostics_report_block_on",
            "R.string.diagnostics_report_block_never",
        ).forEach { assertTrue("报告缺少分支：$it", page.contains(it)) }
    }

    @Test
    fun `调用处真的把拦截状态传进去了`() {
        listOf(
            "SmsBlockRepository(context).read()",
            "smsBlockEnabled = blockConfig?.enabled ?: false",
            "smsBlockRules = blockConfig?.rules?.size ?: 0",
            "smsBlockLastAt = blockLastAt",
            "EventKind.Block",
        ).forEach { assertTrue("调用处没有传 $it", detail.contains(it)) }
    }
}
