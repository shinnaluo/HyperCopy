package io.github.hypercopy.mail

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「未配置」和「换了账号」这两条路都要把结论时间一起清掉。
 *
 * 状态和它的时间是成对写的（`persistMailStatus` 的 KDoc 就写着这一点）：只写状态不清时间，
 * 页面上那行 `statusAt > 0 && !statusReady` 的补充说明就会把「未配置」当成一个刚出的结论显示成
 * 「未配置 · 刚刚」。同一个「没账号可用」以前在轮询里写当下时间、在清空地址/授权码时写 0，
 * 界面上就长两个样。
 */
class MailStatusResetTest {

    private fun read(path: String): String? {
        val file = File(path)
        if (!file.exists()) return null
        return file.readText()
    }

    @Test
    fun `轮询发现没配齐时连时间一起清零`() {
        val text = read("src/main/java/io/github/hypercopy/mail/MailCodePoller.kt") ?: return
        assertEquals(
            "未配置这条只该有一处写，且要带 0L",
            1,
            text.split("persistMailStatus(Config.MAIL_STATUS_NONE, 0L)").size - 1,
        )
        assertTrue(
            "别再退回不带时间的写法：那会写进当下时间，页面多出一行「未配置 · 刚刚」",
            !text.contains("persistMailStatus(Config.MAIL_STATUS_NONE)"),
        )
    }

    @Test
    fun `改地址和改授权码都要把结论归零`() {
        val text = read("src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodePage.kt") ?: return
        assertEquals(
            "改地址、改授权码各一处",
            2,
            text.split("persistMailStatus(Config.MAIL_STATUS_NONE, 0L)").size - 1,
        )
        assertEquals("两处都要把界面上的状态和它的时间一起归零", 2, text.split("statusAt = 0L").size - 1)
        // 写盘归零了、界面没归零，卡片会一直挂着上一个账号的判定，直到下次离开再回来
        listOf("persistMailQqAddress(address)", "persistMailQqAuthCode(code)").forEach { writer ->
            val at = text.indexOf(writer)
            assertTrue("找不到 $writer", at > 0)
            val around = text.substring(maxOf(0, at - 400), at)
            assertTrue("$writer 之前应当把 status 和 statusAt 一起归零", around.contains("statusAt = 0L"))
        }
    }
}
