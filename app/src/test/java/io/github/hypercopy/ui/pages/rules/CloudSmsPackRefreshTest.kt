package io.github.hypercopy.ui.pages.rules

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 单条装短信包之后要重读本地账本。
 *
 * 卡片上的「已加入 N 个词」是按 `CloudInstallState.smsPacks` 画的，而这条路以前只写包账本、
 * 不刷新快照：装完还是显示「下载」，非得出页面再进来才翻过来。批量那条路有 `refresh()`，
 * 单条这条漏了。这里是源码接线检查，跑不起 Context 也能盯住这一行。
 */
class CloudSmsPackRefreshTest {

    private val source: String by lazy {
        File("src/main/java/io/github/hypercopy/ui/pages/rules/CloudRulesDownloadFlow.kt")
            .readText()
            .replace(Regex("""/\*.*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")
    }

    private fun body(name: String): String {
        val start = source.indexOf("fun $name(")
        assertTrue("找不到函数 $name", start >= 0)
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
        throw AssertionError("函数 $name 的花括号没闭合")
    }

    @Test
    fun 单条装完短信包会重读本地账本() {
        val body = body("downloadOne")
        val pack = body.indexOf("downloadSmsPack(")
        val refresh = body.indexOf("refresh()")
        assertTrue("downloadOne 里没走到 downloadSmsPack", pack >= 0)
        assertTrue("短信包这条路装完没有 refresh()，卡片会一直停在「下载」上", refresh > pack)
    }

    @Test
    fun 只有装上了才重读() {
        val body = body("downloadOne")
        assertTrue(
            "downloadOne 没有按下载结果决定要不要重读",
            body.contains("if (downloadSmsPack(rule)) refresh()"),
        )
    }

    @Test
    fun 装包结果对外可见() {
        assertTrue(
            "downloadSmsPack 没有返回是否装上",
            source.contains("fun downloadSmsPack(rule: CloudRule): Boolean"),
        )
    }
}
