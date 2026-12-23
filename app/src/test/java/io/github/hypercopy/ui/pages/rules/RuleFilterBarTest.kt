package io.github.hypercopy.ui.pages.rules

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 规则页顶部的分类 / 状态改成下拉选择器之后，别再退回成两排横向滚动的胶囊。
 *
 * 之前分类和快筛各占一整行，分类一多「购物类」就被挤出屏幕，光顶栏就吃掉首屏三十多 dp；
 * 现在两个选择器并成一行，点开才在这一行下方展开一张卡片。这里只钉住「谁在用、谁没人用」。
 */
class RuleFilterBarTest {

    private fun source(path: String): String =
        File("src/main/java/io/github/hypercopy/$path").readText()

    @Test
    fun `顶栏走选择器而不是整排分类胶囊`() {
        val text = source("ui/pages/rules/RulesPageTopBars.kt")
        assertTrue(text.contains("RuleFilterBar("))
        assertTrue(text.contains("RuleFilterPanelCard("))
        assertFalse("分类胶囊条已经没人调用", text.contains("GroupCategoryMenuBar"))
    }

    @Test
    fun `分类胶囊条不再留在组件里`() {
        val text = source("ui/components/RuleBars.kt")
        assertFalse(text.contains("fun GroupCategoryMenuBar("))
    }

    @Test
    fun `快筛只剩顶栏一个入口`() {
        val listSections = source("ui/pages/rules/RuleListSections.kt")
        assertFalse("列表里不再画第二排快筛胶囊", listSections.contains("QuickFilterRow"))
        val parts = source("ui/pages/rules/RulePageParts.kt")
        assertFalse(parts.contains("fun QuickFilterRow("))
    }

    @Test
    fun `分类多时展开卡片限高并内部滚动`() {
        val text = source("ui/pages/rules/RuleFilterBar.kt")
        assertTrue("卡片要有高度上限，否则会把规则列表整块顶出屏幕", text.contains("heightIn(max = RuleFilterPanelMaxHeight)"))
        assertTrue("超出的选项要能在卡片里滚", text.contains("verticalScroll(rememberScrollState())"))
    }

    @Test
    fun `选择器的冒号跟着语言走`() {
        val text = source("ui/pages/rules/RuleFilterBar.kt")
        assertTrue(
            "「分类：网盘类」要拼成文案资源，英文界面才不会出现中文全角冒号",
            text.contains("R.string.rule_filter_chip_value"),
        )
        assertFalse("别再把冒号写死在拼接里", text.contains("\$label：\$value"))
    }

    @Test
    fun `选择器的值跟着当前分类和快筛走`() {
        val text = source("ui/pages/rules/RulesPageTopBars.kt")
        assertTrue("分类选择器读的是当前选中的分类名", text.contains("categoryOptions.firstOrNull { it.selected }"))
        assertTrue("状态选择器读快筛的文案", text.contains("quickFilter.labelRes"))
        val page = source("ui/pages/rules/RulesPage.kt")
        assertTrue(
            "多选态只摆全部/重复两档",
            page.contains("listOf(RuleQuickFilter.All, RuleQuickFilter.Duplicated)"),
        )
    }

    @Test
    fun `云规则的类型是左边选择器加右边两个直达按钮`() {
        val text = source("ui/pages/rules/CloudRulesPage.kt")
        assertTrue("当前类型走选择器", text.contains("FilterSelectChip("))
        assertTrue("点开在下方展开同一张卡片", text.contains("RuleFilterPanelCard("))
        assertTrue("另外两个类型直接摆成按钮，点一下即切", text.contains("val others = categories.filter { it != selectedCategory }"))
        assertTrue(text.contains("CategoryChip("))
    }
}
