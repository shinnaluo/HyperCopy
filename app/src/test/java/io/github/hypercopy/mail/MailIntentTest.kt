package io.github.hypercopy.mail

import org.junit.Assert.assertEquals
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

    @Test
    fun 主题明写验证码算强信号() {
        assertEquals(
            MailIntent.MailHint.Strong,
            MailIntent.hintOf("Microsoft account security code", "Microsoft"),
        )
        assertEquals(
            MailIntent.MailHint.Strong,
            MailIntent.hintOf("【工商银行】您的验证密码", "工商银行"),
        )
    }

    @Test
    fun 双重登入代码算强信号() {
        // Epic 的双重验证邮件：标题只写「你的双重登入代码」，既没有「验证码」也没有英文 code。
        // 以前只命中弱词「登入」，要占掉每小时 6 次配额里的一个；明写「登入代码」就该直接算强信号
        assertEquals(
            MailIntent.MailHint.Strong,
            MailIntent.hintOf("你的双重登入代码", "Epic Games"),
        )
    }

    @Test
    fun 只写登录提醒算弱信号() {        assertEquals(
            MailIntent.MailHint.Weak,
            MailIntent.hintOf("Security alert for your account", "Microsoft"),
        )
        assertEquals(
            MailIntent.MailHint.Weak,
            MailIntent.hintOf("您有一次新的登录", "某某银行"),
        )
    }

    @Test
    fun 发件人带验证字样不放水() {
        // 发件人叫「XX 验证中心」不代表这封在发码：弱词只认主题
        assertEquals(
            MailIntent.MailHint.None,
            MailIntent.hintOf("本周精选好物", "极验验证中心"),
        )
        // 但发件人明写“验证码服务”这种强词仍然算——它发的确实可能是码
        assertEquals(
            MailIntent.MailHint.Strong,
            MailIntent.hintOf("请查收", "某某验证码中心"),
        )
    }

    @Test
    fun 营销主题压过登录安全这类弱词() {
        assertEquals(MailIntent.MailHint.None, MailIntent.hintOf("登录领券，满 199 减 50", "某商城"))
        assertEquals(MailIntent.MailHint.None, MailIntent.hintOf("账户安全月：限时活动来袭", "某支付"))
        assertEquals(MailIntent.MailHint.None, MailIntent.hintOf("Your invoice is ready", "Billing"))
    }

    @Test
    fun 强信号不受负向词影响() {
        // 极少数「验证码」出现在促销标题里也不能放过：漏码比多拨一次贵得多
        assertEquals(
            MailIntent.MailHint.Strong,
            MailIntent.hintOf("验证码已发送（本次含优惠券）", "某银行"),
        )
    }

    @Test
    fun `构建失败通知不算发码邮件`() {
        // 真机记录：GitHub Actions 的失败邮件被当成验证码邮件，提交号进了剪贴板
        assertTrue(
            MailIntent.isWorkNotice(
                "[shinnaluo/Mishka] Run failed: Build - ci/fork-pipeline (03716b4)\n" +
                    "Build / Build APK Failed in 26 minutes and 30 seconds",
            ),
        )
        assertFalse(MailIntent.isWorkNotice("您的 GitHub 验证码是 493817，10 分钟内有效"))
        // 「build」「commit」这种普通词不能当判据：正经验证码邮件里也会出现
        assertFalse(MailIntent.isWorkNotice("Use this code to finish your build setup: 493817"))
    }
}
