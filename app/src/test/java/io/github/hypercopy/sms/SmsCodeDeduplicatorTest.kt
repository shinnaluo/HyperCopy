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
}