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
 * 现在前两支合并进 `submitIntentJump`，只剩 WebView 一支还自己调。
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
        assertEquals("helper 定义一处 + WebView 分支 + 解析式/直接跳 + 换规则后", 4, occurrences("recordIgnoredSameApp("))
    }

    /**
     * 换规则之后要按新目标包重判一次「同 App 不跳」。
     *
     * 入口那条 WebViewResolveAndOpen 规则只知道自己的目标包；短链解开、二次分发命中另一条规则之后，
     * 真正要去的 App 才确定下来。漏判的表现是：用户在淘宝里复制 t.cn 短链，短链解开归淘宝规则，
     * 模块又把淘宝拉起来一次——设置里明明开着「就在目标应用里复制时不跳」。
     */
    @Test
    fun `换规则之后补判同 App`() {
        if (source.isEmpty()) return
        val anchor = source.indexOf("val activeRule = effective ?: rule")
        assertTrue("没找到换规则那段（v1.356 的二次分发）", anchor > 0)
        val branch = source.substring(anchor, minOf(source.length, anchor + 2_000))
        val guard = branch.indexOf("shouldIgnoreJump(")
        val submit = branch.indexOf("submitJump(")
        assertTrue("换规则之后要按新目标包再判一次闸", guard > 0)
        assertTrue("闸要在提交之前，不能先跳再判", guard < submit)
    }

    @Test
    fun `命中记录只写一份`() {
        if (source.isEmpty()) return
        assertEquals("event_detail_matched 只该在 helper 里出现一次", 1, occurrences("R.string.event_detail_matched"))
        assertEquals("helper 一处 + WebView 分支一处 + 定义一处", 3, occurrences("recordMatched("))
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
