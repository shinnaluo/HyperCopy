package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「一条规则都没命中」的记录只在一处拼装。
 *
 * 这个分支以前整个摊在 `handle()` 里：`if (resolved == null) { if (submitSystemLink) return;
 * if (looksLikeUrl) { ...两条 record(NoMatch) 夹着 return... } }`，三层嵌套、四个出口，
 * 读的时候得自己数。收成 `recordNoMatch()` 之后，`handle()` 只剩一句调用，两处未命中记录
 * （目标 App 没装 / 普通未命中）也必须在同一个函数里，免得以后又被人拆回主流程。
 */
class NoMatchSingleSourceTest {

    private fun source(): String? {
        val file = File("src/main/java/io/github/hypercopy/clipboard/handling/ClipboardTextHandler.kt")
        if (!file.exists()) return null
        return file.readText()
    }

    /** 取某个函数体：从 `private fun name(` 到下一个成员声明或 KDoc 之前。 */
    private fun bodyOf(text: String, signature: String): String {
        val start = text.indexOf(signature)
        if (start < 0) return ""
        val rest = text.substring(start + signature.length)
        val end = listOf("\n    private fun ", "\n    fun ", "\n    /** ", "\n}")
            .map { rest.indexOf(it) }
            .filter { it >= 0 }
            .minOrNull() ?: rest.length
        return rest.substring(0, end)
    }

    @Test
    fun `未命中的两种记录都在 recordNoMatch 里`() {
        val text = source() ?: return
        val body = bodyOf(text, "private fun recordNoMatch(")
        assertTrue("找不到 recordNoMatch", body.isNotEmpty())
        assertTrue("目标 App 没装的记录不见了", body.contains("R.string.event_detail_target_missing"))
        assertTrue("普通未命中的记录不见了", body.contains("R.string.event_detail_no_match"))
        assertTrue("未命中时不再查目标 App 装没装", body.contains("firstMissingTargetMatch("))
    }

    @Test
    fun `handle 不再自己查目标 App 装没装`() {
        val text = source() ?: return
        val body = bodyOf(text, "fun handle(context: Context, text: String, source: String, userInitiated: Boolean = false) {")
        assertTrue("找不到 handle", body.isNotEmpty())
        assertFalse("handle 又自己查了一遍目标 App 装没装", body.contains("firstMissingTargetMatch("))
        assertTrue("handle 没走记录未命中的那个入口", body.contains("recordNoMatch("))
    }
}
