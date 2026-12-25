package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「排除项条数」两个进程必须按同一个口径数。
 *
 * 诊断页拿 hook 回执里的排除条数跟自己那份设置比，比不一致就报「收到的是旧的一份，重推一次」。
 * App 侧的数是 `values.sumOf { it.size }`（条数），hook 侧原本取 `exclusions.size()`（map 键数 =
 * App 个数）——一个 App 配两条排除就对不上，界面开始误报，用户白折腾重推和重启。
 *
 * 这条在真机上看不出来「为什么对不上」，所以钉在源码上：hook 计数必须是遍历 pattern 累加。
 */
class AckExclusionCountSourceTest {

    private fun source(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private val hook = source("src/main/java/io/github/hypercopy/hook/HookEntry.java")
    private val diagnostics = source("src/main/java/io/github/hypercopy/ui/pages/diagnostics/DiagnosticsCards.kt")

    @Test
    fun `回执里的排除条数按条算不按 App 个数算`() {
        assertTrue(hook.contains("ack.putExtra(Config.EXTRA_LINK_ACK_EXCLUSIONS, exclusionPatternCount())"))
        assertTrue(hook.contains("total += patterns.size()"))
    }

    @Test
    fun `App 侧比的也是条数`() {
        assertTrue(diagnostics.contains("values.sumOf { it.size }"))
    }
}
