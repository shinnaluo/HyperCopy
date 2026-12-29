package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 验证码规则库的单测。
 *
 * 规则库是「谁先认出来就算谁的」，所以这里的断言既看码，也看是哪条规则认出来的——
 * 只断言码的话，把优先级改错了测试也发现不了。
 */
class SmsCodeRuleEngineTest {

    private val rules = BuiltinSmsCodeRules.rules

    private fun match(text: String) = SmsCodeRuleEngine.match(text, rules)

    @Test
    fun `银行短信由银行规则认出来`() {
        val result = match("【招商银行】您正在进行手机银行登录，验证码 831904，5分钟内有效。")
        assertEquals("831904", result?.code)
        assertEquals("银行", result?.rule?.name)
    }

    @Test
    fun `没写机构名的中文短信由通用规则兜底`() {
        val result = match("您的验证码是 4821，请勿告诉他人。")
        assertEquals("4821", result?.code)
        assertEquals("通用（中文）", result?.rule?.name)
    }

    @Test
    fun `英文短信取六位数字码`() {
        val result = match("Use code 731284 to sign in. It expires in 10 minutes.")
        assertEquals("731284", result?.code)
        assertEquals("通用（英文）", result?.rule?.name)
    }

    @Test
    fun `八位日期不会被当成验证码`() {
        // 20261221 在通用规则的 4-8 位区间里，但它是日期，不该被认成码
        assertNull(match("您的验证码是 20261221"))
    }

    @Test
    fun `全角数字按半角认`() {
        val result = match("您的验证码是 ８３１９０４")
        assertEquals("831904", result?.code)
    }

    @Test
    fun `工行与移动的验证密码写法也能认出码`() {
        val bank = match("您的手机号验证业务短信验证密码：123456，（短信编号：1001），请勿泄露短信验证码。【工商银行】")
        assertEquals("123456", bank?.code)
        assertEquals("银行", bank?.rule?.name)

        val carrier = match("【中国移动客户端】验证密码：037481。您正在中国移动线上渠道办理业务。")
        assertEquals("037481", carrier?.code)
        assertEquals("运营商", carrier?.rule?.name)
    }

    @Test
    fun `证券基金保险短信由专项规则认出来`() {
        val result = match("【华泰证券】您正在登录涨乐财富通，验证码 612038，请勿泄露。")
        assertEquals("612038", result?.code)
        assertEquals("证券基金保险", result?.rule?.name)
    }

    @Test
    fun `出行与航旅短信由专项规则认出来`() {
        val result = match("【铁路12306】您的验证码为 726451，请勿告知他人。")
        assertEquals("726451", result?.code)
        assertEquals("出行与航旅", result?.rule?.name)
    }

    @Test
    fun `企业办公短信由专项规则认出来`() {
        val result = match("【钉钉】验证码 583920，用于登录钉钉账号。")
        assertEquals("583920", result?.code)
        assertEquals("企业办公", result?.rule?.name)
    }

    @Test
    fun `游戏与教育短信各归各的规则`() {
        val game = match("【米哈游】您的验证码为 481902，5 分钟内有效。")
        assertEquals("游戏", game?.rule?.name)
        val edu = match("【学信网】您的验证码是 630517，请勿泄露。")
        assertEquals("教育", edu?.rule?.name)
    }

    @Test
    fun `海外服务短信由专项规则认出来`() {
        val result = match("Your PayPal verification code is 731284.")
        assertEquals("731284", result?.code)
        assertEquals("海外服务", result?.rule?.name)
    }

    @Test
    fun `关掉规则后它不再参与匹配`() {
        val disabled = rules.map { if (it.id == "sms.general.cn") it.copy(enabled = false) else it }
        assertNull(SmsCodeRuleEngine.match("您的验证码是 4821，请勿告诉他人。", disabled))
    }

