package io.github.hypercopy.mail

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「这条通知值不值得动 OCR / 拨一次 IMAP」的意图门。
 *
 * 判据太松等于没做（每封广告都往下走），太紧会漏掉真正的验证码邮件。
 * 这里把两类样本都钉住：命中词表的走流程，纯营销的必须被挡下。
 */
class MailIntentTest {

    @Test
    fun acceptsChineseCodeIntent() {
        assertTrue(MailIntent.hasCodeIntent("您的验证码是 1234"))
        assertTrue(MailIntent.hasCodeIntent("【某某】校验码已发送"))
        assertTrue(MailIntent.hasCodeIntent("动态密码：请查收"))
        assertTrue(MailIntent.hasCodeIntent("安全码已更新"))
        assertTrue(MailIntent.hasCodeIntent("一次性密码（OTP）"))
    }

    @Test
    fun acceptsTraditionalChineseAndEnglish() {
        assertTrue(MailIntent.hasCodeIntent("您的驗證碼"))
        assertTrue(MailIntent.hasCodeIntent("Your verification code is ready"))
        assertTrue(MailIntent.hasCodeIntent("Sign-in code for your account"))
        assertTrue(MailIntent.hasCodeIntent("Here is your passcode"))
        assertTrue(MailIntent.hasCodeIntent("OTP: check the app"))
    }

    @Test
    fun rejectsMarketingAndTransactionalMail() {
        assertFalse(MailIntent.hasCodeIntent("双十一限时五折，点击查看"))
        assertFalse(MailIntent.hasCodeIntent("您的订单已发货"))
        assertFalse(MailIntent.hasCodeIntent("本月账单已出，请查收"))
        assertFalse(MailIntent.hasCodeIntent("New arrivals just dropped"))
        assertFalse(MailIntent.hasCodeIntent("Your monthly statement is ready"))
    }

    @Test
    fun handlesEmptyInput() {
        assertFalse(MailIntent.hasCodeIntent(null))
        assertFalse(MailIntent.hasCodeIntent(""))
        assertFalse(MailIntent.hasCodeIntent("   "))
    }

    @Test
    fun isCaseInsensitiveForEnglish() {
        assertTrue(MailIntent.hasCodeIntent("VERIFICATION CODE"))
        assertTrue(MailIntent.hasCodeIntent("One-Time Code"))
    }

    @Test
    fun 弱词只放行收信不放行OCR() {
        // 主题里写“Security alert / 登录提醒”的邮件八成在发码，值得收一次信；
        // 但没写「验证码」，不该花几百毫秒去跑 ML Kit
        assertTrue(MailIntent.shouldPoll("Security alert for your account"))
        assertTrue(MailIntent.shouldPoll("您有一次新的登录"))
        assertFalse(MailIntent.hasCodeIntent("Security alert for your account"))
    }

    @Test
    fun 促销发货账单通知不催收信() {
        assertFalse(MailIntent.shouldPoll("双十一大促 全场五折"))
        assertFalse(MailIntent.shouldPoll("您的包裹已发出"))
        assertFalse(MailIntent.shouldPoll("本月账单已出"))
        assertFalse(MailIntent.shouldPoll(""))
        assertFalse(MailIntent.shouldPoll(null))
    }
}
