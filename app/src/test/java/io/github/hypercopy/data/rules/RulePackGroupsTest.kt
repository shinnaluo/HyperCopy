package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 规则包里的分组段（纯逻辑部分）。
 *
 * 规则本身只记 `groupKey` 字符串，组名、大类、组间顺序都在另一份 `rule_groups.json` 里。
 * 以前导出的规则包只有 `rules`，换台设备导进去全落「未分组」，按组换目标那类操作跟着失效。
 *
 * JSON 序列化那一层单测跑不起来（`org.json` 在 JVM 单测里是空实现），所以这里只钉三件事：
 * 该带哪些组、哪些组算「本地已经有」、预判里有没有把新建组数算进去。
 */
class RulePackGroupsTest {

    private fun rule(id: String, groupKey: String? = "netdisk") = RuleConfig(
        id = id,
        name = "夸克网盘",
        matchRegex = "pan\\.quark\\.cn",
        parameterRegex = "",
        target = RuleTarget(
            type = RuleTargetType.Url,
            template = "app://open?url=\${input}",
            packageName = "com.quark.clouddrive",
        ),
        groupKey = groupKey,
        createdAt = 0L,
    )

    private val netdisk = RuleGroupDef(id = "netdisk", name = "百度网盘", categoryId = "netdisk", sort = 10)
    private val bilibili = RuleGroupDef(id = "bilibili", name = "B站", categoryId = "media", sort = 20)

    @Test
    fun `只导出规则用得到的那些分组`() {
        val picked = RuleTransfer.groupsFor(listOf(rule("a")), listOf(netdisk, bilibili))
        assertEquals(listOf("netdisk"), picked.map { it.id })
    }

    @Test
    fun `规则都没挂分组时不带任何分组`() {
        val rules = listOf(rule("a", groupKey = null), rule("b", groupKey = ""))
        assertTrue(RuleTransfer.groupsFor(rules, listOf(netdisk, bilibili)).isEmpty())
    }

    @Test
    fun `同 id 或同名的分组都不重复建`() {
        val imported = listOf(
            netdisk,                                                     // 同 id，本地已有
            RuleGroupDef(id = "bilibili_new", name = "B站", categoryId = "media"), // 同名的另一份
            RuleGroupDef(id = "zhihu", name = "知乎", categoryId = "social"),
        )
        val pending = RuleTransfer.pendingGroups(imported, listOf(netdisk, bilibili))
        assertEquals(listOf("zhihu"), pending.map { it.id })
    }

    @Test
    fun `没有 id 的分组不算待建`() {
        val broken = RuleGroupDef(id = " ", name = "空 id", categoryId = "social")
        assertTrue(RuleTransfer.pendingGroups(listOf(broken), emptyList()).isEmpty())
    }

    @Test
    fun `预判里带上会新建的分组数`() {
        val plan = RuleImportPlan(
            rules = listOf(rule("a")),
            skipped = emptyList(),
            groups = listOf(netdisk, bilibili),
        )
        val result = RuleTransfer.countImport(plan, emptyList(), listOf(netdisk))
        assertEquals(1, result.added)
        assertEquals(1, result.groupsAdded)
    }

    @Test
    fun `规则没变化但分组是新的也要算变化`() {
        val plan = RuleImportPlan(rules = emptyList(), skipped = emptyList(), groups = listOf(bilibili))
        val result = RuleTransfer.countImport(plan, emptyList(), emptyList())
        assertEquals(0, result.added)
        assertEquals(0, result.updated)
        assertEquals(1, result.groupsAdded)
    }
}
