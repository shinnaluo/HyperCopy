package io.github.hypercopy.sms

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 真实短信形制的回归用例。
 *
 * [SmsCodeExtractorTest] 是按规则逐个写的，这份是把整条短信原文贴进来，按「用户实际会收到什么」
 * 校验最终抽出来的那串。两者互补：改了形状、分级、否定窗口里的任何一处，这里先炸。
 */
class SmsCodeRealWorldTest {

    private fun pick(text: String): String? = SmsCodeExtractor.extract(text)

    @Test
    fun `京东六位码带退订尾巴`() {
        assertEquals("8462", pick("【京东】验证码：8462，切勿泄露。本条含退订回T"))
    }

    @Test
    fun `中文是字后跟六位码`() {
        assertEquals("123456", pick("您的验证码是 123456 ，5分钟内有效"))
    }

    @Test
    fun `英文长句带句号`() {
        assertEquals("456789", pick("[Tencent] Your verification code is 456789. Do not share it."))
    }

    @Test
    fun `四位码旁边有七位订单号`() {
        assertEquals("4821", pick("验证码4821（5分钟有效），订单号9034123"))
    }

    @Test
    fun `动态码`() {
        assertEquals("7712", pick("【美团】动态码 7712，请勿转发"))
    }

    @Test
    fun `校验码为`() {
        assertEquals("668899", pick("校验码为 668899，您正在进行转账"))
    }

    @Test
    fun `字母数字混合码`() {
        assertEquals("A1B2C3", pick("验证码：A1B2C3"))
    }

    @Test
    fun `空格拆成单个数字的码要拼回去`() {
        assertEquals("5566", pick("您的登录验证码为 5 5 6 6，请勿告诉他人"))
    }

    @Test
    fun `前导零的六位码`() {
        assertEquals("008921", pick("【中国银行】验证码：008921"))
    }

    @Test
    fun `四位码后面跟有效期`() {
        assertEquals("1234", pick("验证码 1234 有效期10分钟"))
    }

    @Test
    fun `英文code加有效期`() {
        assertEquals("9876", pick("Use code 9876 to verify. Expires in 10 minutes."))
    }

    @Test
    fun `英文OTP`() {
        assertEquals("552211", pick("Your OTP is 552211"))
    }

    @Test
    fun `全角数字`() {
        assertEquals("5566", pick("验证码：５５６６"))
    }

    @Test
    fun `打码手机号尾号不是验证码`() {
        assertEquals(null, pick("验证码已发送至 138****8888，请查收"))
    }

    @Test
    fun `全角星号打码的尾号也不是验证码`() {
        assertEquals(null, pick("验证码已发送至 138＊＊8888，请查收"))
    }

    @Test
    fun `叉号打码的尾号也不是验证码`() {
        assertEquals(null, pick("验证码已发送至 138××××8888，请查收"))
    }

    @Test
    fun `打码手机号旁边的真码仍然取得到`() {
        assertEquals("7351", pick("验证码7351已发送至 138****8888，请查收"))
    }
}