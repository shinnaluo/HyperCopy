package io.github.hypercopy.sms

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SmsCodeDeduplicatorTest {

    @Before
    fun setUp() {
        SmsCodeDeduplicator.reset()
    }

    @Test
    fun sameSenderAndCodeWithinWindowIsDuplicate() {
        assertTrue(SmsCodeDeduplicator.accept("验证码 123456", "106900", "123456", 1_000))
        assertFalse(SmsCodeDeduplicator.accept("验证码 123456", "106900", "123456", 2_000))
    }

    @Test
    fun sameBodyWithinWindowIsDuplicate() {
        assertTrue(SmsCodeDeduplicator.accept("验证码 123456", "106900", "123456", 1_000))
        // 号码解析不同（一条带 +86、一条不带），正文一致也算重复
        assertFalse(SmsCodeDeduplicator.accept("验证码 123456", "+86106900", "123456", 2_000))
    }

    @Test
    fun resendAfterWindowIsAccepted() {
        assertTrue(SmsCodeDeduplicator.accept("验证码 123456", "106900", "123456", 1_000))
        assertTrue(SmsCodeDeduplicator.accept("验证码 123456", "106900", "123456", 40_000))
    }

    @Test
    fun secondRequestFromSameSenderIsAccepted() {
        // 用户重新点了「获取验证码」，正文不同、验证码也不同
        assertTrue(SmsCodeDeduplicator.accept("验证码 123456，5 分钟内有效", "106900", "123456", 1_000))
        assertTrue(SmsCodeDeduplicator.accept("验证码 654321，5 分钟内有效", "106900", "654321", 5_000))
    }

    @Test
    fun sameCodeFromDifferentSenderIsAccepted() {
        assertTrue(SmsCodeDeduplicator.accept("【甲】验证码 123456", "106900", "123456", 1_000))
        assertTrue(SmsCodeDeduplicator.accept("【乙】验证码 123456", "95588", "123456", 2_000))
    }

    @Test
    fun mailCodeAlreadySeenFromSmsIsDropped() {
        // 同一站点登录时短信和邮件各来一条，码是同一个：剪贴板只该被写一次
        assertTrue(SmsCodeDeduplicator.accept("【甲】验证码 123456", "106900", "123456", 1_000))
        assertFalse(SmsCodeDeduplicator.accept("验证码 123456", "QQ邮箱", "123456", 20_000, fromMail = true))
    }

    @Test
    fun smsCodeAlreadySeenFromMailIsDropped() {
        assertTrue(SmsCodeDeduplicator.accept("验证码 654321", "QQ邮箱", "654321", 1_000, fromMail = true))
        assertFalse(SmsCodeDeduplicator.accept("【甲】验证码 654321", "106900", "654321", 30_000))
    }

    @Test
    fun crossChannelWindowExpires() {
        // 超过 60 秒就不再算同一条：用户可能是重新走了一遍登录
        assertTrue(SmsCodeDeduplicator.accept("验证码 123456", "106900", "123456", 1_000))
        assertTrue(SmsCodeDeduplicator.accept("验证码 123456", "QQ邮箱", "123456", 1_000 + 61_000L, fromMail = true))
    }

    @Test
    fun unrecognizedRecordIsThrottledPerSender() {
        assertTrue(SmsCodeDeduplicator.acceptMiss("106900", 1_000))
        // 同一家号码连着发营销短信，只留第一条，别把活动记录刷满
        assertFalse(SmsCodeDeduplicator.acceptMiss("106900", 60_000))
        // 换一家号码照常记
        assertTrue(SmsCodeDeduplicator.acceptMiss("95588", 61_000))
        // 过了 10 分钟窗口，同一家号码重新可以记
        assertTrue(SmsCodeDeduplicator.acceptMiss("106900", 1_000 + 10 * 60_000L + 1))
    }

    @Test
    fun blankSenderFallsBackToOneBucket() {
        assertTrue(SmsCodeDeduplicator.acceptMiss("", 1_000))
        assertFalse(SmsCodeDeduplicator.acceptMiss("", 2_000))
    }

    @Test
    fun imageMissHasItsOwnBucket() {
        // 「图片码未识别」和普通「未识别」分开限流：
        // 同一封图码邮件会先记图片那条，不该把同一来源的普通未识别也一起吃掉
        assertTrue(SmsCodeDeduplicator.acceptMiss("QQ邮箱", 1_000))
        assertTrue(SmsCodeDeduplicator.acceptMiss("ocr:QQ邮箱", 1_001))
        assertFalse(SmsCodeDeduplicator.acceptMiss("ocr:QQ邮箱", 2_000))
    }

    @Test
    fun sameMailCodeIsDroppedWhenPollRereadsItMinutesLater() {
        // 通知监听抓到了这一封，15 分钟后 IMAP 轮询又从头翻到同一封：
        // 正文不同（通知只有摘要）、发件人同名，只有「码相同」这一条能挡住
        assertTrue(SmsCodeDeduplicator.accept("【某站】验证码 123456", "QQ邮箱", "123456", 1_000, fromMail = true))
        assertFalse(
            SmsCodeDeduplicator.accept(
                "登录验证码：123456（10 分钟内有效）\n某站",
                "QQ邮箱",
                "123456",
                1_000 + 6 * 60_000L,
                fromMail = true,
            ),
        )
    }

    @Test
    fun mailRepeatWindowExpires() {
        assertTrue(SmsCodeDeduplicator.accept("验证码 123456", "QQ邮箱", "123456", 1_000, fromMail = true))
        // 超过 15 分钟：这已经是用户重新走了一遍登录，得放过去
        assertTrue(
            SmsCodeDeduplicator.accept(
                "验证码 123456",
                "QQ邮箱",
                "123456",
                1_000 + 16 * 60_000L,
                fromMail = true,
            ),
        )
    }

    @Test
    fun mailWindowDoesNotSwallowSmsResend() {
        // 邮件那条的长窗口只作用于邮件：短信重发同一个码仍然照常处理
        assertTrue(SmsCodeDeduplicator.accept("验证码 123456", "QQ邮箱", "123456", 1_000, fromMail = true))
        assertTrue(SmsCodeDeduplicator.accept("【甲】验证码 123456", "106900", "123456", 1_000 + 5 * 60_000L))
    }

    @Test
    fun clockGoingBackwardsDoesNotSwallowTheCode() {
        // 用户手动把时间往回改：差值是负数，不能因此判成重复
        assertTrue(SmsCodeDeduplicator.accept("验证码 123456", "106900", "123456", 1_000_000))
        assertTrue(SmsCodeDeduplicator.accept("验证码 123456", "106900", "123456", 500_000))
    }

    @Test
    fun windowBoundaryIsNotDuplicate() {
        assertTrue(SmsCodeDeduplicator.accept("验证码 123456", "106900", "123456", 1_000))
        // 正好 30 秒：窗口按半开区间算，落在边界上就已经过期
        assertTrue(SmsCodeDeduplicator.accept("验证码 123456", "106900", "123456", 31_000))
    }

    @Test
    fun missRateLimitAlsoIgnoresBackwardsClock() {
        assertTrue(SmsCodeDeduplicator.acceptMiss("106900", 1_000_000))
        assertTrue(SmsCodeDeduplicator.acceptMiss("106900", 900_000))
    }

    @Test
    fun twoSitesMailingAtOnceStillBlockTheRereadOfTheFirst() {
        // 换机登录时两个站点的验证码邮件前后脚到：先到的那个码不能因为「已经不是最近一条」就失忆。
        // IMAP 一会儿把先到那封再翻一遍，正文和通知摘要不一样，只有「码相同」这一条能挡住
        assertTrue(SmsCodeDeduplicator.accept("【甲】验证码 123456", "QQ邮箱", "123456", 1_000, fromMail = true))
        assertTrue(SmsCodeDeduplicator.accept("【乙】验证码 654321", "QQ邮箱", "654321", 6_000, fromMail = true))
        assertFalse(
            SmsCodeDeduplicator.accept(
                "您的验证码是 123456，10 分钟内有效。【甲】",
                "QQ邮箱",
                "123456",
                1_000 + 90_000L,
                fromMail = true,
            ),
        )
    }

    @Test
    fun twoSitesMailingAtOnceStillBlockTheSmsOfTheFirst() {
        // 同上，跨通道也不能只看「最后一条邮件」：乙站邮件把甲站顶掉之后，甲站那条同码短信照样该被挡
        assertTrue(SmsCodeDeduplicator.accept("【甲】验证码 123456", "QQ邮箱", "123456", 1_000, fromMail = true))
        assertTrue(SmsCodeDeduplicator.accept("【乙】验证码 654321", "QQ邮箱", "654321", 6_000, fromMail = true))
        assertFalse(SmsCodeDeduplicator.accept("【甲】验证码 123456", "106900", "123456", 40_000))
    }

    @Test
    fun codeSeenLongAgoDoesNotBlockForever() {
        // 记的是一串码，但每个码只在窗口内有效：过了 15 分钟同一个码再来（用户重新走了一遍登录）得放过去
        assertTrue(SmsCodeDeduplicator.accept("【甲】验证码 123456", "QQ邮箱", "123456", 1_000, fromMail = true))
        assertTrue(SmsCodeDeduplicator.accept("【乙】验证码 654321", "QQ邮箱", "654321", 6_000, fromMail = true))
        assertTrue(
            SmsCodeDeduplicator.accept(
                "【甲】验证码 123456",
                "QQ邮箱",
                "123456",
                1_000 + 20 * 60_000L,
                fromMail = true,
            ),
        )
    }

    @Test
    fun manyDistinctCodesDoNotRememberBeyondTheCap() {
        // 连着来一打不同的码：只记最近几个，最早的被挤出去，不会让表一直涨
        repeat(12) { index ->
            assertTrue(
                SmsCodeDeduplicator.accept(
                    "验证码 ${100000 + index}",
                    "QQ邮箱",
                    "${100000 + index}",
                    index * 1_000L,
                    fromMail = true,
                ),
            )
        }
        // 最早那个码已经被挤出记忆：它再来一次不会被当成重复（宁可多写一次，也不让表无上限地涨）
        assertTrue(SmsCodeDeduplicator.accept("验证码 100000", "QQ邮箱", "100000", 12_000))
    }
}