    @Test
    fun `自定义规则优先级更高时先认`() {
        val custom = SmsCodeRule(
            id = "custom.corp",
            name = "自家公司",
            keywords = listOf("员工登录"),
            shapes = setOf(CodeShape.Digits),
            minLength = 6,
            maxLength = 6,
            priority = 200,
            builtin = false,
            example = "员工登录验证码 556677",
        )
        val result = SmsCodeRuleEngine.match("员工登录验证码 556677，10 分钟内有效", rules + custom)
        assertEquals("556677", result?.code)
        assertEquals("自家公司", result?.rule?.name)
    }

    @Test
    fun `正则规则只取捕获组`() {
        val custom = SmsCodeRule(
            id = "custom.regex",
            name = "正则规则",
            keywords = emptyList(),
            shapes = setOf(CodeShape.Digits),
            minLength = 4,
            maxLength = 8,
            regex = """PIN:\s*(\d{4})""",
            priority = 300,
            builtin = false,
        )
        val result = SmsCodeRuleEngine.match("Your PIN: 4587", rules + custom)
        assertEquals("4587", result?.code)
    }

    @Test
    fun `只认字母数字混合的规则不会被纯数字顶掉`() {
        val alnumOnly = SmsCodeRule(
            id = "custom.alnum",
            name = "混合码",
            keywords = listOf("code"),
            shapes = setOf(CodeShape.Alnum),
            minLength = 6,
            maxLength = 6,
            priority = 400,
            builtin = false,
        )
        // 六位纯数字不该算混合码；文本里也没有混合码，所以这条规则一无所获
        assertNull(SmsCodeRuleEngine.match("code 123456", listOf(alnumOnly)))
        assertEquals("A1B2C3", SmsCodeRuleEngine.match("code A1B2C3", listOf(alnumOnly))?.code)
    }

    @Test
    fun `关键词后面隔一句话也能取到码`() {
        // 关键词后面余下一整句再给码，60 字窗口要够长
        val result = match("【中国移动】您本次登录的动态密码为 604218，如非本人操作请忽略本短信。")
        assertEquals("604218", result?.code)
        assertEquals("运营商", result?.rule?.name)
    }

    @Test
    fun `关键词本身是号段时不当成验证码`() {
        // 10086 / 12306 这类关键词本身就是数字，窗口从关键词起算时不能把它当成码
        val carrier = match("【10086】您的短信验证码为 884213，请勿转发。")
        assertEquals("884213", carrier?.code)

        val travel = match("【12306】您的验证码为 726451，5 分钟内有效。")
        assertEquals("726451", travel?.code)
    }

