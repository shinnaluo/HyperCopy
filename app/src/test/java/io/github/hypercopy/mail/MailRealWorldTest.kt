package io.github.hypercopy.mail

import io.github.hypercopy.sms.SmsCodeExtractor
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 整封邮件（主题 + 正文拼在一起）形制的回归用例。
 *
 * [io.github.hypercopy.sms.SmsCodeRealWorldTest] 管短信，这份管邮件：邮件正文比短信长得多，
 * 里面还夹着页脚、退订链接、运单号、上一封的旧码，出错方式完全不一样。
 */
class MailRealWorldTest {

    private fun pick(text: String): String? = SmsCodeExtractor.extract(text)

    @Test
    fun `英文正文里码单独一行`() {
        val text = "Your GitHub verification code\n" +
            "Please enter this code to sign in to your account.\n" +
            "123456\n" +
            "This code will expire in 15 minutes. If you did not attempt to sign in, ignore this email.\n" +
            "You're receiving this email because a sign-in was attempted on your account."
        assertEquals("123456", pick(text))
    }

    @Test
    fun `银行正文带卡尾号和金额`() {
        val text = "【招商银行】转账验证\n" +
            "您正在向尾号6621的账户转账，金额 1,000.00 元，验证码 8842，5分钟内有效。\n" +
            "如非本人操作请致电 95555。"
        assertEquals("8842", pick(text))
    }

    @Test
    fun `码后面跟着运单号`() {
        assertEquals(
            "5521",
            pick("【顺丰速运】您的验证码是 5521。运单号 SF1234567890123 已发出，请注意查收。"),
        )
    }

    @Test
    fun `上一封的作废旧码与新码并存`() {
        val text = "登录验证\n" +
            "您上一次的验证码 309417 已过期。\n" +
            "新的验证码为 771234，10分钟内有效。"
        assertEquals("771234", pick(text))
    }

    @Test
    fun `只有作废码时宁可什么都不给`() {
        assertEquals(null, pick("您的验证码 309417 已过期，请重新获取。"))
    }

    @Test
    fun `按钮链接里带 code 参数`() {
        val text = "Verify your email\n" +
            "Click the button below to verify: https://mail.example.com/verify?code=887766&t=1\n" +
            "If the button does not work, copy this link into your browser."
        assertEquals("887766", pick(text))
    }

    @Test
    fun `页脚的长十六进制不会被当成码`() {
        val text = "验证码：482913\n" +
            "本邮件由系统自动发出，请勿回复。\n" +
            "Message-ID: 8f3a91c2d7b40e65a9f1c3d8b2e74a06@mail.example.com\n" +
            "Unsubscribe: https://example.com/u/9a8b7c6d5e4f3a2b1c0d"
        assertEquals("482913", pick(text))
    }

    @Test
    fun `全角数字码`() {
        assertEquals("123456", pick("【哔哩哔哩】动态验证码\n您的验证码为 １２３４５６，请勿泄露给他人。"))
    }

    @Test
    fun `有效期写成日期时间`() {
        assertEquals("661234", pick("验证码 661234\n有效期至 2026-12-16 23:59，逾期作废。"))
    }

    @Test
    fun `优惠码与登录码同时出现`() {
        val text = "您的登录验证码为 559201。\n" +
            "顺带一提：本周会员专享优惠码 VIP2026，全场八折，退订回T。"
        assertEquals("559201", pick(text))
    }

    @Test
    fun `英文 OTP 带括号`() {
        assertEquals(
            "4471",
            pick("Sign in to your account\nYour one-time password (OTP) is 4471. It expires in 10 minutes."),
        )
    }

    @Test
    fun `客服电话不会被当成码`() {
        val text = "【中国联通】验证码 112233（本次登录）。客服电话 400-820-8820，请勿向他人透露验证码。"
        assertEquals("112233", pick(text))
    }

    @Test
    fun `订单金额写在码前面`() {
        assertEquals("382910", pick("订单金额 899.00 元，验证码：382910，请在 15 分钟内完成支付。"))
    }

    @Test
    fun `英文提示语与码分两行`() {
        val text = "Security alert\n" +
            "To verify it's you, enter the code below:\n" +
            "654321\n" +
            "If you didn't request this, you can safely ignore this email."
        assertEquals("654321", pick(text))
    }

    @Test
    fun `Epic 的双重登入代码`() {
        val text = "你的双重登入代码：\n" +
            "496932\n" +
            "祺俊，您好：\n" +
            "您近期曾尝试从新设备、新浏览器或新地点登陆。\n" +
            "请使用以上代码完成登陆。了解详情。\n" +
            "如果发起人不是您本人，请更换您的密码。\n" +
            "感谢您！"
        assertEquals("496932", pick(text))
    }

    @Test
    fun `两位一段的英文码要拼回去`() {
        assertEquals("123456", pick("Your code is 12 34 56. Enter it to continue."))
    }
}