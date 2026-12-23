package io.github.hypercopy.ui.pages.rules

import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleTarget
import io.github.hypercopy.data.rules.RuleTargetType
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 「整组换成同一个 App」到底改哪些规则。
 *
 * 这个按钮在分组标题的首选应用弹窗里，平时不在多选态，勾选集是空的；以前直接把勾选集传下去，
 * 选完包名只提示「已更新 0 条规则的目标应用」，分组原封不动。
 */
class ReplaceTargetIdsTest {

    private fun rule(id: String, groupKey: String?) = RuleConfig(
        id = id,
        name = id,
        enabled = true,
        matchRegex = "a",
        parameterRegex = "",
        target = RuleTarget(type = RuleTargetType.Url, template = "app://$id", packageName = "pkg.$id"),
        groupKey = groupKey,
        priority = 1,
    )

    private val rules = listOf(
        rule("t1", "g.taobao"),
        rule("t2", "g.taobao"),
        rule("n1", "g.netdisk"),
        rule("x1", null),
    )

    @Test
    fun replacesEveryRuleOfTheGroupWithoutSelection() {
        assertEquals(setOf("t1", "t2"), replaceTargetIds(rules, "g.taobao", emptySet()))
    }

    @Test
    fun ignoresSelectionFromAnotherGroup() {
        assertEquals(setOf("n1"), replaceTargetIds(rules, "g.netdisk", setOf("t1")))
    }

    @Test
    fun fallsBackToSelectionWhenGroupIsUnknown() {
        assertEquals(setOf("t1"), replaceTargetIds(rules, null, setOf("t1")))
    }

    @Test
    fun groupWithoutRulesChangesNothing() {
        // 分组已经空了就不再拿勾选集顶替，免得「整组换」变成偷偷改别的分组
        assertEquals(emptySet<String>(), replaceTargetIds(rules, "g.missing", setOf("t1")))
    }
}
