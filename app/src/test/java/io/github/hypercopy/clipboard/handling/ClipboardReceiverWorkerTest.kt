package io.github.hypercopy.clipboard.handling

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 入口广播只许交给一条常驻工作线程。
 *
 * 以前每条广播 `Thread(...).start()` 新建一个线程：连着复制几条就建几个，而且入口限流是
 * 按来源算的，两条来自不同来源的广播会真的并发跑进 `ClipboardTextHandler`——那里面的
 * 「上一条文本」「按使用次数排好的规则」都是普通字段，并发下既可能重复发一条通知，
 * 也让规则白白重排两遍。
 */
class ClipboardReceiverWorkerTest {

    private val path = "src/main/java/io/github/hypercopy/clipboard/handling/ClipboardTextReceiver.kt"

    private fun source(): String? = File(path).takeIf { it.exists() }?.readText()

    @Test
    fun `广播处理走单线程执行器 不再每次新建线程`() {
        val text = source() ?: return
        // 从 newSingleThreadExecutor 换成 Scheduled 版，还是同一条常驻线程，
        // 只是多了「延后几毫秒再跑」的能力：透明 Activity 那条路要等窗口先退场
        assertTrue("应当用单线程执行器", text.contains("Executors.newSingleThreadScheduledExecutor"))
        assertTrue("线程名要能一眼认出是剪贴板入口", text.contains("HyperCopy-ClipboardReceiver"))
        assertFalse("不要再每条广播新建 Thread", text.contains("}, \"HyperCopy-ClipboardReceiver\").start()"))
    }

    @Test
    fun `收到即记录也放在工作线程里`() {
        val text = source() ?: return
        val body = text.substringAfter("override fun onReceive(")
        val recordIndex = body.indexOf("ClipboardEventProbe.record(")
        val submitIndex = body.indexOf("worker.execute")
        assertTrue("探针记录不能留在广播主线程", submitIndex in 0 until recordIndex)
    }

    @Test
    fun `透明 Activity 的处理不落在主线程`() {
        val text = File("src/main/java/io/github/hypercopy/clipboard/handling/ClipboardFloatingActivity.kt")
            .readText()
        assertFalse(
            "规则匹配不能再 postDelayed 到主 Looper：读盘 + 解 JSON + 正则 + PackageManager IPC 都在里面",
            text.contains("Looper.getMainLooper()"),
        )
        assertTrue("应当排到工作线程上", text.contains("ClipboardTextReceiver.postDelayed"))
        assertTrue("延迟本身要保留", text.contains("HANDLE_AFTER_FINISH_DELAY_MILLIS"))
    }
}
