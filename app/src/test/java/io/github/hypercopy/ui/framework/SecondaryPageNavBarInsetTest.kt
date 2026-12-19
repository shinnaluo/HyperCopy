package io.github.hypercopy.ui.framework

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 二级页的底部安全区。
 *
 * targetSdk 35 起窗口被强制边到边，底部导航栏不再由系统把内容顶上去。tab 页那层
 * `AppScreen` 用 `WindowInsets.navigationBars` 让开了，二级页的 `Scaffold` 只吃
 * `WindowInsets.statusBars`，底部只剩各页自己加的 16dp——三键导航（48dp 导航条）时
 * 最后一行会被压在导航条底下，而且滚到底也露不出来。
 *
 * 让位改放在 `SecondaryPageScaffold` 交给 content 的 Modifier 上，九个二级页一起生效。
 * 这里钉两件事：这一层还在；页面里不许再自己加一层，否则底部会多出双份空白。
 */
class SecondaryPageNavBarInsetTest {

    private fun source(path: String): String? {
        val file = File(path)
        return if (file.exists()) file.readText() else null
    }

    /** 去掉注释行：注释里提到同一个 API 名不算「用上了」。 */
    private fun codeLines(text: String): List<String> = text.lines().filterNot { line ->
        val trimmed = line.trimStart()
        trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")
    }

    @Test
    fun `脚手架交给页面的 Modifier 带导航栏避让`() {
        val text = source("src/main/java/io/github/hypercopy/ui/framework/SecondaryPageScaffold.kt") ?: return
        val code = codeLines(text)
        assertTrue(code.any { it.contains("navigationBarsPadding()") })
        assertTrue(
            "navigationBarsPadding 要挂在 nestedScroll 之后，否则滚动事件收不到",
            code.indexOfFirst { it.contains("nestedScroll(scrollBehavior.nestedScrollConnection)") } <
                code.indexOfFirst { it.contains("navigationBarsPadding()") },
        )
    }

    @Test
    fun `只有脚手架这一处避让导航栏`() {
        val dir = File("src/main/java/io/github/hypercopy")
        if (!dir.exists()) return
        val hits = dir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .flatMap { file -> codeLines(file.readText()).filter { it.contains("navigationBarsPadding()") } }
            .toList()
        assertEquals(1, hits.size)
    }
}
