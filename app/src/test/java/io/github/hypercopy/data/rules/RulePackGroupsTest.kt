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

    @Test
    fun `两台设备各自建过同名组时规则要落到本地那个组上`() {
        // 用户在自己机器上也建了一个「我的网盘」，id 是随机的，跟包里那个对不上。
        // merge 认为同名算已有、不再建组，规则身上的 groupKey 却还指着包里那个 id
        val pack = listOf(RuleGroupDef(id = "g_pack_1", name = "我的网盘", categoryId = "netdisk"))
        val local = listOf(RuleGroupDef(id = "g_local_9", name = "我的网盘", categoryId = "netdisk"))
        val rules = RuleTransfer.remapGroupKeys(listOf(rule("a", "g_pack_1")), pack, local)
        assertEquals(listOf("g_local_9"), rules.map { it.groupKey })
    }

    @Test
    fun `组名大小写与首尾空格不影响认组`() {
        val pack = listOf(RuleGroupDef(id = "g_pack_1", name = "  MyDisk ", categoryId = "netdisk"))
        val local = listOf(RuleGroupDef(id = "g_local_9", name = "mydisk", categoryId = "netdisk"))
        val rules = RuleTransfer.remapGroupKeys(listOf(rule("a", "g_pack_1")), pack, local)
        assertEquals(listOf("g_local_9"), rules.map { it.groupKey })
    }

    @Test
    fun `本地已有同 id 的组就不用换算`() {
        val pack = listOf(RuleGroupDef(id = "netdisk", name = "百度网盘", categoryId = "netdisk"))
        val local = listOf(RuleGroupDef(id = "netdisk", name = "网盘（改过名）", categoryId = "netdisk"))
        val rules = RuleTransfer.remapGroupKeys(listOf(rule("a", "netdisk")), pack, local)
        assertEquals(listOf("netdisk"), rules.map { it.groupKey })
    }

    @Test
    fun `本地没有同名组时规则原样带过去`() {
        // 这种情况 merge 会把这个组建出来（id 一致），groupKey 本来就对得上，不该动
        val pack = listOf(RuleGroupDef(id = "zhihu", name = "知乎", categoryId = "social"))
        val local = listOf(netdisk)
        val rules = RuleTransfer.remapGroupKeys(listOf(rule("a", "zhihu")), pack, local)
        assertEquals(listOf("zhihu"), rules.map { it.groupKey })
    }

    @Test
    fun `只换算指向包内分组的 key，别的不动`() {
        val pack = listOf(RuleGroupDef(id = "g_pack_1", name = "我的网盘", categoryId = "netdisk"))
        val local = listOf(
            RuleGroupDef(id = "g_local_9", name = "我的网盘", categoryId = "netdisk"),
            RuleGroupDef(id = "g_mine", name = "自留地", categoryId = "social"),
        )
        val rules = RuleTransfer.remapGroupKeys(
            listOf(rule("a", "g_pack_1"), rule("b", "g_mine"), rule("c", null), rule("d", "")),
            pack,
            local,
        )
        assertEquals(listOf("g_local_9", "g_mine", null, ""), rules.map { it.groupKey })
    }

    @Test
    fun `预判按换算后的组算，别把没变化的算成覆盖`() {
        // 本地已经有这条规则、挂在本地同名组下；包里是同一条，但 key 是包里那个 id
        val local = listOf(RuleGroupDef(id = "g_local_9", name = "我的网盘", categoryId = "netdisk"))
        val pack = listOf(RuleGroupDef(id = "g_pack_1", name = "我的网盘", categoryId = "netdisk"))
        val existing = rule("a", "g_local_9")
        val plan = RuleImportPlan(rules = listOf(rule("a", "g_pack_1")), skipped = emptyList(), groups = pack)
        val result = RuleTransfer.countImport(plan, listOf(existing), local)
        assertEquals(0, result.added)
        assertEquals(0, result.updated)
        assertEquals(1, result.unchanged)
        assertEquals(0, result.groupsAdded)
    }

    @Test
    fun `落盘路径在补完分组之后才换算 groupKey`() {
        // 换算要用「补完分组之后」的本地分组表，顺序反了会把刚建出来的组算错；
        // 这条只能做源码守卫：applyRulePlan 需要 Context
        val source = java.io.File("src/main/java/io/github/hypercopy/ui/pages/rules/RuleImportFlow.kt")
        assertTrue("找不到 RuleImportFlow.kt", source.exists())
        val body = source.readText().substringAfter("internal fun applyRulePlan(").substringBefore("internal fun ruleImportSummary(")
        val mergeAt = body.indexOf(".merge(plan.groups)")
        val remapAt = body.indexOf("RuleTransfer.remapGroupKeys(")
        assertTrue("落盘前没做 groupKey 换算", remapAt > 0)
        assertTrue("换算必须排在补分组之后", mergeAt in 0 until remapAt)
        assertTrue("换算要基于补完分组后的分组表", body.contains("groups.read().groups"))
        assertTrue("规则要传换算后的那份", body.contains("importRules(rules)"))
    }
}
