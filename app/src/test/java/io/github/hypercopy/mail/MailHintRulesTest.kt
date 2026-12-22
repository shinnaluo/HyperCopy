package io.github.hypercopy.mail

import io.github.hypercopy.data.mail.MailHintRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 词表从代码里搬出去之后要守住的两件事：
 * 1. 归一化（去空白、统一小写、去重）——匹配时统一 lowercase，词表里混着大写等于白存；
 * 2. 词表被清空时退回内置 —— 云端包下发一份空表，不能让邮箱判据整个哑掉。
 */
class MailHintRulesTest {

    @Test
    fun `归一化会去空白去重并统一小写`() {
        val rules = MailHintRules.Default.withStrong(listOf("  Code ", "code", "CODE", "", "  "))
        assertEquals(listOf("code"), rules.strong)
    }

    @Test
    fun `自定义强词能命中`() {
        val rules = MailHintRules.Default.withStrong(listOf("身份确认"))
        assertEquals(
            MailIntent.MailHint.Strong,
            MailIntent.hintOf("请完成身份确认", "某银行", rules),
        )
    }

    @Test
    fun `负向词只否决弱意图`() {
        val rules = MailHintRules.Default.withNegative(listOf("会员日"))
        // 弱词命中 + 负向词命中 → 不收信
        assertEquals(MailIntent.MailHint.None, MailIntent.hintOf("会员日登录领券", "", rules))
        // 强词优先：负向词再多也不该压掉明写着的验证码
        assertEquals(MailIntent.MailHint.Strong, MailIntent.hintOf("会员日验证码", "", rules))
    }

    @Test
    fun `词表被清空时退回内置`() {
        val empty = MailHintRules(strong = emptyList(), weak = emptyList(), negative = emptyList())
        assertTrue(MailIntent.hasCodeIntent("您的验证码是 1234", empty))
        assertTrue(MailIntent.shouldPoll("您的验证码是 1234", empty))
        assertFalse(MailIntent.isNoise("双十一大促", empty))
    }
}
