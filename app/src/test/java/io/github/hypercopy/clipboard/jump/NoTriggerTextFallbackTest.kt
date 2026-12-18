package io.github.hypercopy.clipboard.jump

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 清空剪贴板的比对基准只认「这次触发的原文」，不许再有全局兜底。
 *
 * `lastTriggerText` 是个可变字段：每次复制都覆盖它，而 WebView 类跳转要等网页解析完
 * 才回头清剪贴板，中间用户再复制一次，比对基准就变成了新内容——该清的不清，或者把用户
 * 刚复制的那条当成旧的清掉。v1.210 把原文透传到各条路之后，这个字段只剩一个没人用的默认值，
 * 留着就是下一次误用的入口。
 */
class NoTriggerTextFallbackTest {

    private fun coordinator(): String? {
        val file = File("src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt")
        return if (file.exists()) file.readText() else null
    }

    @Test
    fun `协调器里不再有全局兜底原文`() {
        val text = coordinator() ?: return
        assertTrue(
            "lastTriggerText 应当已经删掉了",
            !text.contains("lastTriggerText"),
        )
    }

    @Test
    fun `清空剪贴板必须显式给原文，不许留默认值`() {
        val text = coordinator() ?: return
        assertTrue(
            "launchAfterClipboardClear 的 expectedText 不能带默认值",
            !Regex("""expectedText: String = """).containsMatchIn(text),
        )
        // 每个调用点都要显式传原文（包装函数自己那一处定义不算）
        val calls = text.substringBefore("internal fun launchAfterClipboardClear(")
        val markers = Regex("""launchAfterClipboardClear\(""").findAll(calls).toList()
        assertTrue("至少要有跳转的调用点", markers.isNotEmpty())
        markers.forEach { m ->
            val snippet = calls.substring(m.range.last, minOf(calls.length, m.range.last + 160))
            assertTrue("调用点没把原文传进去：${snippet.take(80)}", snippet.contains("sourceText"))
        }
    }
}
