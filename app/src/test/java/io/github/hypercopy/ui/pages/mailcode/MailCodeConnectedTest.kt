package io.github.hypercopy.ui.pages.mailcode

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * QQ 邮箱卡头上的「已接入 / 未完成」。
 *
 * 以前这里写死「已接入」：什么都没配的机器上，卡片第一行说已接入，下面几行说没授权、没填授权码。
 */
class MailCodeConnectedTest {

    @Test
    fun `通知使用权有且邮件通知没被关就算接入`() {
        assertTrue(qqMailConnected(notificationGranted = true, qqMailBlocked = false, imapConfigured = false))
    }

    @Test
    fun `只有使用权但邮件通知被关、IMAP 也没配，不算接入`() {
        assertTrue(!qqMailConnected(notificationGranted = true, qqMailBlocked = true, imapConfigured = false))
    }

    @Test
    fun `没有使用权但 IMAP 配齐了，算接入`() {
        assertTrue(qqMailConnected(notificationGranted = false, qqMailBlocked = null, imapConfigured = true))
    }

    @Test
    fun `两条通道都没通不算接入`() {
        assertTrue(!qqMailConnected(notificationGranted = false, qqMailBlocked = null, imapConfigured = false))
    }

    @Test
    fun `卡头状态不再写死已接入`() {
        val file = File("src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodeCards.kt")
        if (!file.exists()) return
        val lines = file.readLines().filterNot { it.trimStart().startsWith("//") }
        val start = lines.indexOfFirst { it.contains("internal fun MailQqCard(") }
        assertTrue("找不到 MailQqCard", start >= 0)
        val end = lines.indexOfFirst { it.contains("internal fun MailProgressCard(") }
        assertTrue("找不到 MailProgressCard", end > start)
        val body = lines.subList(start, end).joinToString("\n")
        assertTrue("卡头要按 connected 分叉", body.contains("if (connected)"))
        assertTrue("未接入要有自己的文案", body.contains("R.string.mail_code_status_not_set"))
    }
}
