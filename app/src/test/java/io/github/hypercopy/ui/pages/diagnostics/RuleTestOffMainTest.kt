package io.github.hypercopy.ui.pages.diagnostics

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 诊断页「测试」按钮的线程守卫。
 *
 * 一次点击要读整库规则（磁盘 + JSON 解析）、给「链接」「文本」各编译一遍正则、再问一次
 * PackageManager。这些以前都在点击回调里同步跑在主线程上，规则一多就是点一下卡一下；
 * 同一张卡片的「交给系统打开」早就挪到了 IO，这里补上。
 */
class RuleTestOffMainTest {

    private fun source(): String? {
        val file = File("src/main/java/io/github/hypercopy/ui/pages/diagnostics/RuleTestSection.kt")
        return if (file.exists()) file.readText() else null
    }

    @Test
    fun `四档判定在 IO 线程执行`() {
        val text = source() ?: return
        val start = text.indexOf("fun runTest()")
        assertTrue("没找到 runTest", start >= 0)
        val end = text.indexOf("fun openWithSystem()", start).let { if (it < 0) text.length else it }
        val block = text.substring(start, end)
        assertTrue("runTest 应把判定放进协程", block.contains("scope.launch"))
        assertTrue("判定应在 Dispatchers.IO 上跑", block.contains("withContext(Dispatchers.IO)"))
    }

    @Test
    fun `不再在点击回调里直接算结论`() {
        val text = source() ?: return
        assertTrue(
            "又在主线程直接算链接档结论了",
            !text.contains("linkResult = judge(RulePageCategory.Detail, value)"),
        )
    }
}
