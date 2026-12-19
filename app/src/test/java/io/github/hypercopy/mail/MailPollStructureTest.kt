package io.github.hypercopy.mail

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `pollNow` 只管「开关/账号/排下一轮/收信」，收信箱那一批的处理搬到了 `handleMessages`。
 *
 * 以前这两件事叠在一起：`when` 里的 `Messages` 分支自己就有一百来行，最深处缩进到十几层，
 * 想找「游标在哪儿写回」得一路数格子。
 */
class MailPollStructureTest {

    private fun source(): String? {
        val file = File("src/main/java/io/github/hypercopy/mail/MailCodePoller.kt")
        if (!file.exists()) return null
        return file.readText()
    }

    @Test
    fun `pollNow 不再自己派发`() {
        val text = source() ?: return
        val start = text.indexOf("    fun pollNow(")
        val end = text.indexOf("    private fun handleMessages(")
        assertTrue("找不到 pollNow", start >= 0)
        assertTrue("找不到 handleMessages", end > start)
        val body = text.substring(start, end)
        assertTrue("派发应当留在 handleMessages 里", !body.contains("SmsCodeDispatcher.dispatchMail"))
        // 一轮只排一次闹钟：开跑前排过（armed = true）之后 finally 里别再排第二遍，
        // 每次 setAndAllowWhileIdle 都是一次闹钟 IPC，排两遍只是把刚设好的时间往后推几秒
        assertTrue("开跑前排完要记下来", body.contains("armed = true"))
        assertTrue("finally 里只在没排过时补排", body.contains("if (!armed) schedule(app)"))
        assertEquals("pollNow 里排闹钟只能有两处：开跑前一处 + finally 的兜底一处", 2, body.split("schedule(app)").size - 1)
        assertTrue("这一批的处理应当整体交给 handleMessages", body.contains("handleMessages(app, settings, outcome)"))
    }

    @Test
    fun `handleMessages 负责派发与游标写回`() {
        val text = source() ?: return
        val start = text.indexOf("    private fun handleMessages(")
        assertTrue(start >= 0)
        val body = text.substring(start)
        assertTrue(body.contains("SmsCodeDispatcher.dispatchMail"))
        assertTrue(body.contains("settings.persistMailLastUid(maxUid)"))
        assertTrue(body.contains("settings.persistMailUidValidity(outcome.uidValidity)"))
    }
}
