package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 二次分发：短链解开后按真实地址重挑规则。
 *
 * 注意这里传的 packageManager 是 null（单测里没有真机包管理器），
 * [resolveRuleCandidates] 对 null 的处理是「假定都装着」，正好用来测纯挑选逻辑。
 */
class RuleRedispatchTest {
    private fun rule(id: String, name: String, match: String, template: String, groupKey: String? = null, priority: Int = 0) =
        RuleConfig(
            id = id,
            name = name,
            actionMode = RuleActionMode.ParseAndOpen,
            matchRegex = match,
            parameterRegex = "(https?://[^\\s]+)",
            target = RuleTarget(type = RuleTargetType.Url, template = template, packageName = "pkg.$id"),
            groupKey = groupKey,
            priority = priority,
        )

    private val shortLinkRule = rule(
        id = "tcn",
        name = "t.cn 短链",
        match = "t\\.cn/",
        template = "https://t.cn/open?u=\${url}",
    )
    private val taobaoRule = rule(
        id = "taobao",
        name = "淘宝商品",
        match = "item\\.taobao\\.com",
        template = "taobao://item.taobao.com/item.htm?id=\${r1}",
    )

    @Test
    fun resolvedUrlHandsOverToAnotherRule() {
        val hit = redispatchRule(
            resolvedUrl = "https://item.taobao.com/item.htm?id=42",
            currentRuleId = shortLinkRule.id,
            rules = listOf(shortLinkRule, taobaoRule),
        )

        assertEquals("taobao", hit?.id)
    }

    @Test
    fun noHandoverWhenResolvedUrlStillBelongsToTheSameRule() {
        // 短链只跳到自己域名下：换规则没有意义，交给调用方继续用原规则
        val hit = redispatchRule(
            resolvedUrl = "https://t.cn/redirected/abc",
            currentRuleId = shortLinkRule.id,
            rules = listOf(shortLinkRule, taobaoRule),
        )

        assertNull(hit)
    }

    @Test
    fun nobodyMatchesLeavesRuleUntouched() {
        val hit = redispatchRule(
            resolvedUrl = "https://unknown.example/page",
            currentRuleId = shortLinkRule.id,
            rules = listOf(shortLinkRule, taobaoRule),
        )

        assertNull(hit)
    }

    @Test
    fun priorityLayeringIsUntouchedByRedispatch() {
        // 同一分组里两条都能吃这个地址：谁接手仍然由传进来的规则顺序决定（组内顺序就是优先级），
        // redispatchRule 只做一次「再挑一条」，不重排、不越级
        val first = rule("quark-a", "夸克网盘·第一优先级", "pan\\.quark\\.cn", "quark://a?\${url}", groupKey = "网盘类", priority = 1)
        val second = rule("quark-b", "夸克网盘·第三优先级", "pan\\.quark\\.cn", "quark://b?\${url}", groupKey = "网盘类", priority = 3)

        assertEquals(
            "quark-a",
            redispatchRule("https://pan.quark.cn/s/abc", shortLinkRule.id, listOf(first, second))?.id,
        )
        assertEquals(
            "quark-b",
            redispatchRule("https://pan.quark.cn/s/abc", shortLinkRule.id, listOf(second, first))?.id,
        )
    }
}
