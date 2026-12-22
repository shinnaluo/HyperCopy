package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 验证码规则的启停合并。
 *
 * 这里守的是两件曾经真出过的事：
 * 1. 关掉的内置规则不能从列表里消失——消失之后界面上就再也点不回来，只能清数据；
 * 2. 自定义规则的开关必须真能关掉——以前 `enabled` 既不落盘也不参与过滤，开关是个摆设。
 */
class SmsCodeRuleStateTest {

    private val builtin = BuiltinSmsCodeRules.rules

    private fun custom(id: String, enabled: Boolean = true) = SmsCodeRule(
        id = id,
        name = id,
        keywords = listOf("公司"),
        shapes = setOf(CodeShape.Digits),
        minLength = 6,
        maxLength = 6,
        priority = 90,
        builtin = false,
        enabled = enabled,
    )

    @Test
    fun 关掉的内置规则仍留在列表里只把开关置false() {
        val merged = mergeRuleStates(emptyList(), builtin, setOf("sms.bank"))
        assertEquals(builtin.size, merged.size)
        val bank = merged.first { it.id == "sms.bank" }
        assertFalse(bank.enabled)
        assertTrue(merged.first { it.id == "sms.wallet" }.enabled)
    }

    @Test
    fun 自定义规则排在前面且保留自己的开关() {
        val merged = mergeRuleStates(listOf(custom("c1", enabled = false), custom("c2")), builtin, emptySet())
        assertEquals("c1", merged.first().id)
        assertFalse(merged.first().enabled)
        assertTrue(merged[1].enabled)
    }

    @Test
    fun 关掉的自定义规则不参与匹配() {
        val merged = mergeRuleStates(listOf(custom("c1", enabled = false)), builtin, emptySet())
        // 自定义规则的关键词只在这条短信里出现，关掉之后应该一条都认不出来
        assertEquals(null, SmsCodeRuleEngine.match("公司登录 556677", merged))
        assertTrue(
            SmsCodeRuleEngine.match("公司登录 556677", mergeRuleStates(listOf(custom("c1")), builtin, emptySet())) != null,
        )
    }
}
