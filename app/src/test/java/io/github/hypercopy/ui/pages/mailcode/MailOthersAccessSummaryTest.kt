package io.github.hypercopy.ui.pages.mailcode

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「其他邮箱」三行的摘要得跟着通知使用权走。
 *
 * 网易、Gmail、Outlook 这三家只走通知监听这条路（没有 IMAP 兜底）。通知使用权没给的时候，
 * 监听一条通知都收不到，这三家自然一条码也取不到；而三行摘要过去写死「走同一条通知监听，
 * 不用另外填账号」，等于在一件当下不成立的事上给用户打保票。
 *
 * Compose 不可单测，这里盯源码：形参在、两种文案各接一边、调用点把自己读到的状态传进来。
 */
class MailOthersAccessSummaryTest {

    private fun source(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private fun strings(locale: String): String = source("src/main/res/values$locale/strings.xml")

    private fun value(xml: String, key: String): String {
        val m = Regex("<string name=\"$key\">(.*?)</string>").find(xml)
        return m?.groupValues?.get(1) ?: ""
    }

    /** 只留 MailOthersCard 的函数体，免得把别的卡片的文案也算进来。 */
    private fun cardBody(): String {
        val text = source("src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodeCards.kt")
        val start = text.indexOf("internal fun MailOthersCard(")
        if (start < 0) return ""
        val end = text.indexOf("internal fun MailClientsCard(", start)
        if (end < 0) return ""
        return text.substring(start, end)
    }

    @Test
    fun `摘要按通知使用权二选一，不再写死一句`() {
        val body = cardBody()
        if (body.isEmpty()) return
        assertTrue("形参得带上通知使用权", body.contains("notificationGranted: Boolean"))
        assertTrue(
            "没授权时要换成「一条也收不到」那句",
            body.contains("R.string.mail_code_others_summary_no_access"),
        )
        assertTrue(
            "授权了还是原来那句",
            body.contains("R.string.mail_code_others_summary"),
        )
    }

    @Test
    fun `调用点把自己读到的通知使用权传进去`() {
        val page = source("src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodePage.kt")
        if (page.isEmpty()) return
        assertTrue(
            "MailOthersCard 必须显式传通知使用权，不能默认 true",
            page.contains("MailOthersCard(notificationGranted = info.notificationGranted)"),
        )
    }

    @Test
    fun `两条摘要各自说清当下的状态`() {
        val zhOk = value(strings(""), "mail_code_others_summary")
        val enOk = value(strings("-en"), "mail_code_others_summary")
        val zhNo = value(strings(""), "mail_code_others_summary_no_access")
        val enNo = value(strings("-en"), "mail_code_others_summary_no_access")
        assertTrue("两种语言都要有这条新文案", zhNo.isNotBlank() && enNo.isNotBlank())
        assertTrue("没授权那条要把后果说出来", zhNo.contains("收不到"))
        assertTrue("英文同理", enNo.contains("No notification access"))
        assertTrue("原来那条不该混进后果说明", !zhOk.contains("收不到") && !enOk.contains("No notification access"))
        assertTrue("英文串不许出现裸单引号", !enNo.contains("'") && !enOk.contains("'"))
    }
}
