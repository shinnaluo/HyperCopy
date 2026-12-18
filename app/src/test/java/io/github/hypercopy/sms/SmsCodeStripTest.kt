package io.github.hypercopy.sms

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 验证码文本的空白压缩。
 *
 * 零宽字符插在数字中间时，视觉上看不出任何区别，但会把「连续数字」切断，
 * 于是「482 193」在正则眼里变成了两个数；全角空格同理。这条路径一条短信要压两三次，
 * 顺手把正则提成常量后，行为必须一模一样。
 */
class SmsCodeStripTest {

    @Test
    fun `普通空格与换行全部去掉`() {
        assertEquals("您的验证码482193", SmsCodeExtractor.stripSpaces("您的验证码 482 193\n"))
    }

    @Test
    fun `零宽字符与全角空格一并去掉`() {
        val text = "482\u200b193\u200c\u200d\ufeff\u3000"
        assertEquals("482193", SmsCodeExtractor.stripSpaces(text))
    }

    @Test
    fun `没有空白时原样返回`() {
        assertEquals("482193", SmsCodeExtractor.stripSpaces("482193"))
    }
}
