package io.github.hypercopy.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmsCodeExtractorTest {

    @Test
    fun picksNumberAfterChineseKeyword() {
        assertEquals(
            "123456",
            SmsCodeExtractor.extract("【淘宝】验证码 123456，5 分钟内有效，请勿泄露。"),
        )
    }

    @Test
    fun picksNumberAfterEnglishKeyword() {
        assertEquals("8888", SmsCodeExtractor.extract("Your code is 8888. Do not share it."))
    }

    @Test
    fun prefersClosestMatchOverEarlierNumber() {
        // 前面的订单号比验证码长且更早出现，但离关键词更远
        assertEquals(
            "654321",
            SmsCodeExtractor.extract("订单 202312345678 已受理，验证码 654321"),
        )
    }

    @Test
    fun picksAlphanumericCode() {
        assertEquals("A1B2C3", SmsCodeExtractor.extract("验证码：A1B2C3"))
    }

    @Test
    fun handlesTraditionalChinese() {
        assertEquals("9527", SmsCodeExtractor.extract("您的驗證碼是 9527，請於五分鐘內輸入"))
    }

    @Test
    fun returnsNullWithoutKeyword() {
        assertNull(SmsCodeExtractor.extract("您的快递已到菜鸟驿站，取件码 8823"))
    }

    @Test
    fun returnsNullForBlankText() {
        assertNull(SmsCodeExtractor.extract("   "))
    }

    @Test
    fun maskKeepsOnlyLastTwoDigits() {
        assertEquals("****56", SmsCodeExtractor.mask("123456"))
        assertEquals("**34", SmsCodeExtractor.mask("1234"))
    }

    @Test
    fun ignoresDecimalAsWholeNumber() {
        // 金额 1234.56 不该被截成 1234
        assertEquals(
            "778899",
            SmsCodeExtractor.extract("支付金额 1234.56 元，验证码 778899"),
        )
        assertNull(SmsCodeExtractor.extract("验证码 1234.56 已扣款"))
    }

    @Test
    fun doesNotTruncateLongOrderNumber() {
        assertEquals(
            "654321",
            SmsCodeExtractor.extract("订单号 2023121012345678，验证码 654321"),
        )
    }

    @Test
    fun joinsCodeSplitBySpaces() {
        assertEquals("794706", SmsCodeExtractor.extract("【豆包】验证码 7 9 4 7 0 6，5 分钟内有效"))
    }

    @Test
    fun deprioritizesDateLikeNumber() {
        assertEquals(
            "482910",
            SmsCodeExtractor.extract("2024 年 12 月 10 日，您的验证码 482910"),
        )
    }

    @Test
    fun refusesDateOnlyCandidate() {
        // 整条只有日期型候选时宁可返回 null，也不能把 20241210 当验证码交给用户
        assertNull(SmsCodeExtractor.extract("您的验证码将在 20241210 前有效"))
    }

    @Test
    fun parsesCompanySignature() {
        assertEquals("淘宝", SmsCodeExtractor.parseCompany("【淘宝】验证码 123456"))
        assertEquals("Taobao Taobao", SmsCodeExtractor.parseCompany("[Taobao] code 8888 [Taobao]"))
        assertEquals("", SmsCodeExtractor.parseCompany("验证码 123456"))
    }
}