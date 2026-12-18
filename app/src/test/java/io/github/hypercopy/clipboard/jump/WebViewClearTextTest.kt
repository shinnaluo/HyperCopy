package io.github.hypercopy.clipboard.jump

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WebView 类跳转要等网页解析完才清剪贴板，那时 `lastTriggerText` 可能已经被下一次复制改掉了。
 *
 * 以前这条路清空时不带原文，靠 `launchAfterClipboardClear` 的默认值去取 `lastTriggerText`：
 * 解析慢一点、用户中间又复制了东西，比对基准就变成了新复制的内容——要么该清的不清，
 * 要么把用户刚复制的那条给清了。现在原文从 `submit`/`confirm` 一路透传到解析器。
 */
class WebViewClearTextTest {

    private fun source(path: String): String? {
        val file = File(path)
        return if (file.exists()) file.readText() else null
    }

    @Test
    fun `解析器两处清空都带这次触发的原文`() {
        val text = source("src/main/java/io/github/hypercopy/clipboard/jump/HeadlessWebViewResolver.kt") ?: return
        val calls = Regex("""launchAfterClipboardClear\(([\s\S]*?)\)\s*\{""").findAll(text).toList()
        assertEquals(2, calls.size)
        calls.forEach { match ->
            assertTrue(
                "清空前必须带上 expectedText：${match.value}",
                match.groupValues[1].contains("expectedText"),
            )
        }
    }

    @Test
    fun `preload 与 resolveAndLaunch 都把原文收进来`() {
        val text = source("src/main/java/io/github/hypercopy/clipboard/jump/HeadlessWebViewResolver.kt") ?: return
        // 两个入口参数都有 expectedText 形参，两个内部类都存下来
        assertEquals(2, Regex("""expectedText: String = """").findAll(text).count())
        assertEquals(2, Regex("""private val expectedText: String""").findAll(text).count())
        // 全程透传：不能只有形参、内部不接
        assertTrue(Regex("""Resolver\(\s*\n\s*context(\.applicationContext)?,""").findAll(text).count() >= 2)
    }

    @Test
    fun `协调器给 WebView 入口都传了原文`() {
        val text = source("src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt") ?: return
        // 预建解析与确认后的解析，两条入口都要带 sourceText
        assertTrue(text.contains("expectedText = sourceText"))
        assertTrue(text.contains("entry.sourceText,"))
        // 直接跳转那条路不许再依赖可变的 lastTriggerText 做比对基准
        val launchBody = text.substringAfter("private fun launch(")
        assertTrue(!launchBody.substringBefore("private fun postNotification").contains("lastTriggerText"))
    }
}
