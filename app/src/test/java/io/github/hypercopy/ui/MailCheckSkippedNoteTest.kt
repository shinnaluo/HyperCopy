package io.github.hypercopy.ui

import io.github.hypercopy.mail.MailCodePoller
import io.github.hypercopy.ui.pages.mailcode.checkSkippedNoteRes
import io.github.hypercopy.ui.pages.mailcode.manualCheckNoteRes
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「立即检查」没跑起来的那三种情形，现在会各自说一句。
 *
 * 以前 `pollNow` 返回 Unit：开关关着、账号没配齐、已经有一轮在跑，三种都直接 return，
 * 界面上和「跑完了但没新码」完全一样——用户点一下只看见转圈闪一下就没了。
 */
class MailCheckSkippedNoteTest {

    @Test
    fun `关着和没配齐各有一句说明，跑起来与在跑则不需要`() {
        val off = checkSkippedNoteRes(MailCodePoller.MailPollResult.SkippedOff)
        val noAccount = checkSkippedNoteRes(MailCodePoller.MailPollResult.SkippedNoAccount)
        assertNotNull("开关关着要说清楚，不然点了没反应", off)
        assertNotNull("账号没配齐也要说清楚", noAccount)
        assertTrue("两句话不能是同一句", off != noAccount)
        assertNull("跑起来了由状态卡说话", checkSkippedNoteRes(MailCodePoller.MailPollResult.Ran))
        assertNull("在跑的那一轮已经等了，不用再补一句", checkSkippedNoteRes(MailCodePoller.MailPollResult.SkippedBusy))
    }

    @Test
    fun `pollNow 的每条提前返回都带得出原因`() {
        val file = File("src/main/java/io/github/hypercopy/mail/MailCodePoller.kt")
        if (!file.exists()) return
        val text = file.readText()
        // 三个提前返回 + 正常跑完，各自都挂了枚举，不能退回成裸 return
        listOf(
            "return MailPollResult.SkippedBusy",
            "return MailPollResult.SkippedOff",
            "return MailPollResult.SkippedNoAccount",
            "return MailPollResult.Ran",
        ).forEach { marker ->
            assertEquals("$marker 应当恰好出现一次", 1, text.split(marker).size - 1)
        }
        val start = text.indexOf("    fun pollNow(")
        assertTrue("找不到 pollNow", start >= 0)
        assertTrue(
            "pollNow 的签名要带返回类型",
            text.substring(start, start + 80).contains(": MailPollResult"),
        )
    }

    @Test
    fun `手动检查抛异常要留日志，不许静默当成跑完`() {
        val file = File("src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodePage.kt")
        if (!file.exists()) return
        val text = file.readText()
        val at = text.indexOf("MailCodePoller.pollNow(")
        assertTrue("页面上找不到手动检查", at >= 0)
        // 收信真抛了，getOrDefault 会把它扮成「跑完了」：界面看不出差别，只能靠日志
        val around = text.substring(at, minOf(text.length, at + 400))
        assertTrue(
            "手动检查这条路径的 runCatching 必须挂 onFailure 打日志（requestPoll 那条就是这么做的）",
            around.contains(".onFailure { HyperLog.d("),
        )
    }

    @Test
    fun `抛了异常和等超时也各有一句，不再扮成跑完`() {
        val failed = manualCheckNoteRes(null)
        val stillRunning = manualCheckNoteRes(MailCodePoller.MailPollResult.SkippedBusy, stillRunning = true)
        assertNotNull("收信抛异常时不能什么都不说，界面看着像跑完了", failed)
        assertNotNull("等满 15 秒还没收工，读到的仍是上一轮结论，要说一句", stillRunning)
        assertTrue("两句说的是两件事", failed != stillRunning)
        assertNull(
            "在跑但那轮在等的时间内收工了：刷新就读到真结论，不用补话",
            manualCheckNoteRes(MailCodePoller.MailPollResult.SkippedBusy, stillRunning = false),
        )
        assertNull("跑起来了由状态卡说话", manualCheckNoteRes(MailCodePoller.MailPollResult.Ran))
    }

    @Test
    fun `页面不再把异常当成跑完`() {
        val file = File("src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodePage.kt")
        if (!file.exists()) return
        val text = file.readText()
        val at = text.indexOf("MailCodePoller.pollNow(")
        assertTrue("页面上找不到手动检查", at >= 0)
        val around = text.substring(at, minOf(text.length, at + 400)).lines()
            .filterNot { it.trimStart().startsWith("//") }
            .joinToString("\n")
        assertTrue(
            "getOrDefault(Ran) 会把抛异常扮成「跑完了」，换成 getOrNull 交给 manualCheckNoteRes 判",
            !around.contains("getOrDefault(MailCodePoller.MailPollResult.Ran)"),
        )
        assertTrue(
            "这一下的提示统一由 manualCheckNoteRes 算",
            text.contains("manualCheckNoteRes(result, stillRunning)"),
        )
    }
}
