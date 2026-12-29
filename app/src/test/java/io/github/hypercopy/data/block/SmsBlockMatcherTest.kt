package io.github.hypercopy.data.block

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 拦截判定的单测：纯函数，直接按规则表断言。
 *
 * 这块最怕两种错：该拦没拦（用户被营销短信烦到关掉整个功能），
 * 不该拦却拦了（验证码收不到）。两种错都在下面各有用例钉住。
 */
class SmsBlockMatcherTest {

    private fun rule(
        target: BlockTarget,
        pattern: String,
        action: BlockAction = BlockAction.Skip,
        enabled: Boolean = true,
    ) = SmsBlockRule(id = "r-$target-$pattern", target = target, pattern = pattern, action = action, enabled = enabled)

    @Test
    fun disabledConfigNeverBlocks() {
        val config = SmsBlockConfig(enabled = false, rules = listOf(rule(BlockTarget.Segment, "1069")))
        assertNull(SmsBlockMatcher.match(config, "10690001", "营销短信"))
    }

    @Test
    fun segmentPrefixBlocksMarketingNumber() {
        val config = SmsBlockConfig(enabled = true, rules = listOf(rule(BlockTarget.Segment, "1069")))
        val hit = SmsBlockMatcher.match(config, "106900012345", "退订回T")
        assertEquals(BlockAction.Skip, hit?.action)
    }

    @Test
    fun senderMustMatchExactly() {
        val config = SmsBlockConfig(enabled = true, rules = listOf(rule(BlockTarget.Sender, "13800001111")))
        assertNull(SmsBlockMatcher.match(config, "138000011112", "你好"))
        assertEquals(BlockAction.Skip, SmsBlockMatcher.match(config, "138 0000 1111", "你好")?.action)
    }

    @Test
    fun plusEightSixPrefixIsNormalised() {
        val config = SmsBlockConfig(enabled = true, rules = listOf(rule(BlockTarget.Sender, "13800001111")))
        assertEquals(BlockAction.Skip, SmsBlockMatcher.match(config, "+8613800001111", "你好")?.action)
    }

    @Test
    fun contentRegexBlocksByText() {
        val config = SmsBlockConfig(
            enabled = true,
            rules = listOf(rule(BlockTarget.ContentRegex, "退订回T")),
        )
        assertEquals(BlockAction.Skip, SmsBlockMatcher.match(config, "95588", "活动通知，退订回T")?.action)
        assertNull(SmsBlockMatcher.match(config, "95588", "您的验证码是 123456"))
    }

    @Test
    fun whitelistWinsOverBlacklist() {
        val config = SmsBlockConfig(
            enabled = true,
            rules = listOf(rule(BlockTarget.Segment, "955")),
            whitelist = listOf("95588"),
        )
        assertNull(SmsBlockMatcher.match(config, "95588", "工商银行验证码 123456"))
        assertEquals(BlockAction.Skip, SmsBlockMatcher.match(config, "95599", "农行营销")?.action)
    }

    @Test
    fun recordOnlyActionStillReportsHit() {
        val config = SmsBlockConfig(
            enabled = true,
            rules = listOf(rule(BlockTarget.Segment, "1069", action = BlockAction.Record)),
        )
        val hit = SmsBlockMatcher.match(config, "10690001", "随便")
        assertEquals(BlockAction.Record, hit?.action)
    }

    @Test
    fun disabledRuleIsIgnored() {
        val config = SmsBlockConfig(
            enabled = true,
            rules = listOf(rule(BlockTarget.Segment, "1069", enabled = false)),
        )
        assertNull(SmsBlockMatcher.match(config, "10690001", "随便"))
    }

    @Test
    fun firstMatchingRuleWins() {
        val first = rule(BlockTarget.Segment, "106", action = BlockAction.Record)
        val second = rule(BlockTarget.Segment, "1069", action = BlockAction.Skip)
        val config = SmsBlockConfig(enabled = true, rules = listOf(first, second))
        val hit = SmsBlockMatcher.match(config, "10690001", "随便")
        assertEquals(first.id, hit?.rule?.id)
        assertEquals(BlockAction.Record, hit?.action)
    }

    @Test
    fun brokenRegexDoesNotBlock() {
        val config = SmsBlockConfig(
            enabled = true,
            rules = listOf(rule(BlockTarget.ContentRegex, "([unclosed")),
        )
        assertNull(SmsBlockMatcher.match(config, "10690001", "随便"))
    }

    @Test
    fun emptySenderIsNotWhitelisted() {
        assertFalse(SmsBlockMatcher.isWhitelisted(SmsBlockConfig(whitelist = listOf("")), ""))
        assertTrue(SmsBlockMatcher.isWhitelisted(SmsBlockConfig(whitelist = listOf("95588")), "95588"))
    }

    @Test
    fun shortCodeWithCountryCodeIsNormalized() {
        // +86 短号：以前只在「去非数字后长于 11 位」时才去 86，短号带着国码就匹配不上规则
        assertEquals("10690000", SmsBlockMatcher.normalizeSender("+8610690000"))
        assertEquals("13800001111", SmsBlockMatcher.normalizeSender("+8613800001111"))
        assertEquals("10690000", SmsBlockMatcher.normalizeSender("1069 0000"))
        // 本来就以 86 开头但去完不足 5 位的，保持原样
        assertEquals("8612", SmsBlockMatcher.normalizeSender("8612"))

        val config = SmsBlockConfig(enabled = true, rules = listOf(rule(BlockTarget.Segment, "1069")))
        assertEquals(BlockAction.Skip, SmsBlockMatcher.match(config, "+8610690000", "营销短信")?.action)
    }

    @Test
    fun `好正则重复匹配复用同一编译结果`() {
        val first = SmsBlockMatcher.regex("1069\\d+")
        val second = SmsBlockMatcher.regex("1069\\d+")
        assertSame(first, second)
    }

    @Test
    fun `坏正则两次都放行 不被缓存钉住`() {
        // 坏正则每次都返回 null；即便带缓存也不能把一份失败结果钉住，仍按 fail-open 跳过
        assertNull(SmsBlockMatcher.regex("([unclosed"))
        assertNull(SmsBlockMatcher.regex("([unclosed"))
    }
}
