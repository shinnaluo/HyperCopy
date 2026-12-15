package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleDuplicatesTest {
    private fun rule(
        id: String,
        name: String = "夸克网盘",
        packageName: String = "com.quark.clouddrive",
        regex: String = "pan\\.quark\\.cn",
        createdAt: Long = 0L,
    ) = RuleConfig(
        id = id,
        name = name,
        matchRegex = regex,
        parameterRegex = "",
        target = RuleTarget(
            type = RuleTargetType.Url,
            template = "app://open?url=${'$'}{input}",
            packageName = packageName,
        ),
        groupKey = "netdisk",
        createdAt = createdAt,
    )

    @Test
    fun sameNamePackageRegexCountsAsDuplicateEvenWithDifferentIds() {
        val rules = listOf(
            rule("a", createdAt = 1_000L),
            rule("b", createdAt = 2_000L),
        )

        assertEquals(setOf("a", "b"), RuleDuplicates.conflictingIds(rules))
        // 两条内容一模一样，只该留最早的那条
        assertEquals(setOf("b"), RuleDuplicates.extras(rules))
    }

    @Test
    fun duplicateIdIsAlsoReportedAsConflict() {
        val rules = listOf(
            rule("a", name = "夸克网盘", createdAt = 1_000L),
            rule("a", name = "夸克网盘（备用）", createdAt = 2_000L),
        )

        assertEquals(setOf("a"), RuleDuplicates.conflictingIds(rules))
    }

    @Test
    fun differentPackageOrRegexIsNotDuplicate() {
        val rules = listOf(
            rule("a"),
            rule("b", packageName = "com.alicloud.databox"),
            rule("c", regex = "pan\\.baidu\\.com"),
            rule("d", name = "迅雷云盘"),
        )

        assertEquals(emptySet<String>(), RuleDuplicates.conflictingIds(rules))
        assertEquals(emptySet<String>(), RuleDuplicates.extras(rules))
    }

    @Test
    fun rulesWithoutCreatedAtStillLeaveExactlyOnePerGroup() {
        val rules = listOf(
            rule("a"),
            rule("b"),
            rule("c"),
        )

        val extras = RuleDuplicates.extras(rules)
        assertEquals(2, extras.size)
        assertTrue(rules.size - extras.size == 1)
    }

    @Test
    fun threeIdenticalRulesLeaveOneBehind() {
        val rules = listOf(
            rule("a", createdAt = 3_000L),
            rule("b", createdAt = 1_000L),
            rule("c", createdAt = 2_000L),
        )

        assertEquals(setOf("a", "c"), RuleDuplicates.extras(rules))
    }

    @Test
    fun sameBodyIgnoresIdButNotTheThreeIdentityFields() {
        val a = rule("a")
        val b = rule("b")

        // 编辑器保存前用的就是这个判断：同 id 不同内容不算同一条，id 不同但内容相同才算
        assertTrue(RuleDuplicates.sameBody(a, b))
        assertTrue(!RuleDuplicates.sameBody(a, rule("a", regex = "pan\\.quark\\.cn/x")))
        assertTrue(!RuleDuplicates.sameBody(a, rule("a", name = "夸克")))
        assertTrue(!RuleDuplicates.sameBody(a, rule("a", packageName = "com.quark.browser")))
    }
}
