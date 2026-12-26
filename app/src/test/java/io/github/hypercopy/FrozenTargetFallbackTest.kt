package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 冻结提醒发不出去时，不能一声不响。
 *
 * `FrozenTargetNotice.post` 里三处提前返回（包名为空、渠道发不出去、`notify()` 抛异常）
 * 以前都是纯 `return`：用户复制了链接、规则也认出来了、目标 App 被停用，结果通知没有、
 * Toast 没有、页面也不跳，只剩「复制了没反应」。第 40 轮让首页点名「冻结提醒渠道被关」，
 * 但首页要用户自己回去看；复制当下这一刻还得有一句提示托底。
 */
class FrozenTargetFallbackTest {

    private fun source(path: String): String =
        File("src/main/java/io/github/hypercopy/$path").readText()

    private fun codeOnly(path: String): String =
        source(path)
            .replace(Regex("""/\*.*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")

    private fun strings(locale: String): Map<String, String> {
        val text = File("src/main/res/values$locale/strings.xml").readText()
        return Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(text)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    private fun block(source: String, marker: String): String {
        val start = source.indexOf(marker)
        assertTrue("找不到 $marker", start >= 0)
        val open = source.indexOf('{', start)
        var depth = 0
        for (index in open until source.length) {
            when (source[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(open, index + 1)
                }
            }
        }
        throw AssertionError("$marker 的花括号没闭合")
    }

    @Test
    fun `三条失败路径都回 false`() {
        val source = codeOnly("notify/FrozenTargetNotice.kt")
        assertTrue(
            "post 得把成败交回调用方",
            source.contains("source: String): Boolean {") || source.contains("source: String): Boolean"),
        )
        val body = block(source, "fun post(")
        assertTrue("包名为空发不出去", body.contains("if (packageName.isBlank()) return false"))
        val canDeliverAt = body.indexOf("canDeliver(")
        assertTrue("canDeliver 不过要回 false", body.indexOf("return false", canDeliverAt) > canDeliverAt)
        assertTrue("notify() 抛了也算没发出去", body.contains("return runCatching") && body.contains(".isSuccess"))
    }

    @Test
    fun `调用点拿结果兜一句 Toast`() {
        val source = codeOnly("clipboard/handling/ClipboardTextHandler.kt")
        val body = block(source, "private fun submitIntentJump(")
        val postedAt = body.indexOf("val posted = FrozenTargetNotice.post(")
        assertTrue("要接住 post 的返回值", postedAt >= 0)
        val guardAt = body.indexOf("if (!posted)", postedAt)
        assertTrue("发不出去时要兜一句提示", guardAt > postedAt)
        val guard = body.substring(guardAt).lineSequence().first()
        assertTrue("兜底得真的弹出来", guard.contains("toastOnMain("))
        assertTrue("兜底文案用冻结提醒专用的那条", guard.contains("R.string.frozen_target_toast"))
        // Toast 不能从广播/协程线程直接弹
        val handler = block(source, "private fun toastOnMain(")
        assertTrue("得回主线程", handler.contains("Looper.getMainLooper()"))
        assertTrue("这句得让人读得完", handler.contains("Toast.LENGTH_LONG"))
    }

    @Test
    fun `兜底文案中英都有且带应用名占位`() {
        val zh = strings("")
        val en = strings("-en")
        assertEquals("%1\$s 已被冻结，打不开；通知提醒没能发出来", zh["frozen_target_toast"])
        assertEquals(
            "%1\$s is frozen and can\\'t open; the notification could not be shown",
            en["frozen_target_toast"],
        )
    }

    @Test
    fun `Toast 要把打不开和通知没发出来都说清`() {
        val text = strings("")["frozen_target_toast"].orEmpty()
        assertTrue("先说清谁被冻结、打不开", text.contains("打不开"))
        assertTrue("也得说清为什么没看到通知", text.contains("通知提醒没能发出来"))
        assertTrue("不能顺手把通知里的长句整段搬过来", text.length < 40)
    }
}
