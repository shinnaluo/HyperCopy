package io.github.hypercopy.clipboard.monitor

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Shizuku 模式下，剪贴板是靠 logcat 读出来的，读取线程只有一个。
 *
 * 拉起透明 Activity 要 fork 一个 shell（还可能先跑 dumpsys window），几百毫秒到一秒多，
 * 超时上限 3 秒。这段以前直接跑在那个读取线程上：fork 没返回，后面的剪贴板日志一条都读
 * 不到——用户连着复制两条链接，第二条要等第一条 fork 结束才被发现，再叠上它自己那次 fork。
 *
 * 所以 `request` 只许做「要不要发」的判断，真正的拉起必须交给 [ClipboardFocusRequester]
 * 内部那条单线程队列。
 */
class ClipboardLaunchOffReaderTest {

    private fun body(source: String, signature: String): String {
        val start = source.indexOf(signature)
        if (start < 0) return ""
        val end = source.indexOf("\n    }", start)
        return if (end < 0) source.substring(start) else source.substring(start, end)
    }

    private fun source(): String? {
        val file = File("src/main/java/io/github/hypercopy/clipboard/monitor/ClipboardFocusRequester.kt")
        return if (file.exists()) file.readText() else null
    }

    @Test
    fun `拉起透明 Activity 不能在 logcat 读取线程上 fork`() {
        val source = source() ?: return
        val request = body(source, "fun request(context: Context) {")
        assertTrue("找不到 request，源码结构变了要同步这条测试", request.isNotEmpty())
        assertTrue(
            "request 里不许直接调 startByShizuku：它要 fork shell 并等退出，会卡住唯一的 logcat 读取线程",
            !request.contains("startByShizuku("),
        )
        assertTrue(
            "request 里不许直接 startActivity：拉起要交给 launchExecutor",
            !request.contains("startActivity("),
        )
        assertTrue(
            "request 必须把拉起派发到 launchExecutor",
            request.contains("launchExecutor.execute"),
        )
    }

    @Test
    fun `防抖判断要留在事件线程上`() {
        val source = source() ?: return
        val request = body(source, "fun request(context: Context) {")
        assertTrue("找不到 request", request.isNotEmpty())
        val debounceAt = request.indexOf("shouldRequestNow(")
        val dispatchAt = request.indexOf("launchExecutor.execute")
        assertTrue("request 里必须有 shouldRequestNow", debounceAt >= 0)
        assertTrue("request 里必须有 launchExecutor.execute", dispatchAt >= 0)
        assertTrue(
            "防抖要在派发之前判：放到队列里再判，短时间内连点会把队列塞满、逐个 fork",
            debounceAt < dispatchAt,
        )
    }

    @Test
    fun `拉起的实现仍然只有一份`() {
        val source = source() ?: return
        val start = body(source, "private fun startFloatingActivity(context: Context) {")
        assertTrue("找不到 startFloatingActivity，源码结构变了要同步这条测试", start.isNotEmpty())
        assertTrue("startFloatingActivity 里要调 startByShizuku", start.contains("startByShizuku("))
        assertTrue(
            "拉起时先试 Shizuku，不通再 startActivity 兜底",
            start.contains("startActivity("),
        )
    }
}
