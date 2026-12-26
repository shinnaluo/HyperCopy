package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 报告里必须先说「短信提取开没开、有没有短信权限」。
 *
 * 这份报告的用途是「验证码收不到」的自证：拦截、填入、邮箱三条链路都写了，唯独总开关没写。
 * 总开关关着的时候，`SmsIntake` 直接返回、后面的拦截判断和提取全都不执行——报告里却还在
 * 细数「拦截没开启、填入没开启」，等于在解释一件根本没发生的事。权限又是另一种：开关开着、
 * `RECEIVE_SMS` 没给，症状和关掉一模一样，处理办法却完全不同。
 */
class DiagnosticsReportSmsSwitchSourceTest {

    private fun source(path: String): String =
        File("src/main/java/io/github/hypercopy/$path").takeIf { it.exists() }?.readText().orEmpty()

    private val page = source("ui/pages/diagnostics/DiagnosticsPage.kt")
    private val detail = source("ui/pages/diagnostics/DiagnosticsDetailCards.kt")
    private val intake = source("sms/SmsIntake.kt")

    @Test
    fun `总开关关掉时整条链都不处理`() {
        // 这条前提变了，报告里那句「收到短信也不会取码」就该重写
        assertTrue(intake.contains("readSmsCodeEnabled()"))
    }

    @Test
    fun `报告里有短信提取这一行，三个分支都在`() {
        listOf(
            "smsCodeEnabled: Boolean",
            "smsPermissionGranted: Boolean",
        ).forEach { assertTrue("buildReportText 缺少参数：$it", page.contains(it)) }
        listOf(
            "R.string.diagnostics_report_sms_off",
            "R.string.diagnostics_report_sms_no_permission",
            "R.string.diagnostics_report_sms_on",
        ).forEach { assertTrue("报告缺少分支：$it", page.contains(it)) }
    }

    @Test
    fun `这一行排在拦截和填入之前`() {
        // 总开关关着时后面几行都是空谈，摆法就是结论的顺序
        val sms = page.indexOf("R.string.diagnostics_report_sms_off")
        val block = page.indexOf("R.string.diagnostics_report_block_off")
        val fill = page.indexOf("R.string.diagnostics_report_fill_off")
        assertTrue("短信提取这行要先于拦截", sms in 0 until block)
        assertTrue("短信提取这行要先于填入", sms in 0 until fill)
    }

    @Test
    fun `调用处真的去读了开关和权限`() {
        listOf(
            "settings.readSmsCodeEnabled()",
            "android.Manifest.permission.RECEIVE_SMS",
            "smsCodeEnabled = smsOn",
            "smsPermissionGranted = smsPermission",
        ).forEach { assertTrue("调用处没有 $it", detail.contains(it)) }
    }
}
