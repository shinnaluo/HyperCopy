package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleDiagnosticsTest {
    private fun linkRule(
        id: String,
        name: String,
        trigger: String,
        packageName: String = "com.example.app",
        groupKey: String? = "netdisk",
        priority: Int = 0,
        enabled: Boolean = true,
    ) = RuleConfig(
        id = id,
        name = name,
        enabled = enabled,
        matchRegex = trigger,
        parameterRegex = "",
        target = RuleTarget(
            type = RuleTargetType.Url,
            template = "app://open?url=${'$'}{input}",
            packageName = packageName,
        ),
        groupKey = groupKey,
        priority = priority,
    )

    @Test
    fun firstMatchingRuleWinsAndLaterMatchesAreShadowed() {
        val rules = listOf(
            linkRule("a", "云取", "yunget\\.com"),
            linkRule("b", "备用", "yunget"),
        )

        val report = diagnoseRules("https://pan.yunget.com/s/abc", rules)

        assertEquals("a", report.chosen?.rule?.id)
        assertEquals(RuleVerdict.Matched, report.items[1].verdict)
        assertTrue(report.items[1].shadowed)
    }

    @Test
    fun triggerMissAndDisabledAreReportedSeparately() {
        val rules = listOf(
            linkRule("a", "云取", "yunget\\.com"),
            linkRule("b", "停用的", "pan\\.baidu\\.com", enabled = false),
        )

        val report = diagnoseRules("https://example.com/xyz", rules)

        assertNull(report.chosen)
        assertEquals(RuleVerdict.TriggerMiss, report.items[0].verdict)
        assertEquals(RuleVerdict.Disabled, report.items[1].verdict)
    }

    @Test
    fun missingTargetAppFallsThrough() {
        val rules = listOf(
            linkRule("a", "云取", "yunget\\.com", packageName = "com.yunget.app"),
            linkRule("b", "官方", "yunget\\.com", packageName = "com.official.app"),
        )

        val report = diagnoseRules(
            "https://pan.yunget.com/s/abc",
            rules,
            installed = { it == "com.official.app" },
        )

        assertEquals("b", report.chosen?.rule?.id)
        assertEquals(RuleVerdict.TargetMissing, report.items[0].verdict)
    }

    @Test
    fun extractionWithoutCaptureGroupIsReportedAsExtractMiss() {
        val rule = RuleConfig(
            id = "a",
            name = "提取失败",
            actionMode = RuleActionMode.ParseAndOpen,
            matchRegex = "yunget\\.com",
            parameterRegex = "shareKey=(\\w+)",
            target = RuleTarget(type = RuleTargetType.Url, template = "app://x?k=${'$'}{r1}"),
            groupKey = "netdisk",
        )

        val report = diagnoseRules("https://pan.yunget.com/s/abc", listOf(rule))

        assertNull(report.chosen)
        assertEquals(RuleVerdict.ExtractMiss, report.items[0].verdict)
    }

    @Test
    fun stripTrackingParamsKeepsBusinessParams() {
        assertEquals(
            "https://pan.baidu.com/s/1abc?pwd=8x2k",
            stripTrackingParams("https://pan.baidu.com/s/1abc?pwd=8x2k&spm=1234.5678&utm_source=wechat"),
        )
        assertEquals(
            "https://a.example/x?from=timeline#part",
            stripTrackingParams("https://a.example/x?from=timeline&share_token=zzz#part"),
        )
        // 整条查询串都是跟踪参数时，问号也要一起去掉
        assertEquals(
            "https://a.example/x",
            stripTrackingParams("https://a.example/x?utm_source=a&spm=b"),
        )
        // 没有跟踪参数就原样返回，不做任何改写
        val untouched = "https://a.example/x?pwd=1"
        assertEquals(untouched, stripTrackingParams(untouched))
    }

    @Test
    fun usageOrderingOnlyReordersInsideSameGroupAndTier() {
        val rules = listOf(
            linkRule("a", "云取", "a", groupKey = "netdisk", priority = 1),
            linkRule("b", "云溪", "b", groupKey = "netdisk", priority = 1),
            linkRule("c", "官方", "c", groupKey = "netdisk", priority = 2),
            linkRule("d", "别的组", "d", groupKey = "bilibili", priority = 1),
        )

        val ordered = orderRulesByUsage(rules, mapOf("b" to 9))

        assertEquals(listOf("b", "a", "c", "d"), ordered.map { it.id })
    }

    @Test
    fun usageOrderingIsNoOpWithoutHits() {
        val rules = listOf(
            linkRule("a", "云取", "a", priority = 1),
            linkRule("b", "云溪", "b", priority = 1),
        )

        assertEquals(rules, orderRulesByUsage(rules, emptyMap()))
    }
}