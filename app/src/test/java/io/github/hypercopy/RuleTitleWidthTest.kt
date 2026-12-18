package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 规则行的标题宽度只能有一套算法。
 *
 * 历史：先是无条件的 `Modifier.widthIn(max = 180.dp)`，规则名稍长就变成「淘宝短链 · 分享链…」，
 * 而那一行右边正空着一大截；后来「没有右侧标签」那一支改成吃满剩余宽度，有标签的那一支
 * 仍然套着 180dp 上限 + 一个 `Spacer(weight(1f))` 顶开——上限和真实可用宽度无关，
 * 折叠屏展开（580dp）或名字稍长时照旧截断，右边仍空着。
 *
 * 现在只有一套：标题和状态标签一起放进一个 `weight(1f)` 的容器占满剩余宽度，标题在容器里
 * `weight(1f, fill = false)`——名字短就紧跟标签，名字长就按这一行真正的可用宽度截断，
 * 右侧结论标签作为兄弟节点自然贴右。别再引入写死的上限或第二个 weight 去顶位置。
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
    fun `标题用剩余宽度而不是写死的上限`() {
        if (body.isEmpty()) return
        assertTrue("标题应能撑满剩余宽度", body.contains("Modifier.weight(1f, fill = false)"))
        assertFalse("不该再出现写死的宽度上限", body.contains("widthIn("))
        assertFalse("不该再有专门的预留宽度常量", body.contains("TocRowTitleReservedWidth"))
    }

    @Test
    fun `右侧标签靠容器占满剩余宽度贴右`() {
        if (body.isEmpty()) return
        assertTrue(
            "标题区要用 weight(1f) 占满剩余宽度，标签才能贴右",
            body.contains("Row(modifier = Modifier.weight(1f)"),
        )
        assertFalse(
            "不要再拿 Spacer 去顶位置：weight 已经占满了，第二个 weight 会把标题挤成一半",
            body.contains("Spacer(modifier = Modifier.weight"),
        )
    }

    @Test
    fun `整份文件不再保留预留宽度常量`() {
        val file = File("src/main/java/io/github/hypercopy/ui/components/RuleRows.kt")
        if (!file.exists()) return
        val source = file.readText()
        assertFalse(
            "预留宽度常量已经删了，别再把它加回来——它和真实可用宽度无关",
            source.contains("TocRowTitleReservedWidth"),
        )
    }
}
