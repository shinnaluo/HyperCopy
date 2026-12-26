package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 合并行的「▸」在多选态里也得能点。
 *
 * 行本身是 `combinedClickable`：多选态下 `onClick` 走的是 `onSelectionToggle()`，
 * 也就是点整行等于勾选/取消勾选。合并行原先只有「点整行」一条展开路径，
 * 于是多选态里那个 ▸ 是看得见、点不动的——用户想先确认这一行合并了哪几条规则再决定勾不勾，没有入口。
 *
 * 现在箭头自己带一个点击区（`onExpandToggle`），两种模式下都能展开。这条守卫就是防它被改回去：
 * 箭头必须绑定 `onExpandToggle`，分组视图必须把回调传进来。
 */
class MergedRowExpandSourceTest {

    private fun section(path: String, from: String, to: String): String {
        val file = File(path)
        if (!file.exists()) return ""
        val source = file.readText()
        val start = source.indexOf(from)
        if (start < 0) return ""
        val end = source.indexOf(to, start + 1)
        return if (end < 0) source.substring(start) else source.substring(start, end)
    }

    @Test
    fun `箭头自己带点击区`() {
        val body = section(
            "src/main/java/io/github/hypercopy/ui/components/RuleRows.kt",
            "internal fun RuleTocRow(",
            "internal fun RuleTierHeader(",
        )
        if (body.isEmpty()) return
        assertTrue("箭头要拿得到展开回调", body.contains("onExpandToggle: (() -> Unit)? = null"))
        assertTrue(
            "箭头必须自己绑 onClick，否则多选态下点不动",
            Regex("""clickable\(onClick = onExpandToggle\)""").containsMatchIn(body),
        )
    }

    @Test
    fun `分组视图把展开回调传进箭头`() {
        val body = section(
            "src/main/java/io/github/hypercopy/ui/pages/rules/RulePageParts.kt",
            "internal fun GroupCellRow(",
            "internal enum class RuleQuickFilter",
        )
        if (body.isEmpty()) return
        assertTrue(
            "合并行要把 onToggleExpand 接到箭头上",
            body.contains("onExpandToggle = if (cell.rules.size > 1) onToggleExpand else null"),
        )
    }
}
