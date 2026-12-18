package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 记录页底部那句说明必须同时写清「3 天」「100 条」「验证码 30 条」。
 *
 * 这三个数各由一处常量管着（`KEEP_MILLIS` / `MAX_ENTRIES` / `MAX_SMS_CODES`），
 * 以前文案只说「3 天、最多 100 条」，用户看到验证码不到 100 条就没了会以为丢数据。
 * 口径改了文案没跟上的事在这份代码里已经发生过几次，这里钉住。
 */
class RetentionTextGuardTest {

    @Test
    fun `中文说明写清三个上限`() {
        val text = hint("src/main/res/values/strings.xml")
        if (text.isEmpty()) return
        assertTrue("要有 3 天: $text", text.contains("3 天"))
        assertTrue("要有 100 条: $text", text.contains("100"))
        assertTrue("要写验证码 30 条: $text", text.contains("30"))
        assertTrue("要点明是哪一类有 30 条上限: $text", text.contains("验证码"))
    }

    @Test
    fun `英文说明写清三个上限`() {
        val text = hint("src/main/res/values-en/strings.xml")
        if (text.isEmpty()) return
        assertTrue("要有 3 days: $text", text.contains("3 days"))
        assertTrue("要有 100: $text", text.contains("100"))
        assertTrue("要有 30: $text", text.contains("30"))
        assertTrue("要点明是 codes: $text", text.contains("code"))
    }

    private fun hint(path: String): String {
        val file = File(path)
        if (!file.exists()) return ""
        val source = file.readText()
        val start = source.indexOf("name=\"events_retention_hint\"")
        if (start < 0) return ""
        val open = source.indexOf('>', start)
        val close = source.indexOf("</string>", open)
        if (open < 0 || close < 0) return ""
        return source.substring(open + 1, close)
    }
}
