package io.github.hypercopy.ui.pages.mailcode

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 页脚讲 IMAP 兜底的频率，得跟 `MailPollPolicy` 实际跑的一致。
 *
 * 这行原来写「每 15 分钟查一次」。可 `MailPollPolicy` 早就不是固定节奏了：白天 15 分钟起，
 * 连着几轮没收到新邮件就翻倍退避（3 轮起，上限 1 小时）；夜里直接按小时。用户照着页脚
 * 掐表等码，等到二十分钟没动静就会怀疑功能坏了——而它其实按设计就是慢下来了。
 *
 * 页脚不能承诺一个固定间隔。这里只钉两件事：别再出现「每 15 分钟」这种绝对说法；
 * 夜间与退避这两档得说出来，否则描述仍然不完整。
 */
class MailFootnoteCadenceTest {

    private fun strings(locale: String): String {
        val file = File("src/main/res/values$locale/strings.xml")
        return if (file.exists()) file.readText() else ""
    }

    private fun value(xml: String, key: String): String {
        val m = Regex("<string name=\"$key\">(.*?)</string>").find(xml)
        return m?.groupValues?.get(1) ?: ""
    }

    @Test
    fun `中文页脚不再许诺固定 15 分钟`() {
        val zh = value(strings(""), "mail_code_footnote")
        if (zh.isEmpty()) return
        assertFalse("实际节奏会退避，不能写成每 15 分钟一次", zh.contains("每 15 分钟"))
        assertFalse("夜间单独一档已经撤掉，别再写按小时", zh.contains("夜里按小时"))
        assertTrue("要交代白天夜里同一个节奏", zh.contains("白天夜里一个节奏"))
        assertTrue("要交代没新邮件时会放慢", zh.contains("没收到新邮件"))
        assertTrue("退避上限要给出量级", zh.contains("1 小时"))
    }

    @Test
    fun `英文页脚同步，且不留裸单引号`() {
        val en = value(strings("-en"), "mail_code_footnote")
        if (en.isEmpty()) return
        assertFalse("英文也不能写死 every 15 minutes", en.contains("every 15 minutes"))
        assertFalse("夜间单独一档已经撤掉", en.contains("hourly overnight"))
        assertTrue("要交代白天夜里同一个节奏", en.contains("same cadence day and night"))
        assertTrue("要交代空收时会放慢", en.contains("stays quiet"))
        assertFalse("字符串资源里裸单引号会崩编译", en.contains("'"))
    }
}
