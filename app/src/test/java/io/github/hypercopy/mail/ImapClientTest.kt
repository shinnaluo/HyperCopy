package io.github.hypercopy.mail

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * HTML 正文去标签的回归测试。
 *
 * 这几条都来自真实踩坑：行内标签如果把文本切成两半，提取器要么认不出关键词，
 * 要么把一个验证码拆成两段，最后取到半截数字——比取不到更危险。
 */
class ImapClientTest {

    private fun htmlMail(html: String): String =
        "Subject: test\r\n" +
            "Content-Type: text/html; charset=utf-8\r\n" +
            "Content-Transfer-Encoding: 8bit\r\n" +
            "\r\n" +
            html

    @Test
    fun keepsInlineTaggedCodeInOnePiece() {
        val message = ImapClient.parse(htmlMail("Your verification code is <b>12</b><b>3456</b>"), 1L)
        assertEquals("Your verification code is 123456", message?.body)
    }

    @Test
    fun keepsKeywordSplitByInlineTags() {
        val message = ImapClient.parse(htmlMail("Your <span>veri</span>fication code is 482913"), 2L)
        assertEquals("Your verification code is 482913", message?.body)
    }

    @Test
    fun decodesNumericEntityBeforeDroppingZeroWidth() {
        val message = ImapClient.parse(htmlMail("Your code is 48&#8203;2913"), 3L)
        assertEquals("Your code is 482913", message?.body)
    }

    @Test
    fun keepsBlockTagsAsWordSeparators() {
        val message = ImapClient.parse(htmlMail("<p>Your code is</p><p>482913</p>"), 4L)
        assertEquals("Your code is 482913", message?.body)
    }

    @Test
    fun readsSentDateFromHeader() {
        // 2026-12-12 09:30 +0800 = 01:30Z。时区必须按头里的 +0800 算，
        // 否则新鲜度判断会整体偏 8 小时，把刚到的邮件误判成旧邮件
        val raw = mailWith(
            "Date: Sat, 12 Dec 2026 09:30:00 +0800",
            "Your verification code is 482913",
        )
        val message = ImapClient.parse(raw, 5L)
        assertEquals(1_797_039_000_000L, message?.sentAt)
    }

    @Test
    fun toleratesMissingOrUnknownDate() {
        val noDate = ImapClient.parse(mailWith(null, "Your code is 482913"), 6L)
        assertEquals(0L, noDate?.sentAt)
        val weird = ImapClient.parse(mailWith("Date: 昨天下午", "Your code is 482913"), 7L)
        assertEquals(0L, weird?.sentAt)
    }

    @Test
    fun readsAndDecodesSender() {
        // 发件人用来在活动记录里指认「是哪一封」，编码词必须解出来，否则用户看到一串 =?UTF-8?B?...
        val raw = mailWith(
            "From: =?UTF-8?B?QXBwbGU=?= <no_reply@email.apple.com>",
            "Your verification code is 482913",
        )
        assertEquals("Apple <no_reply@email.apple.com>", ImapClient.parse(raw, 8L)?.from)
    }

    @Test
    fun missingSenderBecomesEmpty() {
        assertEquals("", ImapClient.parse(mailWith(null, "Your code is 482913"), 9L)?.from)
    }

    private fun mailWith(dateHeader: String?, text: String): String {
        val head = buildString {
            append("Subject: test\r\n")
            if (dateHeader != null) append(dateHeader).append("\r\n")
            append("Content-Type: text/plain; charset=utf-8\r\n")
            append("Content-Transfer-Encoding: 8bit\r\n")
            append("\r\n")
        }
        return head + text
    }
}