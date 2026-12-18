package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 导入前的预判（新增 / 覆盖 / 没变）。
 *
 * 这套判定必须和 `RuleRepository.importRules` 一条条对齐，否则确认框写着「新增 3 条」
 * 点下去却是「覆盖 1 条」。以前没有测试，只能靠手点；这里把两条判定路径都钉住。
 */
class RuleTransferCountTest {
    private fun rule(
        id: String,
        name: String = "夸克网盘",
        packageName: String = "com.quark.clouddrive",
        regex: String = "pan\\.quark\\.cn",
        enabled: Boolean = true,
        template: String = "app://open?url=${'$'}{input}",
    ) = RuleConfig(
        id = id,
        name = name,
        enabled = enabled,
        matchRegex = regex,
        parameterRegex = "",
        target = RuleTarget(
            type = RuleTargetType.Url,
            template = template,
            packageName = packageName,
        ),
        groupKey = "netdisk",
        createdAt = 0L,
    )

    private fun plan(vararg rules: RuleConfig) = RuleImportPlan(rules.toList(), emptyList())

    @Test
    fun sameContentIsCountedAsUnchangedNotUpdated() {
        val existing = listOf(rule("a"))
        val result = RuleTransfer.countImport(plan(rule("a")), existing)

        assertEquals(1, result.unchanged)
        assertEquals(0, result.updated)
        assertEquals(0, result.added)
    }

    @Test
    fun sameIdWithDifferentContentIsUpdated() {
        // 注意：只差开关不算「内容变了」——开关属于用户意愿，覆盖时沿用本地（见 ImportKeepEnabledTest）
        val existing = listOf(rule("a", template = "app://open?url=${'$'}{input}&from=old"))
        val result = RuleTransfer.countImport(plan(rule("a")), existing)

        assertEquals(1, result.updated)
        assertEquals(0, result.added)
    }

    @Test
    fun differentIdButSameBodyIsStillRecognisedAsSameRule() {
        // 导入包里是规则原始 id，云端下载的是 cloud_xxx：只比 id 会多存一份一模一样的
        val existing = listOf(rule("cloud_link_1"))
        val index = RuleTransfer.indexOfSameRule(existing, rule("original-id"))

        assertEquals(0, index)
        val result = RuleTransfer.countImport(plan(rule("original-id")), existing)
        assertEquals(1, result.updated)
        assertEquals(0, result.added)
    }

    @Test
    fun brandNewRuleIsAdded() {
        val existing = listOf(rule("a"))
        val result = RuleTransfer.countImport(plan(rule("b", name = "百度网盘")), existing)

        assertEquals(1, result.added)
        assertEquals(0, result.updated)
    }

    @Test
    fun twoRulesWithSameBodyInOneBundleAreCountedSingly() {
        // 同批里两条只差 id：第一条新增，第二条按内容认成同一条 → 覆盖
        val result = RuleTransfer.countImport(
            plan(rule("x"), rule("y")),
            existing = emptyList(),
        )

        assertEquals(1, result.added)
        assertEquals(1, result.updated)
    }
}