package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 用户主动送过来的那一次，App 名单不许挡。
 *
 * 名单是给被动监听用的（「我在这个应用里复制东西，别自作主张」）。系统菜单的两条入口
 * ——文本选择（`ACTION_PROCESS_TEXT`）和分享面板（`ACTION_SEND`）——性质完全不同：
 * 用户亲手点了「HyperCopy」，这时候再拿名单去挡，就是「我点了它，它装没看见」。
 * 白名单模式下尤其致命：名单里没这个应用，菜单项就永远点不出反应。
 *
 * 这里不测行为（要跑 Activity），只钉住三件事别被改回去：
 * 1. `handle` 带 `userInitiated` 开关，且名单判断被它短接；
 * 2. 系统菜单入口传的是 `true`；
 * 3. 清单里确实挂了 PROCESS_TEXT 与 SEND 两个 text/plain 过滤器，且该 Activity 是导出的。
 */
class UserInitiatedEntryTest {

    private fun read(path: String): String? {
        val file = File(path)
        return if (file.exists()) file.readText() else null
    }

    @Test
    fun `名单判断被 userInitiated 短接`() {
        val text = read("src/main/java/io/github/hypercopy/clipboard/handling/ClipboardTextHandler.kt") ?: return
        assertTrue("handle 不再接受 userInitiated", text.contains("userInitiated: Boolean = false"))
        assertTrue(
            "名单判断没有受 userInitiated 控制",
            text.contains("!userInitiated && shouldSkipByAppList("),
        )
    }

    @Test
    fun `系统菜单入口按主动处理走`() {
        val text = read(
            "src/main/java/io/github/hypercopy/clipboard/handling/QuickEntryActivity.kt",
        ) ?: return
        assertTrue("入口没有声明 userInitiated", text.contains("userInitiated = true"))
        assertTrue("没有处理 PROCESS_TEXT", text.contains("Intent.ACTION_PROCESS_TEXT"))
        assertTrue("没有读取分享文本", text.contains("Intent.EXTRA_TEXT"))
        assertFalse("取完文字还在主线程里跑规则匹配", text.contains("ClipboardTextHandler.handle(applicationContext, text, source)"))
    }

    @Test
    fun `清单挂了系统菜单的两个过滤器`() {
        val text = read("src/main/AndroidManifest.xml") ?: return
        val start = text.indexOf(".clipboard.handling.QuickEntryActivity")
        assertTrue("清单里找不到 QuickEntryActivity", start >= 0)
        val block = text.substring(start, minOf(text.length, start + 1200))
        assertTrue("缺 PROCESS_TEXT 过滤器", block.contains("android.intent.action.PROCESS_TEXT"))
        assertTrue("缺 SEND 过滤器", block.contains("android.intent.action.SEND"))
        assertTrue("必须是 text/plain", block.contains("""android:mimeType="text/plain""""))
        assertTrue("不导出的话系统菜单不会出现这一项", block.contains("""android:exported="true""""))
    }
}
