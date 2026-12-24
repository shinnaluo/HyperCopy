package io.github.hypercopy.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 输入框判定的口径测试：这里的每条断言都是「真机上填错地方」或「该填不填」的一个具体形态。 */
class CodeFieldPolicyTest {

    private val typeNull = 0
    private val classText = 0x00000001
    private val classNumber = 0x00000002
    private val classPhone = 0x00000003
    private val classDatetime = 0x00000004

    @Test
    fun `没拿到输入框信息时返回未知`() {
        assertEquals(CodeFieldPolicy.Kind.Unknown, CodeFieldPolicy.kindOf(-1, null, null, null))
    }

    @Test
    fun `inputType 为零说明没有可编辑输入框`() {
        assertEquals(CodeFieldPolicy.Kind.None, CodeFieldPolicy.kindOf(typeNull, null, null, null))
    }

    @Test
    fun `数字框与电话框都算验证码框`() {
        assertEquals(CodeFieldPolicy.Kind.Number, CodeFieldPolicy.kindOf(classNumber, null, null, null))
        assertEquals(CodeFieldPolicy.Kind.Number, CodeFieldPolicy.kindOf(classPhone, null, null, null))
    }

    @Test
    fun `文案里带验证码字样就算验证码框`() {
        assertEquals(
            CodeFieldPolicy.Kind.Worded,
            CodeFieldPolicy.kindOf(classText, "请输入验证码", null, null),
        )
        assertEquals(
            CodeFieldPolicy.Kind.Worded,
            CodeFieldPolicy.kindOf(classText, null, "otp_input", null),
        )
        assertEquals(
            CodeFieldPolicy.Kind.Worded,
            CodeFieldPolicy.kindOf(classText, null, null, "imeOptions=verification"),
        )
    }

    @Test
    fun `普通文本框归到其他类`() {
        assertEquals(CodeFieldPolicy.Kind.Other, CodeFieldPolicy.kindOf(classText, "搜索", null, null))
        assertEquals(CodeFieldPolicy.Kind.Other, CodeFieldPolicy.kindOf(classText, "邮政编码", null, null))
        assertEquals(CodeFieldPolicy.Kind.Other, CodeFieldPolicy.kindOf(classText, null, null, null))
        assertEquals(CodeFieldPolicy.Kind.Other, CodeFieldPolicy.kindOf(classDatetime, null, null, null))
    }

    @Test
    fun `没有输入框时不填 其余情况都填`() {
        assertFalse(CodeFieldPolicy.shouldFill(CodeFieldPolicy.Kind.None))
        assertTrue(CodeFieldPolicy.shouldFill(CodeFieldPolicy.Kind.Unknown))
        assertTrue(CodeFieldPolicy.shouldFill(CodeFieldPolicy.Kind.Number))
        assertTrue(CodeFieldPolicy.shouldFill(CodeFieldPolicy.Kind.Worded))
        assertTrue(CodeFieldPolicy.shouldFill(CodeFieldPolicy.Kind.Other))
    }

    @Test
    fun `只有数字框和验证码框才允许替用户提交`() {
        assertTrue(CodeFieldPolicy.shouldSubmit(CodeFieldPolicy.Kind.Number))
        assertTrue(CodeFieldPolicy.shouldSubmit(CodeFieldPolicy.Kind.Worded))
        assertFalse(CodeFieldPolicy.shouldSubmit(CodeFieldPolicy.Kind.Other))
        assertFalse(CodeFieldPolicy.shouldSubmit(CodeFieldPolicy.Kind.Unknown))
        assertFalse(CodeFieldPolicy.shouldSubmit(CodeFieldPolicy.Kind.None))
    }
}
