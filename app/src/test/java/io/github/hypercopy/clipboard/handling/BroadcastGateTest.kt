package io.github.hypercopy.clipboard.handling

import io.github.hypercopy.Config
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 入口闸门的三条边界。
 *
 * 长度上限以前在这里写死 8KB，而 hook 与处理侧都是 16KB，中间那段文本会被静默丢掉；
 * 现在三方共用一个常量，这里顺带把边界钉住，免得再各写一套。
 */
class BroadcastGateTest {

    @Test
    fun `正好到达上限的文本收下`() {
        val text = "a".repeat(Config.CLIPBOARD_TEXT_MAX_LENGTH)
        assertTrue(BroadcastGate.shouldAccept("limit-ok", text, 1_000L))
    }

    @Test
    fun `超过上限一个字符就丢`() {
        val text = "a".repeat(Config.CLIPBOARD_TEXT_MAX_LENGTH + 1)
        assertFalse(BroadcastGate.shouldAccept("limit-over", text, 1_000L))
    }

    @Test
    fun `同一来源一秒内只认一条`() {
        assertTrue(BroadcastGate.shouldAccept("throttle", "第一条", 10_000L))
        assertFalse(BroadcastGate.shouldAccept("throttle", "第二条", 10_400L))
        assertTrue(BroadcastGate.shouldAccept("throttle", "第三条", 11_000L))
    }

    @Test
    fun `不同来源各自计数`() {
        assertTrue(BroadcastGate.shouldAccept("source-a", "x", 20_000L))
        assertTrue(BroadcastGate.shouldAccept("source-b", "x", 20_100L))
    }

    @Test
    fun `来源超过追踪上限后最早的那条被挤掉`() {
        // 先占满 16 个来源
        repeat(16) { index ->
            assertTrue(BroadcastGate.shouldAccept("lru-$index", "x", 30_000L))
        }
        // 第 17 个来源进来，最早的 lru-0 被淘汰
        assertTrue(BroadcastGate.shouldAccept("lru-16", "x", 30_000L))
        // 还在表里的 lru-1 仍然受限流约束
        assertFalse(BroadcastGate.shouldAccept("lru-1", "x", 30_100L))
        // lru-0 的记录已被挤掉，1 秒内再来一条也会被放行
        assertTrue(BroadcastGate.shouldAccept("lru-0", "x", 30_100L))
    }

    @Test
    fun `时间往回跳不会把来源永久锁死`() {
        // 墙钟被往回调：差值变负。以前只判 `< MIN_INTERVAL`，负值恒成立 → 这个来源一直被限流，
        // 剪贴板监听整段时间失效，日志里只说「被限流」
        assertTrue(BroadcastGate.shouldAccept("clock-back", "x", 50_000L))
        assertTrue(BroadcastGate.shouldAccept("clock-back", "y", 20_000L))
    }

    @Test
    fun `入口限流读单调时钟`() {
        val file = java.io.File("src/main/java/io/github/hypercopy/clipboard/handling/ClipboardTextReceiver.kt")
        if (!file.exists()) return
        val source = file.readText()
        assertTrue(
            "入口限流必须用 SystemClock.elapsedRealtime()，墙钟回跳会让来源一直被限流",
            source.contains("BroadcastGate.shouldAccept(source, text, SystemClock.elapsedRealtime())"),
        )
    }
}
