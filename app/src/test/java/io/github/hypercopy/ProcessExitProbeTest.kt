package io.github.hypercopy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * xmsf 那段临时断网里，「进程退出了没」这个判断以前散在三处、还一正一反：
 * `getOrDefault(false)` 表示「退出了」、`getOrDefault(true)` 表示「还活着」。
 * 现在收进 `hasExited` 一个口子，三处都只问「退出了没」。
 */
class ProcessExitProbeTest {

    private fun source(): String {
        val file = File("src/main/java/io/github/hypercopy/clipboard/privileged/MiuiXmsfNetworkBlocker.kt")
        if (!file.exists()) return ""
        return file.readText()
    }

    private fun codeLines(text: String): List<String> =
        text.lines()
            .map { it.trim() }
            .filterNot { it.startsWith("//") || it.startsWith("*") || it.startsWith("/*") }

    @Test
    fun `退出探针只有一份，且不再靠取反的默认值`() {
        val text = source()
        if (text.isBlank()) return
        val code = codeLines(text)
        assertEquals("只该有一个 hasExited 声明", 1, code.count { it.contains("private fun hasExited(process: Process)") })
        assertTrue("探针要读 exitValue 并且异常时判未退出", code.contains("}.getOrDefault(false)"))
        assertEquals("代码里不该再出现 getOrDefault(true) 这种取反写法", 0, code.count { it.contains("getOrDefault(true)") })
    }

    @Test
    fun `三处判断都走同一个探针`() {
        val text = source()
        if (text.isBlank()) return
        val code = codeLines(text)
        assertEquals("收尾、等就绪、等退出三处", 3, code.count { it.contains("hasExited(process)") })
        assertEquals("exitValue 只剩探针和取退出码两处", 2, code.count { it.contains("process.exitValue()") })
    }
}
