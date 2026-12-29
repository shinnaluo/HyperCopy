package io.github.hypercopy.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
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
    fun picksNumberAfterVerificationPasswordKeyword() {
        // 工行与移动把验证码写成「验证密码」，关键词表里没有这条就整条短信都认不出
        assertEquals(
            "123456",
            SmsCodeExtractor.extract("短信验证密码：123456，（短信编号：1001），请勿泄露验证码。【工商银行】"),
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

    @Test
    fun prefersCodeRightAfterKeywordOverLongerOrderNumber() {
        // 4 位验证码紧跟关键词，6 位订单号在后面：以前按位数优先会给错码
        assertEquals("4821", SmsCodeExtractor.extract("验证码 4821，订单号 903412"))
    }

    @Test
    fun stillUsesDigitCountWhenNothingIsAdjacent() {
        // 关键词后面跟的是「发送至尾号」，紧邻规则不该触发，交给分级选 6 位的
        assertEquals(
            "123456",
            SmsCodeExtractor.extract("验证码发送至尾号 8888 的手机，本次验证码 123456"),
        )
    }

    @Test
    fun acceptsTenDigitCodeWhenAdjacent() {
        assertEquals("1234567890", SmsCodeExtractor.extract("验证码 1234567890"))
    }

    @Test
    fun findsKeywordSplitBySpaces() {
        // HTML 去标签曾把「验证码」拆成「验 证 码」，整封邮件因此判成没有关键词
        assertEquals("123456", SmsCodeExtractor.extract("您的验 证 码 123456，请勿泄露"))
        assertEquals(true, SmsCodeExtractor.hasKeyword("您的验 证 码 123456"))
    }

    @Test
    fun ignoresZeroWidthInsideCode() {
        assertEquals("482913", SmsCodeExtractor.extract("验证码 48\u200b2913"))
    }

    @Test
    fun handlesEnglishKeywordInAnyCase() {
        assertEquals("482913", SmsCodeExtractor.extract("Your OTP is 482913"))
        assertEquals("482913", SmsCodeExtractor.extract("VERIFICATION CODE: 482913"))
        assertEquals("482913", SmsCodeExtractor.extract("Your one-time password is 482913"))
        assertEquals("482913", SmsCodeExtractor.extract("Verification number 482913"))
    }

    @Test
    fun acceptsLongTokenWhenAdjacent() {
        // 企业 SSO / Cloudflare 那种 12-16 位数字 token
        assertEquals("12345678901234", SmsCodeExtractor.extract("验证码 12345678901234"))
        assertEquals("123456789012", SmsCodeExtractor.extract("验证码：123456789012"))
    }

    @Test
    fun doesNotTreatLongOrderNumberAsToken() {
        assertEquals("654321", SmsCodeExtractor.extract("订单号 2023121012345678，验证码 654321"))
    }

    @Test
    fun ignoresCouponCodeInPromoContext() {
        // 优惠码和验证码长得一样，靠上下文区分
        assertNull(SmsCodeExtractor.extract("Use code SAVE20 for 20% off your next order"))
        assertNull(SmsCodeExtractor.extract("Apply code WELCOME10 at checkout, 15% off"))
    }

    @Test
    fun keepsNumericCodeEvenWithPromoTail() {
        // 数字码不受促销语境影响：验证码邮件里带营销尾巴很常见
        assertEquals("123456", SmsCodeExtractor.extract("【示例】验证码 123456，新用户立减 20 元"))
    }

    @Test
    fun doesNotMistakeOfficeForPromo() {
        // `off` 做子串会把 Office / offer 算成促销，把真验证码一起丢掉
        assertEquals("AB12CD", SmsCodeExtractor.extract("Microsoft Office 365: your verification code is AB12CD"))
        assertEquals("AB12CD", SmsCodeExtractor.extract("Special offer! Your verification code is AB12CD"))
    }

    @Test
    fun acceptsSeparatorPlusConnectorGap() {
        // 「关键词 + 分隔符 + 连接词」这种组合以前判成不挨着，16 位 token 因此漏取
        assertEquals("12345678901234", SmsCodeExtractor.extract("Your verification code is: 12345678901234"))
    }

    @Test
    fun acceptsFullWidthDigits() {
        // 少数国产模板会写全角数字
        assertEquals("123456", SmsCodeExtractor.extract("验证码 １２３４５６"))
        assertEquals("AB12CD", SmsCodeExtractor.extract("驗證碼：ＡＢ１２ＣＤ"))
    }

    @Test
    fun extractsLongTokenByContext() {
        // 超过常规上限（数字 8 位 / 字母数字 12 位）的长串，只在关键词附近、且不在订单语境里才认
        assertEquals("a1b2c3d4e5f6a7b8", SmsCodeExtractor.extract("验证码 为 a1b2c3d4e5f6a7b8"))
        assertEquals("123456789012345678", SmsCodeExtractor.extract("验证码：123456789012345678"))
    }

    @Test
    fun doesNotTakeLongNumberInOrderContext() {
        // 18 位订单号贴着关键词也不认——错码比取不到更糟
        assertNull(SmsCodeExtractor.extract("验证码 提交后请在订单号 202312101234567890 中核对"))
    }

    @Test
    fun joinsCodeSplitBySpacesInEnglish() {
        assertEquals("123456789012", SmsCodeExtractor.extract("Your verification code is 1234 5678 9012"))
        assertEquals("12345678", SmsCodeExtractor.extract("Your Instagram code is 1234 5678"))
    }

    @Test
    fun doesNotTakePhoneNumberAsCode() {
        // 11 位手机号也满足「4–12 位字母数字」，靠语境挡掉
        assertNull(SmsCodeExtractor.extract("Your verification code is 13812345678, our support phone"))
    }

    @Test
    fun digitsOnlyModeSkipsAlphanumeric() {
        // 图片 OCR 只信纯数字：字母最容易认错
        assertNull(SmsCodeExtractor.extract("Your verification code is AB12CD", digitsOnly = true))
        assertEquals("482913", SmsCodeExtractor.extract("Your verification code is 482913", digitsOnly = true))
    }

    @Test
    fun doesNotTakeShortLinkPathAsCode() {
        // 「验证码：」后面紧跟的短链路径本身就是 4~24 位字母数字，形状和码一样。
        // 以前会把这个路径当码复制/填入，用户粘进去永远错。
        assertNull(
            SmsCodeExtractor.extract("【淘宝】验证码：请查收。详情 https://m.tb.cn/h5Gk9QpLzA2 查看"),
        )
    }

    @Test
    fun doesNotTakeDigitsInsideUrlAsCode() {
        assertNull(SmsCodeExtractor.extract("您的验证码已发送，请在 https://x.cn/123456 查看"))
    }

    @Test
    fun doesNotTakeBareShortLinkPathAsCode() {
        // 短信里的短链经常不写协议
        assertNull(SmsCodeExtractor.extract("验证码请查收 m.tb.cn/h5Gk9QpLzA2"))
    }

    @Test
    fun stillPicksCodeWhenSmsAlsoCarriesLink() {
        assertEquals(
            "482913",
            SmsCodeExtractor.extract(
                "您的验证码 482913，5 分钟内有效。下载 App https://a.app.qq.com/o/simple.jsp?pkgname=com.taobao",
            ),
        )
    }

    @Test
    fun stillJoinsSplitCodeBesideLink() {
        assertEquals(
            "794706",
            SmsCodeExtractor.extract("【某某】验证码 7 9 4 7 0 6，详见 https://x.cn/9F8e7D6c"),
        )
    }

    @Test
    fun linkRightAfterEnglishKeywordIsIgnored() {
        assertEquals(
            "8731",
            SmsCodeExtractor.extract("Your code is 8731. Open https://example.com/verify/9931AbCd"),
        )
    }

    @Test
    fun `英文邮编不是验证码`() {
        // `postcode` 里的 `code` 是子串，不是关键词：这条就是普通物流通知
        assertNull(
            SmsCodeExtractor.extract("Your parcel was delivered to postcode 200433 today."),
        )
    }

    @Test
    fun `英文条码不是验证码`() {
        assertNull(SmsCodeExtractor.extract("Item 3, barcode 6901234567890 has been shipped."))
    }

    @Test
    fun `整词 code 仍然认`() {
        assertEquals("482913", SmsCodeExtractor.extract("Your verification code: 482913"))
    }

    @Test
    fun `复数 codes 也认`() {
        assertEquals("771234", SmsCodeExtractor.extract("Use one of your backup codes: 771234"))
    }

    @Test
    fun `passcode 认`() {
        assertEquals("4821", SmsCodeExtractor.extract("Your passcode is 4821"))
    }

    @Test
    fun `中文关键词不受整词限制`() {
        assertEquals("123456", SmsCodeExtractor.extract("验证码：123456"))
    }


    @Test
    fun `关键词被方括号包住仍按紧邻取码`() {
        // 以前 `】` 挡在中间，「紧跟关键词」失效，退回打分后被 6 位订单号顶掉
        assertEquals("4821", SmsCodeExtractor.extract("【验证码】4821，订单号 903412"))
    }

    @Test
    fun `关键词被圆括号包住`() {
        assertEquals("123456", SmsCodeExtractor.extract("验证码（123456）请勿告知他人"))
    }

    @Test
    fun `关键词被引号包住再加冒号`() {
        assertEquals("771234", SmsCodeExtractor.extract("「验证码」：771234"))
    }

    @Test
    fun `授权码也算关键词`() {
        assertEquals("482913", SmsCodeExtractor.extract("您的支付授权码为 482913，请勿泄露"))
    }

    @Test
    fun `繁体授权码也算关键词`() {
        assertEquals("665544", SmsCodeExtractor.extract("您的授權碼為 665544"))
    }


    @Test
    fun `方括号里是模板标签时不算公司名`() {
        // v1.183 起 `【验证码】4821` 能正常取码，但签名解析会把「验证码」当来源，
        // 活动记录和通知文案就变成「验证码 · 验证码」
        assertEquals("", SmsCodeExtractor.parseCompany("【验证码】4821，订单号 903412"))
        assertEquals("", SmsCodeExtractor.parseCompany("【校验码】771234"))
    }

    @Test
    fun `真正的公司签名照旧`() {
        assertEquals("中国银行", SmsCodeExtractor.parseCompany("【中国银行】验证码 482913，请勿泄露"))
    }

    @Test
    fun `订单号与会员号这类伪码不当验证码`() {
        // 只有伪码、真码是「点链接查看」时，宁可不给，也不要给一个能提交但永远不对的数字
        assertNull(SmsCodeExtractor.extract("您的订单号 903412 已发货，验证码请点击链接查看"))
        assertNull(SmsCodeExtractor.extract("您已成为本店会员，会员号 668899，验证码请看短信详情"))
    }

    @Test
    fun `真码和伪码同框时取真码`() {
        assertEquals("4821", SmsCodeExtractor.extract("验证码 4821，订单号 903412"))
        assertEquals("4821", SmsCodeExtractor.extract("验证码 4821，会员号 903412，请勿泄露"))
        assertEquals("123456", SmsCodeExtractor.extract("【XX商城】验证码 123456，会员号 668899，5 分钟内有效"))
    }

    @Test
    fun `自定义正则带前缀时只取捕获组，不要把前缀当码`() {
        // 用户把正则写成「验证码(\\d{6})」，整段匹配是「验证码123456」。
        // 以前直接拿整段当码写剪贴板、填输入框，粘进去永远错。
        assertEquals(
            "123456",
            SmsCodeExtractor.extract(
                "【某银行】验证码123456，5 分钟内有效，请勿泄露",
                customPattern = Regex("验证码(\\d{6})"),
            ),
        )
    }

    @Test
    fun `自定义正则取小写字母码，不被内置的全大写判据挡住`() {
        // 内置形状判据要求纯字母码必须全大写（避免把英文单词当码），
        // 但用户自己写了正则，就等于明说了这一段是码，不该再套那条判据
        assertEquals(
            "abcdef",
            SmsCodeExtractor.extract(
                "您的验证码是 abcdef，5 分钟内有效",
                customPattern = Regex("验证码是\\s*([a-z]{6})"),
            ),
        )
    }

    @Test
    fun `自定义正则命中日期时跳过，接着找下一个`() {
        // 宽松写法（只写 \d{6,8}）第一个匹到的是有效期里的日期，跳过它取后面的真码
        assertEquals(
            "482913",
            SmsCodeExtractor.extract(
                "验证码将在 20241210 前有效，本次验证码 482913",
                customPattern = Regex("(\\d{6,8})"),
            ),
        )
    }

    @Test
    fun `自定义正则只匹到日期时宁可不给`() {
        // 只有日期、没有真码：给一个日期当验证码，比什么都不给更糟
        assertNull(
            SmsCodeExtractor.extract(
                "验证码将在 20241210 前有效，请注意查收",
                customPattern = Regex("(\\d{8})"),
            ),
        )
    }

    @Test
    fun `自定义正则遇到空捕获组继续往下找`() {
        assertEquals(
            "888999",
            SmsCodeExtractor.extract(
                "验证码：，备用验证码：888999",
                customPattern = Regex("验证码：(\\d*)"),
            ),
        )
    }

    @Test
    fun `parsePattern 空与空白返回 null`() {
        assertNull(SmsCodeExtractor.parsePattern(null))
        assertNull(SmsCodeExtractor.parsePattern(""))
        assertNull(SmsCodeExtractor.parsePattern("   "))
    }

    @Test
    fun `parsePattern 好正则重复返回同一编译结果`() {
        val first = SmsCodeExtractor.parsePattern("\\d{6}")
        val second = SmsCodeExtractor.parsePattern("\\d{6}")
        assertSame(first, second)
    }

    @Test
    fun `parsePattern 坏正则 fail-open 返回 null`() {
        assertNull(SmsCodeExtractor.parsePattern("([unclosed"))
    }
}
