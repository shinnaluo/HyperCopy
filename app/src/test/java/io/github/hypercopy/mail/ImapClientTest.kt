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
}