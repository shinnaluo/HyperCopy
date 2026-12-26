package io.github.hypercopy.data.rules

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 兜底分组「其他」不能从分组表里消失。
 *
 * 规则没挂组时列表按 `UNGROUPED` 归堆，可渲染是按分组表遍历的：表里没有这个组，
 * 这些规则在库里好好的、运行时照旧生效，界面上却一条都看不见，连空态都不会出
 * （规则集本身不空）。分组管理里「其他」和其它组一样带删除按钮，一次误删就能踩到。
 */
class FallbackGroupTest {

    private fun group(id: String, categoryId: String = "netdisk", sort: Int = 0) =
        RuleGroupDef(id = id, name = id, categoryId = categoryId, sort = sort)

    private val categories = listOf(
        RuleCategoryDef("netdisk", "网盘类", 10),
        RuleCategoryDef("other", "其他", 90),
    )

    @Test
    fun `缺了其他就补一条挂在其他大类末尾`() {
        val config = RuleGroupConfig(
            categories = categories,
            groups = listOf(group("netdisk", sort = 0), group("tool", "other", 10)),
        )
        val healed = ensureFallbackGroup(config)
        val fallback = healed.groups.firstOrNull { it.id == DefaultRuleGroups.UNGROUPED }
        assertEquals(DefaultRuleGroups.UNGROUPED, fallback?.id)
        assertEquals("其他", fallback?.name)
        assertEquals("other", fallback?.categoryId)
        // 接在本大类末尾，不插队改用户排好的顺序
        assertEquals(20, fallback?.sort)
        // 原有分组原样保留
        assertEquals(listOf("netdisk", "tool"), healed.groups.dropLast(1).map { it.id })
    }

    @Test
    fun `其他已经在表里就原样返回`() {
        val config = RuleGroupConfig(
            categories = categories,
            groups = listOf(group("netdisk"), group("other", "other", 10)),
        )
        assertSame(config, ensureFallbackGroup(config))
    }

    @Test
    fun `没有其他大类时落到第一个大类而不是造一个不存在的大类`() {
        val config = RuleGroupConfig(
            categories = listOf(RuleCategoryDef("netdisk", "网盘类", 10)),
            groups = listOf(group("netdisk")),
        )
        val fallback = ensureFallbackGroup(config).groups.first { it.id == DefaultRuleGroups.UNGROUPED }
        assertEquals("netdisk", fallback.categoryId)
        assertEquals(10, fallback.sort)
    }

    @Test
    fun `分组挂的大类不在表里时挪到兜底大类`() {
        // 渲染是「大类 → 分组」两层遍历，大类认不出来这一整组（连同组里的规则）就不显示了
        val config = RuleGroupConfig(
            categories = categories,
            groups = listOf(group("netdisk", "videos", sort = 0), group("other", "other", 10)),
        )
        val healed = remapUnknownCategories(config)
        assertEquals("other", healed.groups.first { it.id == "netdisk" }.categoryId)
        // 认得出来的不动
        assertEquals("other", healed.groups.first { it.id == "other" }.categoryId)
    }

    @Test
    fun `没有其他大类时挪到排在最前的大类`() {
        val config = RuleGroupConfig(
            categories = listOf(RuleCategoryDef("tool", "工具类", 20), RuleCategoryDef("netdisk", "网盘类", 10)),
            groups = listOf(group("gone", "deleted", sort = 0)),
        )
        // sort 小的当兜底，和补「其他」组时的选法保持一致
        assertEquals("netdisk", remapUnknownCategories(config).groups.single().categoryId)
    }

    @Test
    fun `大类都在表里就原样返回`() {
        val config = RuleGroupConfig(
            categories = categories,
            groups = listOf(group("netdisk"), group("other", "other", 10)),
        )
        assertSame(config, remapUnknownCategories(config))
    }

    @Test
    fun `补其他组之前先把大类修对，免得补出来的组自己也看不见`() {
        val config = RuleGroupConfig(
            categories = listOf(RuleCategoryDef("netdisk", "网盘类", 10)),
            groups = listOf(group("netdisk", "videos", sort = 0)),
        )
        val healed = ensureFallbackGroup(config)
        assertEquals(listOf("netdisk", "netdisk"), healed.groups.map { it.categoryId })
    }

    @Test
    fun `读分组表时一定过一遍兜底修复`() {
        // read() 要 Context 与 filesDir，跑不了真读；这里守源码形状：
        // 两条返回路径（文件不存在 / 文件解析为空）都要走 ensureFallbackGroup，
        // 少一处就意味着那条路上的「其他」还是会丢
        val source = listOf(
            File("src/main/java/io/github/hypercopy/data/rules/RuleGroup.kt"),
        ).firstOrNull { it.exists() }?.readText() ?: return
        val readBody = source.substringAfter("fun read(): RuleGroupConfig {").substringBefore("fun exportText")
        // 两条返回路径各自包了一层 ensureFallbackGroup，少一处就意味着那条路上的「其他」还是会丢
        assertEquals(2, Regex("ensureFallbackGroup\\(").findAll(readBody).count())
        // 且不再有裸返回一份配置的写法（文件不存在那条早返回以前就是直接 return RuleGroupConfig(...)）
        assertEquals(0, Regex("return\\s+RuleGroupConfig\\(").findAll(readBody).count())
    }

    @Test
    fun `分组管理里不提供删除其他`() {
        // 兜底组删了会被读配置时补回来，点了像没反应；按钮先掐掉，别让人白点
        val source = listOf(
            File("src/main/java/io/github/hypercopy/ui/pages/rules/GroupManageDialog.kt"),
        ).firstOrNull { it.exists() }?.readText() ?: return
        val deleteButton = source.substringAfter("R.string.action_delete").substringBefore("colors =")
        assertTrue(
            "删除按钮要按 group.id 是否兜底组来禁用：$deleteButton",
            deleteButton.contains("enabled = group.id != DefaultRuleGroups.UNGROUPED"),
        )
    }
}
