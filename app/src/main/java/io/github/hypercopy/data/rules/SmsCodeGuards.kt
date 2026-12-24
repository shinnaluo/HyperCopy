package io.github.hypercopy.data.rules

/**
 * 验证码候选的四道否决闸。
 *
 * 规则库（[SmsCodeRuleEngine]）和老的提取器（`SmsCodeExtractor`）本来是两套判据：
 * 规则库只认「关键词 + 形状 + 长度」，老提取器还有紧邻、打码尾号、已过期、订单语境这几道。
 * 规则库排在前面、命中就返回，于是老提取器那层安全网被绕过去了——一条「您的订单 582014 已发货」
 * 会把订单号写进剪贴板、再自动填进输入框。
 *
 * 这里把四道闸抽出来两边共用，判据只留一份，改一处两边同时生效。
 * 全部是纯函数，不碰 Android API。
 */
internal object SmsCodeGuards {

    /** 打码用的符号：`138****8888`、`138＊＊8888`、`138××××8888`。 */
    private val MASK_MARKS = charArrayOf('*', '＊', '×')

    /**
     * 这个候选是不是「打码手机号的尾号」。
     *
     * 「验证码已发送至 138****8888，请查收」这类通知里，`8888` 的形状完全符合 4 位验证码，
     * 不挡就会被当成码复制/填入，用户粘进去永远是错的。判据看前面：紧挨着一串打码符号、
     * 打码符号之前又是数字，就是手机号尾号。
     *
     * 只认「数字 + 掩码 + 候选」这一种结构，`**123456**`（加粗残留）不会被误伤。
     */
    fun isMaskedTail(text: String, index: Int): Boolean {
        var i = index - 1
        if (i < 0 || text[i] !in MASK_MARKS) return false
        while (i >= 0 && text[i] in MASK_MARKS) i--
        return i >= 0 && text[i].isDigit()
    }

    /**
     * 7～8 位、全小写的十六进制串当成 git 短哈希，不是验证码。
     *
     * 起因是一条 GitHub Actions 的失败邮件：主题 `[owner/repo] Run failed: Build - ci/xxx (03716b4)`，
     * 末尾那个 `03716b4` 是 commit 短哈希，形状却是「6～8 位字母数字混合」——规则库里
     * 「开发者平台」那条（关键词含 GitHub、允许 Alnum 6-8 位）正好吃下它，于是提交号被
     * 复制进剪贴板、还进了活动记录。
     *
     * 判据卡得比较死：长度 7～8、只由 `0-9a-f` 组成、数字和字母都得有。真正的验证码
     * 极少长成小写十六进制（要 6～8 位、字母还全落在 a-f 之间），而 commit 短哈希全是这样。
     */
    fun looksLikeShortHash(value: String): Boolean {
        if (value.length !in 7..8) return false
        if (!value.all { it in '0'..'9' || it in 'a'..'f' }) return false
        return value.any { it.isDigit() } && value.any { it in 'a'..'f' }
    }

    /**
     * 紧跟在候选后面这几个字里出现「已过期」这类字样，说明这串是**作废的旧码**。
     *
     * 通知邮件经常把上一次的码和新码一起写：「您上一次的验证码 309417 已过期，新的验证码为 771234」。
     * 旧码形状完全合法、还比新码更靠近第一个关键词，不挡就会被复制过去。
     *
     * 只认「已经作废」的表述（已过期 / 已失效 / 已作废 / expired），不认「有效」「expire in 15 minutes」
     * 这种还没过期的时间说明，否则会把唯一的码也否掉。
     */
    private val EXPIRED_PATTERN = Regex("""(?i)(已过期|已失效|已作废|已经过期|\bexpired\b|no longer valid)""")

    private const val EXPIRED_WINDOW = 24

    fun looksExpired(text: String, from: Int): Boolean {
        val end = minOf(text.length, from + EXPIRED_WINDOW)
        if (from >= end) return false
        return EXPIRED_PATTERN.containsMatchIn(text.substring(from, end))
    }

    /**
     * 候选**前面紧贴着**的是「不是验证码」的标签：订单号、积分、航班号、余额……
     *
     * 规则库原来只认「关键词在正文里 + 数字够长」，「可用积分 604218 兑换好礼」「航班号 1234 已值机」
     * 「订单 582014 已发货」全都命中，而老提取器靠紧邻与语境判据给的是 null。
     *
     * 只看前面 [LABEL_WINDOW] 个字，所以正常短信里「验证码 123456」前面是「验证码」，
     * 哪怕正文别处提过订单也不会被误伤；反过来「订单 582014」前面就是订单，直接否掉。
     */
    private val LABEL_STOP_PATTERN = Regex(
        """(?i)(订单|单号|运单|快递|物流|流水|交易号|编号|序号|积分|余额|金额|应还|实付|应付|价格|费用|运费|""" +
            """发票|退款|记录|航班|车次|车牌|尾号|卡号|账号|手机号|电话|客服|会员|""" +
            """\border\b|\bref\b|reference|invoice|tracking|receipt|amount|total|phone|\btel\b|support|price|balance|points)""",
    )

    private const val LABEL_WINDOW = 10

    fun looksLikeNonCodeLabel(text: String, index: Int): Boolean {
        if (index <= 0) return false
        val start = (index - LABEL_WINDOW).coerceAtLeast(0)
        return LABEL_STOP_PATTERN.containsMatchIn(text.substring(start, index))
    }

    /**
     * 长串附近的「这不是验证码」信号：订单号、快递单、发票、金额、手机号、客服电话。
     *
     * 只用来否掉长 token（9 位以上），常规的 4–8 位数字不受影响——
     * 否则「本次验证码 123456，订单号 903412」这类正文会整条失效。
     */
    private val STOP_PATTERN = Regex(
        """(?i)(订单|单号|运单|快递|物流|流水|交易号|发票|退款|金额|实付|价格|客服|电话|手机|联系|""" +
            """\border\b|\bref\b|reference|invoice|tracking|receipt|amount|total|phone|\btel\b|support|price)""",
    )

    fun inStopContext(text: String, index: Int, window: Int): Boolean {
        val start = (index - window).coerceAtLeast(0)
        val end = (index + window).coerceAtMost(text.length)
        return STOP_PATTERN.containsMatchIn(text.substring(start, end))
    }
}
