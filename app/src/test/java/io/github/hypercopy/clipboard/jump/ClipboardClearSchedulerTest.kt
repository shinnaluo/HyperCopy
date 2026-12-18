package io.github.hypercopy.clipboard.jump

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 清剪贴板这件事里，谁等、谁收回执不能用同一条线程。
 *
 * 这条路原先这么写：有序广播的回执 handler 传 `clearHandler`，然后**在 clearHandler 上**
 * 阻塞 `latch.await(500ms)` 等它。自己等自己的 looper：回执排在被阻塞的那条队列后面，
 * 永远轮不到执行，于是每次都等满 500ms 超时——明明在 system_server 里清成功了，日志还是
 * 「did not complete」，还要再退到 App 侧清一遍。点岛跳转因此每次固定慢半秒。
 */
class ClipboardClearSchedulerTest {

    private fun source(): String? {
        val file = File("src/main/java/io/github/hypercopy/clipboard/jump/ClipboardClearAfterJump.kt")
        return if (file.exists()) file.readText() else null
    }

    /** 从发广播到阻塞等待之间那一段，也就是这次调用的参数表；注释去掉再判，注释里会提到线程名。 */
    private fun broadcastCall(source: String): String {
        val start = source.indexOf("sendOrderedBroadcast(")
        if (start < 0) return ""
        val end = source.indexOf("latch.await", start)
        if (end < 0) return ""
        return source.substring(start, end)
            .lineSequence()
            .filterNot { it.trimStart().startsWith("//") }
            .joinToString("\n")
    }

    @Test
    fun `回执不许投到正在等待的那条线程`() {
        val source = source() ?: return
        val call = broadcastCall(source)
        assertTrue("找不到 sendOrderedBroadcast，源码结构变了要同步这条测试", call.isNotEmpty())
        assertTrue(
            "回执不能投到 clearHandler：那段代码正卡在 await 里，回执排到它自己后面只能等超时",
            !call.contains("clearHandler"),
        )
        assertTrue("回执接收者还在传 receiver", call.contains("receiver,"))
    }

    @Test
    fun `等待仍然留在后台线程上`() {
        val source = source() ?: return
        assertTrue(
            "主线程上等回执会卡界面：work 仍要派发到 clearHandler",
            source.contains("clearHandler.post(work)"),
        )
        assertTrue(
            "非主线程调用时仍然直接跑，不要多跳一次队",
            source.contains("work.run()"),
        )
    }
}
