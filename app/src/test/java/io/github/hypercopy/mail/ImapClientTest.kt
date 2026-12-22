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
    fun decodesNamedAndHexEntities() {
        // 真实邮件里 `&mdash;` 常夹在「验证码 — 123456」中间，`&#x2014;` 是它的十六进制写法。
        // 正文走 base64：生产环境是从 socket 按字节读、再按 charset 译码的，
        // 直接把中文字符串塞进 8bit 邮件里会变成问号，测不出真东西
        val message = ImapClient.parse(
            htmlMailQuotedPrintable("<p>验证码 &mdash; &#x2014; <b>739201</b></p><p>&hellip;</p>"),
            9L,
        )
        assertEquals("验证码 — — 739201 …", message?.body)
    }

    /**
     * 和真实邮件一致：正文 quoted-printable，字节是 UTF-8。
     *
     * 不用 base64 是因为单测里 `android.util.Base64` 只返回默认值（null），
     * 而 QP 解码是纯 Kotlin 的，能真正走一遍生产路径。
     */
    @Test
    fun decodesBase64ChineseBody() {
        // base64 是中文邮件最常见的编码；这条同时覆盖「base64 → UTF-8 → 去标签 → 实体」整条链路
        val base64 = java.util.Base64.getMimeEncoder()
            .encodeToString("<p>您的验证码是 <b>551203</b> &mdash; 5 分钟内有效</p>".toByteArray(Charsets.UTF_8))
        val raw = "Subject: test\r\n" +
            "Content-Type: text/html; charset=utf-8\r\n" +
            "Content-Transfer-Encoding: base64\r\n" +
            "\r\n" +
            base64
        assertEquals("您的验证码是 551203 — 5 分钟内有效", ImapClient.parse(raw, 10L)?.body)
    }

    /**
     * 国产通知邮件里常见的一种：正文是 GBK，`Content-Type` 里干脆不写 charset。
     *
     * 这种必须靠 gb18030 兜底，否则「验证码」三个字变成乱码，关键词认不出来、码也提不到
     * （数字是 ASCII，乱码里照样在，所以取到的会是半截信息或干脆跳过这封）。
     */
    @Test
    fun fallsBackToGb18030WhenCharsetMissing() {
        val text = "您的验证码是 615204，5 分钟内有效"
        val body = java.util.Base64.getMimeEncoder()
            .encodeToString(text.toByteArray(java.nio.charset.Charset.forName("gb18030")))
        val raw = "Subject: test\r\n" +
            "Content-Type: text/plain\r\n" +
            "Content-Transfer-Encoding: base64\r\n" +
            "\r\n" +
            body
        assertEquals(text, ImapClient.parse(raw, 11L)?.body)
    }

    /**
     * 折行的主题要按 RFC 5322 展开：去掉 CRLF、把折行处那段空白留成一个空格。
     *
     * 以前是首尾直接相接，「Your verification」接上「 code is」就成了「verificationcode」，
     * 主题里的关键词整段认不出来——而主题是要拼进提码文本的。
     */
    @Test
    fun unfoldsFoldedSubjectWithSpace() {
        val raw = "Subject: Your verification\r\n code is 615204\r\n" +
            "Content-Type: text/plain; charset=utf-8\r\n" +
            "Content-Transfer-Encoding: 8bit\r\n" +
            "\r\n" +
            "body 1"
        assertEquals("Your verification code is 615204", ImapClient.parse(raw, 13L)?.subject)
    }

    /** 配套的另一半：相邻两个编码词之间的空白按 RFC 2047 不算字符，不能平白多出空格。 */
    @Test
    fun joinsAdjacentEncodedWordsWithoutSpace() {
        val first = java.util.Base64.getEncoder().encodeToString("您的验证码是".toByteArray(Charsets.UTF_8))
        val second = java.util.Base64.getEncoder().encodeToString("615204".toByteArray(Charsets.UTF_8))
        val raw = "Subject: =?UTF-8?B?$first?=\r\n =?UTF-8?B?$second?=\r\n" +
            "Content-Type: text/plain; charset=utf-8\r\n" +
            "Content-Transfer-Encoding: 8bit\r\n" +
            "\r\n" +
            "body 1"
        assertEquals("您的验证码是615204", ImapClient.parse(raw, 14L)?.subject)
    }

    /** 同一段分支的另一侧：没写 charset 但正文确实是 UTF-8 时不能被 gb18030 抢走。 */
    @Test
    fun keepsUtf8WhenCharsetMissing() {
        val text = "您的验证码是 615204"
        val body = java.util.Base64.getMimeEncoder()
            .encodeToString(text.toByteArray(Charsets.UTF_8))
        val raw = "Subject: test\r\n" +
            "Content-Type: text/plain\r\n" +
            "Content-Transfer-Encoding: base64\r\n" +
            "\r\n" +
            body
        assertEquals(text, ImapClient.parse(raw, 12L)?.body)
    }

    private fun htmlMailQuotedPrintable(html: String): String {
        val body = html.toByteArray(Charsets.UTF_8).joinToString("") { byte ->
            val value = byte.toInt() and 0xFF
            if (value in 0x20..0x7E && value != 0x3D) value.toChar().toString()
            else "=%02X".format(value)
        }
        return "Subject: test\r\n" +
            "Content-Type: text/html; charset=utf-8\r\n" +
            "Content-Transfer-Encoding: quoted-printable\r\n" +
            "\r\n" +
            body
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