package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 等就绪、等退出、稳定运行窗口这类「按时间算」的逻辑必须走单调时钟。
 *
 * 用墙钟的话，用户手动改时间或 NTP 回调一次就会算错：等待循环可能被拉长到几秒
 * （复制后岛迟迟不出来），稳定窗口也可能判不出「撑过 30 秒」（退避级别一直不清零）。
 * 同一类问题历史上在 BroadcastGate、跳转清空防抖、验证码通知上修过三次，这里钉住不再回退。
 */
class MonotonicWaitClockTest {

    @Test
    fun `断网会话等待用单调时钟`() {
        val source = read("src/main/java/io/github/hypercopy/clipboard/privileged/MiuiXmsfNetworkBlocker.kt")
        if (source.isEmpty()) return
        assertTrue("等待循环不该再用墙钟", !source.contains("currentTimeMillis"))
        assertTrue("应改用 elapsedRealtime", source.contains("SystemClock.elapsedRealtime()"))
    }

    @Test
    fun `监控稳定窗口用单调时钟`() {
        val source = read("src/main/java/io/github/hypercopy/clipboard/monitor/ShizukuClipboardMonitor.kt")
        if (source.isEmpty()) return
        assertTrue("稳定窗口不该再用墙钟", !source.contains("currentTimeMillis"))
        assertTrue("应改用 elapsedRealtime", source.contains("elapsedRealtime()"))
    }

    @Test
    fun `系统链接缓存用单调时钟`() {
        val source = read("src/main/java/io/github/hypercopy/clipboard/handling/SystemLinkHandler.kt")
        if (source.isEmpty()) return
        // URL → 处理它的包、通用浏览器集合这两份缓存都按时间过期。用墙钟的话，时间被回拨后
        // now - stampedAt 变负数，「负数 < TTL」恒成立，缓存永远不会过期：新装的 App 不被看见，
        // 换了默认浏览器也还往老地方送。判定统一走 withinWindow。
        assertTrue("缓存时效不该用墙钟", !source.contains("currentTimeMillis"))
        assertTrue("应改用 elapsedRealtime", source.contains("SystemClock.elapsedRealtime()"))
        assertTrue("时效判定应走 withinWindow", source.contains("withinWindow("))
    }

    private fun read(path: String): String {
        val file = File(path)
        if (!file.exists()) return ""
        return file.readText()
    }
}
