package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 目录行的层级缩进得给标题留够宽度。
 *
 * 历史：每级步进 26dp，而三级缩进只出现在优先级弹窗里——弹窗内容区在 360dp 屏上约 284dp，
 * 减掉 base + 3×26 = 82dp 缩进、右侧「设为第一」标注（约 56dp）和行尾开关（约 52dp），
 * 标题就只剩三四个字的宽度，名字稍长就成「夸克网…」。
 * 层级本身由「第 N 优先级」小标题和引导线讲清楚了，缩进只是辅助，不该继续吃标题的地方。
 */
class TocRowIndentBudgetTest {

    private val source: String by lazy {
        val file = File("src/main/java/io/github/hypercopy/ui/components/RuleRows.kt")
        if (!file.exists()) "" else file.readText()
    }

    private fun constOf(name: String): Int? =
        Regex("const val $name = (\\d+)").find(source)?.groupValues?.get(1)?.toIntOrNull()

    @Test
    fun `最深层缩进不超过 52dp`() {
        if (source.isEmpty()) return
        val base = constOf("TocRowBaseIndent")
        val step = constOf("TocRowIndentStep")
        assertTrue("应能在 RuleRows.kt 里找到两个缩进常量", base != null && step != null)
        val deepest = base!! + 3 * step!!
        assertTrue(
            "三级缩进合计 $deepest dp，优先级弹窗那一行还要放右侧标注和开关，标题会被压成两三个字",
            deepest <= 52,
        )
        assertTrue("每级至少要留出看得出的层级感，当前 $step dp", step >= 8)
    }

    @Test
    fun `缩进与引导线共用同一组常量`() {
        if (source.isEmpty()) return
        val body = source.substringAfter("internal fun RuleTocRow(").substringBefore("internal fun ")
        assertTrue("行首缩进要按常量算，别再写字面量", body.contains("tierIndent * TocRowIndentStep"))
        assertTrue(
            "引导线位置也得按同一组常量算，否则线和缩进会走散",
            body.contains("(tierIndent - 1) * TocRowIndentStep"),
        )
    }
}
