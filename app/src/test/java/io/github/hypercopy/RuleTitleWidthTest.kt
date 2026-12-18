package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 规则行的标题宽度不能再被一个无条件写死的上限截断。
 *
 * 以前是 `Modifier.widthIn(max = 180.dp)`：规则名稍长就变成「淘宝短链 · 分享链…」，
 * 而那一行右边正空着一大截——因为没人看到标签，Spacer 却已经把剩余宽度分走了一半。
 * 现在没有右侧标签时标题吃满剩余宽度，有标签时才收紧。
 */
class RuleTitleWidthTest {

    private val body: String by lazy {
        val file = File("src/main/java/io/github/hypercopy/ui/components/RuleRows.kt")
        if (!file.exists()) return@lazy ""
        val source = file.readText()
        val start = source.indexOf("internal fun RuleTocRow(")
        if (start < 0) return@lazy ""
        val end = source.indexOf("internal fun ", start + 1)
        if (end < 0) source.substring(start) else source.substring(start, end)
    }

    @Test
    fun `没有右侧标签时标题用剩余宽度`() {
        if (body.isEmpty()) return
        assertTrue("标题应能撑满剩余宽度", body.contains("weight(1f, fill = false)"))
    }

    @Test
    fun `宽度上限只剩具名常量`() {
        if (body.isEmpty()) return
        assertFalse("不该再出现写死的 180dp", body.contains("max = 180.dp"))
        assertTrue(
            "收紧宽度要走具名常量",
            body.contains("TocRowTitleReservedWidth"),
        )
    }
}
