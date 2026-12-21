package io.github.hypercopy.mail

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 邮件通知 → 立刻查一次收件箱这条接线。
 *
 * 以前通知里没有数字时会先过一道意图词表，认不出就整条丢掉，连轮询都不催；就算催了，
 * `requestPoll` 还会被亮屏那套 2–15 分钟冷却挡回去，而且挡掉时一行日志都不留。
 * 结果是「邮件已经到了、码就在里面，模块一声不响」，事后还没法从日志分辨原因。
 */
class MailNotificationPollWiringTest {

    private val source: String by lazy {
        File("src/main/java/io/github/hypercopy/mail/MailCodeNotificationListener.kt")
            .readText()
            .replace(Regex("""/\*.*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")
    }

    @Test
    fun 通知里没有数字时也必须催一次强查() {
        // 关键分支：body 没有数字 → 要么 OCR 认图，要么立刻催轮询，绝不能直接 return
        val branch = source.substringAfter("if (body.isEmpty() || body.none { it.isDigit() }) {")
            .substringBefore("len=")
        assertTrue("没有数字时没催轮询", branch.contains("requestPoll(this, urgent = true)"))
        assertTrue("没有数字时又按意图词提前返回了", !branch.contains("skipped"))
    }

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
