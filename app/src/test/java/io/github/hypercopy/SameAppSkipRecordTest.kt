package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「命中」和「同 App 不跳」这两条记录只许有一处写法。
 *
 * 三个分支（解析式 / 直接跳 / WebView 解析）以前各抄一遍 `record(...)`，
 * WebView 那支还漏了日志——同一件事三种写法，改文案时很容易只改到其中两处。
 */
class SameAppSkipRecordTest {

    private val source: String by lazy {
        val file = File("src/main/java/io/github/hypercopy/clipboard/handling/ClipboardTextHandler.kt")
        if (!file.exists()) "" else file.readText()
    }

    @Test
    fun `跳过记录只写一份`() {
        if (source.isEmpty()) return
        assertEquals("event_detail_ignored 只该在 helper 里出现一次", 1, occurrences("R.string.event_detail_ignored"))
        assertTrue("三个分支都应走 helper", occurrences("recordIgnoredSameApp(") >= 4)
    }

    @Test
    fun `命中记录只写一份`() {
        if (source.isEmpty()) return
        assertEquals("event_detail_matched 只该在 helper 里出现一次", 1, occurrences("R.string.event_detail_matched"))
        assertTrue("三个分支都应走 helper", occurrences("recordMatched(") >= 4)
    }

    private fun occurrences(needle: String): Int {
        var count = 0
        var index = source.indexOf(needle)
        while (index >= 0) {
            count++
            index = source.indexOf(needle, index + needle.length)
        }
        return count
    }
}
