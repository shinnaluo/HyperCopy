package io.github.hypercopy.mail

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 邮件通知 → 立刻查一次收件箱这条接线。
 *
 * 这条线两头都踩过坑：早先是过一道窄意图词，认不出就整条丢掉，码明明到了模块却一声不响；
 * 后来改成不管什么邮件都催一轮「查一次 + 连查 5 次」，促销、发货、账单通知一样触发，
 * 一天几十封就几十轮白干的 IMAP 会话。现在按主题/正文的宽词表判：像发码才催收信，
 * 不像就等 15 分钟的定时轮询兜底（最坏晚一轮，不再有白拨）。
 */
class MailNotificationPollWiringTest {

    private val source: String by lazy {
        File("src/main/java/io/github/hypercopy/mail/MailCodeNotificationListener.kt")
            .readText()
            .replace(Regex("""/\*.*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")
    }

    @Test
    fun 像发码的通知才催强查() {
        // 关键分支：body 没有数字 → 先过宽词表，像发码才走「OCR 认图 / 催轮询」
        val branch = branch()
        assertTrue("没有数字时没过意图词门", branch.contains("MailIntent.shouldPoll"))
        assertTrue("命中后没催轮询", branch.contains("requestPoll(this, urgent = true)"))
    }

    @Test
    fun 不像发码的通知不催轮询() {
        // 促销、发货、账单通知同样「没有数字」，以前每条都催一轮收信
        val branch = branch()
        assertTrue("没有跳过分支", branch.contains("not code-like"))
        assertTrue(
            "跳过分支必须落在 requestPoll 之前",
            branch.indexOf("not code-like") < branch.indexOf("requestPoll(this, urgent = true)"),
        )
    }

    @Test
    fun 弱词只决定要不要收信不决定OCR() {
        // OCR 贵：只有强词命中才动 ML Kit；弱词命中的走收信看正文
        val branch = branch()
        assertTrue("OCR 门槛没有单独用强词", branch.contains("MailIntent.hasCodeIntent"))
    }

    private fun branch(): String = source
        .substringAfter("if (body.isEmpty() || body.none { it.isDigit() }) {")
        .substringBefore("len=")

    @Test
    fun 图片认不出码时也走强查() {
        val image = source.substringAfter("private fun tryImageThenPoll(")
            .substringBefore("private fun readPicture(")
        assertTrue(image.contains("requestPoll(this, urgent = true)"))
    }

    @Test
    fun 亮屏补查仍然走普通冷却() {
        assertEquals(
            "亮屏 / 解锁那条路不该绕过退避冷却",
            1,
            source.split("requestPoll(context)").size - 1,
        )
    }
}
