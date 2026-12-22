package io.github.hypercopy.ui.pages.smscode

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 验证码规则列表里那条示例摘要。
 *
 * 背景：`SettingsRow` 的 summary 只是普通 `Text`，没有行数上限。示例原文里既有换行、
 * 又有整句话，直接塞进去一条规则能撑成四五行，整张卡片的节奏全被打散。
 * 这里钉住「压成一行 + 超长截断」这两条。
 */
class SmsRuleExampleSnippetTest {

    @Test
    fun `空示例不占位`() {
        assertEquals("", smsRuleExampleSnippet(""))
        assertEquals("", smsRuleExampleSnippet("   \n  "))
    }

    @Test
    fun `换行与连续空白压成单个空格`() {
        assertEquals(
            "您的验证码是 4821， 请勿 告诉他人。",
            smsRuleExampleSnippet("您的验证码是\n4821，\t请勿  告诉他人。"),
        )
    }

    @Test
    fun `刚好等于上限时不加省略号`() {
        val text = "a".repeat(SMS_RULE_EXAMPLE_MAX_CHARS)
        assertEquals(text, smsRuleExampleSnippet(text))
    }

    @Test
    fun `超长截断并打省略号`() {
        val long = "验证码 831904，5分钟内有效。".repeat(6)
        assertTrue("样例本身要超过上限，否则测不到截断", long.length > SMS_RULE_EXAMPLE_MAX_CHARS)
        val snippet = smsRuleExampleSnippet(long)
        assertTrue("长度要收在上限内", snippet.length <= SMS_RULE_EXAMPLE_MAX_CHARS + 1)
        assertTrue("末尾要有省略号", snippet.endsWith("…"))
    }

    @Test
    fun `上限为零时不显示示例`() {
        assertEquals("", smsRuleExampleSnippet("验证码 831904", maxChars = 0))
    }
}
