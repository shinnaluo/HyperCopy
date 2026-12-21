package io.github.hypercopy.mail

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 邮件通知 → 立刻查一次收件箱这条接线。
 *
 * 这条线踩过三次坑：早先是过一道窄意图词，认不出就整条丢掉，码明明到了模块却一声不响；
 * 后来改成不管什么邮件都催一轮「查一次 + 连查 5 次」，促销、发货、账单一样触发；
 * 再后来按主题宽词表判，但把发件人一起拼进去匹配，等于放水（发件人叫「XX 验证中心」的营销
 * 邮件全放行）。现在分三档：强信号（主题明写验证码）立刻查 + 可动 OCR；弱信号（登录 / 安全
 * 提醒）只查不吃配额上限；其余等 15 分钟的定时轮询。
 */
class MailNotificationPollWiringTest {

    private val source: String by lazy {
        File("src/main/java/io/github/hypercopy/mail/MailCodeNotificationListener.kt")
            .readText()
            .replace(Regex("""/\*.*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")
    }

    @Test
    fun 分支按三档判定而不是一个大杂烩词表() {
        val branch = branch()
        assertTrue("没有走三档判定", branch.contains("MailIntent.hintOf"))
        assertTrue("没有强信号分支", branch.contains("MailHint.Strong"))
        assertTrue("没有弱信号分支", branch.contains("MailHint.Weak"))
        assertTrue("没有跳过分支", branch.contains("MailHint.None"))
    }

    @Test
    fun 强信号立刻催查询() {
        val strong = branch().substringAfter("MailHint.Strong ->").substringBefore("MailHint.Weak ->")
        assertTrue("强信号没催轮询", strong.contains("requestPoll(this, urgent = true)"))
    }

    @Test
    fun 弱信号要先过配额才催查询() {
        val weak = branch().substringAfter("MailHint.Weak ->").substringBefore("MailHint.None ->")
        assertTrue("弱信号没过配额", weak.contains("claimWeakPoll()"))
        assertTrue("弱信号没催轮询", weak.contains("requestPoll(this, urgent = true)"))
        assertTrue(
            "配额判断必须在催轮询之前",
            weak.indexOf("claimWeakPoll()") < weak.indexOf("requestPoll(this, urgent = true)"),
        )
    }

    @Test
    fun 弱信号不触发OCR() {
        // OCR 贵：只有强信号才动 ML Kit，弱信号走收信看正文
        val weak = branch().substringAfter("MailHint.Weak ->").substringBefore("MailHint.None ->")
        assertTrue("弱信号不该碰 OCR", !weak.contains("tryImageThenPoll"))
    }

    @Test
    fun 主题与发件人分开取() {
        // 主题位（TEXT / BIG_TEXT）和发件人位（TITLE）不能拼成一条再判，否则发件人里的“验证”会放水
        assertTrue("没有单独取主题", source.contains("notificationSubject(notification)"))
        val subject = source.substringAfter("private fun notificationSubject(")
            .substringBefore("private fun notificationText(")
        assertTrue("主题位没读 BIG_TEXT", subject.contains("EXTRA_BIG_TEXT"))
        assertTrue("主题位不该读 TITLE", !subject.contains("EXTRA_TITLE"))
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