    @Test
    fun `内置规则 id 不重复`() {
        val ids = BuiltinSmsCodeRules.rules.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    // ---- v1.370：规则库补上老提取器早有的四道闸。以下每一条都是「规则库自己原来的错码」 ----

    @Test
    fun `码在关键词窗口之外时不会把号段当验证码`() {
        // 60 字窗口里没有码，退回全篇扫描；全篇这一遍原来不跳过关键词本身，于是取到了 12306
        val result = match(
            "【铁路12306】您正在办理改签业务，本次操作需要身份核验。为保障账户安全，请勿向任何人透露您的验证码。您的验证码为 726451。",
        )
        assertEquals("726451", result?.code)
    }

    @Test
    fun `打码手机号的尾号不是验证码`() {
        assertNull(match("【携程】验证码已发送至 138****8888，请查收。"))
    }

    @Test
    fun `已作废的旧码不取`() {
        val result = match("【携程】您上一次的验证码 309417 已过期，新的验证码为 771234。")
        assertEquals("771234", result?.code)
    }

    @Test
    fun `前面贴着订单积分航班这类标签的数字不取`() {
        assertNull(match("【淘宝】您的订单 582014 已发货，请注意查收。"))
        assertNull(match("【中国移动】您可用积分 604218 兑换好礼，回复 TD 退订。"))
        assertNull(match("【携程】您预订的航班号 1234 已值机，祝您旅途愉快。"))
        assertNull(match("【浙江政务服务】您有一笔社保缴费记录 726451，请登录查看。"))
    }

    @Test
    fun `加了闸之后正常验证码照旧能认出来`() {
        assertEquals("831904", match("【招商银行】您正在进行手机银行登录，验证码 831904，5分钟内有效。")?.code)
        assertEquals("4821", match("您的验证码是 4821，请勿告诉他人。")?.code)
        assertEquals("493817", match("Your GitHub verification code is 493817.")?.code)
        // 正文别处提过「订单」不影响紧跟关键词的码：标签只往前看 14 个字
        assertEquals(
            "958127",
            match("【京东】您的订单 582014 已发货，如需修改收货信息请用验证码 958127 登录。")?.code,
        )
    }

    @Test
    fun `GitHub 构建失败邮件里的提交号不算验证码`() {
        // 真机记录里的原文：规则「开发者平台」认 GitHub 关键词、允许 6-8 位字母数字，
        // 于是结尾的 commit 短哈希被当成码
        val text = "[shinnaluo/Mishka] Run failed: Build - ci/fork-pipeline (03716b4)\n" +
            "GitHub Actions workflow run failed. View workflow run"
        assertNull(match(text))
    }

    // ---- v1.7.15 之后：自定义正则与老提取器 pickCustom 口径对齐 ----

    private fun regexRule(pattern: String) = SmsCodeRule(
        id = "custom.regex.align",
        name = "正则规则",
        keywords = emptyList(),
        shapes = setOf(CodeShape.Digits),
        minLength = 4,
        maxLength = 8,
        regex = pattern,
        priority = 300,
        builtin = false,
    )

    @Test
    fun `正则规则第一个匹配是日期时继续往下找`() {
        // 手抖写成 `\d{8}` 的经典场景：第一条能匹上的是有效期。以前 find 一次就返回，
        // 派发链路拿到日期，兜底链路（pickCustom 跳过日期）拿到真码，两条链路两个结果
        val result = SmsCodeRuleEngine.match(
            "有效期至 20261210，您的验证码 482913",
            listOf(regexRule("""\d{6,8}""")),
        )
        assertEquals("482913", result?.code)
    }

    @Test
    fun `正则规则第一个匹配是空捕获组时继续往下找`() {
        // `code:\s*(\d{0,6})` 在第二段没写码时会先匹到一个空组；空匹配不能把整条规则作废
        val result = SmsCodeRuleEngine.match(
            "code: , code: 482913",
            listOf(regexRule("""code:\s*(\d{0,6})""")),
        )
        assertEquals("482913", result?.code)
    }

    @Test
    fun `正则规则全是日期形状时宁可不给码`() {
        // 与 pickCustom 一致：跳过以后没有候选就返回 null，不把日期塞给剪贴板
        assertNull(SmsCodeRuleEngine.match("有效期至 20261210", listOf(regexRule("""\d{8}"""))))
    }

    @Test
    fun `坏正则规则跳过不抛异常且不缓存空结果`() {
        // 正则写不通按 fail-open 跳过；坏正则不进缓存，第二次匹配仍走跳过分支，不抛异常
        val bad = regexRule("""\d{""")
        assertNull(SmsCodeRuleEngine.match("您的验证码 482913", listOf(bad)))
        assertNull(SmsCodeRuleEngine.match("您的验证码 482913", listOf(bad)))
    }

    @Test
    fun `同一正则规则重复匹配复用缓存仍出码`() {
        val good = regexRule("""code:\s*(\d{6})""")
        assertEquals("482913", SmsCodeRuleEngine.match("code: 482913", listOf(good))?.code)
        assertEquals("482913", SmsCodeRuleEngine.match("code: 482913", listOf(good))?.code)
    }

    @Test
    fun `短哈希形状的候选一律不算码`() {
        assertTrue(SmsCodeGuards.looksLikeShortHash("03716b4"))
        assertTrue(SmsCodeGuards.looksLikeShortHash("c0ffee11"))
        // 纯十六进制字母没有数字，形状上更不像码，也不算
        assertFalse(SmsCodeGuards.looksLikeShortHash("cafebabe"))
        // 纯数字码、大写字母码、超长一律不受影响
        assertFalse(SmsCodeGuards.looksLikeShortHash("493817"))
        assertFalse(SmsCodeGuards.looksLikeShortHash("4938AB"))
        assertFalse(SmsCodeGuards.looksLikeShortHash("03716b4ff"))
    }
}
