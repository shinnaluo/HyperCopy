package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 诊断报告要覆盖全部取码通道，不只短信那条。
 *
 * 邮箱验证码（通知监听 + IMAP 兜底）是独立的一条链路，出问题时用户复制出去的报告里
 * 如果只有「验证码填入」一行，对方分不清是开关关着、账号没配齐，还是授权码已经失效——
 * 这三种的处理办法完全不同。这条缺口不会报错，只是报告少一行，所以在源码上钉住。
 */
class DiagnosticsReportMailSourceTest {

    private fun source(path: String): String =
        File("src/main/java/io/github/hypercopy/$path").takeIf { it.exists() }?.readText().orEmpty()

    private val page = source("ui/pages/diagnostics/DiagnosticsPage.kt")
    private val detail = source("ui/pages/diagnostics/DiagnosticsDetailCards.kt")
    private val cards = source("ui/pages/diagnostics/DiagnosticsCards.kt")

    @Test
    fun `报告里带上邮箱验证码这条链路`() {
        listOf(
            "mailCodeEnabled: Boolean",
            "mailImapConfigured: Boolean",
            "mailStatus: String",
            "mailStatusAt: Long",
        ).forEach { assertTrue("buildReportText 缺少参数：$it", page.contains(it)) }
        listOf(
            "R.string.diagnostics_report_mail_off",
            "R.string.diagnostics_report_mail_unconfigured",
            "R.string.diagnostics_report_mail_on",
            "R.string.diagnostics_report_mail_never",
        ).forEach { assertTrue("报告缺少分支：$it", page.contains(it)) }
    }

    @Test
    fun `调用处真的把邮件状态传进去了`() {
        // 只加参数不传值的话，报告会永远写「邮箱验证码：关」，比不写更误导
        listOf(
            "mailCodeEnabled = mailOn",
            "mailImapConfigured = mailImap",
            "mailStatus = mailStatus",
            "mailStatusAt = mailStatusAt",
        ).forEach { assertTrue("调用处没有传 $it", detail.contains(it)) }
    }

    @Test
    fun `状态文案与邮箱验证码页共用一套`() {
        listOf(
            "Config.MAIL_STATUS_OK -> R.string.mail_code_progress_status_ok",
            "Config.MAIL_STATUS_AUTH -> R.string.mail_code_progress_status_auth",
            "Config.MAIL_STATUS_NETWORK -> R.string.mail_code_progress_status_network",
        ).forEach { assertTrue("mailStatusRes 缺少映射：$it", cards.contains(it)) }
    }
}
