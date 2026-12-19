package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导入备份只写了 SharedPreferences，光写值不够的设置得在 [applyDerivedSettings] 里重放一遍。
 *
 * 这条守卫钉住「邮箱验证码的兜底轮询」。它的开关和账号都存在 prefs 里，但真正让它跑起来的
 * 是一个单次闹钟（`MailCodePoller.schedule`）：导入时漏掉这一下，备份里配好的邮箱看着一切正常，
 * 实际上没有任何闹钟排着，要等到下次冷启动才有第一次检查。
 */
class ImportSideEffectReplayTest {

    private fun source(path: String): String? {
        val file = File(path)
        return if (file.exists()) file.readText().replace("\r\n", "\n") else null
    }

    /** 取出某个函数的整段源码（从这个函数的签名到下一个同缩进的 `private fun` / `}` 边界）。 */
    private fun functionBody(text: String, signature: String): String {
        val start = text.indexOf(signature)
        if (start < 0) return ""
        val tail = text.substring(start)
        val end = tail.indexOf("\n    private fun ", startIndex = 1)
        return if (end > 0) tail.substring(0, end) else tail
    }

    @Test
    fun `导入备份后要重排邮箱轮询的闹钟`() {
        val text = source("src/main/java/io/github/hypercopy/data/settings/SettingsRepository.kt") ?: return
        val body = functionBody(text, "fun applyDerivedSettings()")
        assertTrue("没找到 applyDerivedSettings，守卫失效了", body.isNotEmpty())
        assertTrue(
            "applyDerivedSettings 里没有再排邮箱轮询闹钟，导入备份后轮询不会启动",
            body.contains("MailCodePoller.schedule("),
        )
        // 原来就有的三项别被顺手删掉
        listOf(
            "applyDesktopIconComponent(",
            "syncLogLevelToLsposed(",
            "ClipboardMonitorController.onModeChanged(",
        ).forEach {
            assertTrue("applyDerivedSettings 丢了 $it", body.contains(it))
        }
    }

    @Test
    fun `轮询开关关着时要撤掉闹钟`() {
        val text = source("src/main/java/io/github/hypercopy/mail/MailCodePoller.kt") ?: return
        val body = functionBody(text, "fun schedule(context: Context)")
        assertTrue("没找到 MailCodePoller.schedule", body.isNotEmpty())
        // 关掉开关或账号没配齐时必须走 cancel：否则导入一份「关着轮询」的备份，
        // 旧闹钟还留着，到点照样去连 IMAP
        assertTrue("schedule 在关掉时没有撤闹钟", body.contains("cancel(app)"))
    }
}
