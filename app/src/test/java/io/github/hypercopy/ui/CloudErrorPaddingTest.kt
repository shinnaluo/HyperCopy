package io.github.hypercopy.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 云规则那一分区有三种状态：加载中 / 出错 / 列表。三种都是同一段 Column 里的子内容，
 * 顶栏已经把 `topContentPadding` 吃掉了一次，子内容只该再留常规间距。
 *
 * 出错那一支以前写的是 `top = topContentPadding + 4.dp`，把这份内边距又加了一遍：
 * 单独打开云规则页时错误卡比列表低 12dp，嵌在规则页里低 4dp——同一屏上下切一下就跳一下，
 * 而且参数名叫 topContentPadding，看着像是要传，其实传了就错。
 */
class CloudErrorPaddingTest {

    private fun read(path: String): String? {
        val file = File(path)
        return if (file.exists()) file.readText() else null
    }

    private val pagePath = "src/main/java/io/github/hypercopy/ui/pages/rules/CloudRulesPage.kt"

    @Test
    fun `出错那一支不再自己叠顶部内边距`() {
        val text = read(pagePath) ?: return
        val start = text.indexOf("private fun CloudRulesError(")
        assertTrue("找不到 CloudRulesError", start >= 0)
        val end = text.indexOf("internal fun CloudRulesEmptyCard(", start)
        assertTrue("找不到下一个函数，切块边界变了", end > start)
        val body = text.substring(start, end).lines()
            .filterNot { it.trimStart().startsWith("//") }
            .joinToString("\n")
        assertTrue(
            "错误态又把顶栏用掉的 topContentPadding 加了一遍，会比列表低一截",
            !body.contains("topContentPadding"),
        )
        assertTrue("错误态的顶部间距要跟列表那支一样用 SpacingXs", body.contains("top = SpacingXs"))
    }

    @Test
    fun `列表那支的顶部间距没被改掉`() {
        val text = read("src/main/java/io/github/hypercopy/ui/pages/rules/CloudRulesList.kt") ?: return
        val start = text.indexOf("LazyColumn(")
        assertTrue("找不到云规则列表的 LazyColumn", start >= 0)
        // 两个状态必须同一个值：这条断言和上面那条一起，把这个间距钉在两处
        assertTrue(
            "列表那支的顶部间距不是 SpacingXs 了，上面那条错误态的对齐就失去基准",
            text.substring(start).contains("top = SpacingXs"),
        )
    }
}
