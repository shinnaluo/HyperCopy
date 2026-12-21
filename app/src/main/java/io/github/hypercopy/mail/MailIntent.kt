package io.github.hypercopy.mail

/**
 * 「这条邮件通知值不值得动手」的判据。
 *
 * 通知监听原来的逻辑是：正文里没有数字，就去 OCR 通知自带的大图，认不出再催一次 IMAP。
 * 问题是营销邮件几乎每条都符合「没有数字」——促销图、新品海报、发票通知，全都会被拉去跑
 * ML Kit（几百毫秒到几秒）再顺手拨一次 IMAP。一天十几封广告，等于十几轮白干。
 *
 * 现在按三个字段分别判，不再把发件人、主题、摘要拼成一大串一起匹配——拼在一起等于放水：
 * 发件人叫「XX 验证中心」的话，它发的每封营销邮件都会被当成发码邮件。
 *
 * - [MailHint.Strong]：主题里就写着「验证码 / verification code」这类词，几乎可以确定在发码；
 * - [MailHint.Weak]：只写到「登录 / 安全提醒 / sign-in」这类间接说法，值得收一次信看看；
 * - [MailHint.None]：不像发码，交给定时轮询兜底。
 *
 * 弱词还要过一道负向词否决：主题里带着「促销 / 领券 / 退订 / invoice」的，八成是营销，
 * 哪怕同时出现「账户」「security」也不该触发收信。
 */
internal object MailIntent {

    /** 一条通知值不值得往下走。 */
    enum class MailHint {
        /** 主题明确在发码：可以动 OCR、可以立刻收信。 */
        Strong,

        /** 主题像是账号/安全类邮件：值得收一次信，但不值得动 OCR。 */
        Weak,

        /** 不像发码：不催收信、不动 OCR。 */
        None,
    }

    /**
     * 强意图词：出现任意一个就认为这封可能在发码。
     *
     * 含繁体写法（QQ 邮箱的繁体模板）、以及常见英文邮件客户端的措辞。
     */
    private val KEYWORDS = listOf(
        "验证码", "驗證碼", "校验码", "校驗碼", "检证码", "驗証碼",
        "动态码", "動態碼", "动态密码", "動態密碼",
        "安全码", "安全碼", "确认码", "確認碼", "激活码", "激活碼",
        "登录码", "登入碼", "认证码", "認證碼", "校验代码", "驗證代碼",
        "口令", "一次性密码", "一次性密碼", "验证密码", "驗證密碼",
        "verification code", "verify code", "security code", "passcode",
        "one-time", "one time code", "otp", "2fa", "two-factor",
        "verification", "verify your", "sign-in code", "login code",
        "single-use code", "confirmation code", "access code",
    )

    /**
     * 弱词：用来回答「这封要不要立刻去收一次」，判据比 [KEYWORDS] 松。
     *
     * 强词是「这封八成就是验证码」，弱词只是「这封有点关系」——邮件主题很少会把「验证码」
     * 三个字写全，Gmail 常写 “Security alert”、“New sign-in”，国内银行常写「登录提醒」
     * 「身份校验」。漏掉的代价是晚 15 分钟（定时轮询仍在跑），误判的代价是多拨一次 IMAP。
     */
    private val POLL_HINTS = listOf(
        "验证", "驗證", "校验", "校驗", "登录", "登入", "帳号", "帐号", "账号", "账户", "帐户", "賬戶",
        "安全提醒", "安全通知", "异常登录", "異常用戶", "身份", "激活", "激活碼",
        "绑定", "綁定", "重置", "找回", "确认", "確認", "解锁", "解鎖",
        "code", "verif", "sign in", "sign-in", "signin", "log in", "login", "logon",
        "security", "secure", "passcode", "password", "otp", "auth", "alert", "one-time",
    )

    /**
     * 负向词：命中就否决弱词。
     *
     * 只否决弱词，不动强词——「验证码」出现在促销邮件主题里的概率低到可以忽略，
     * 但「账户 / 安全 / 登录」这些词在营销标题里到处都是（“登录领券”“账户安全月”）。
     */
    private val NEGATIVE_HINTS = listOf(
        "促销", "促銷", "优惠", "優惠", "折扣", "领券", "領券", "红包", "紅包", "满减", "滿減",
        "大促", "秒杀", "秒殺", "包邮", "包郵", "新品", "上新", "特价", "特價", "限时", "限時",
        "活动", "活動", "中奖", "中獎", "抽奖", "抽獎", "积分", "積分", "会员日", "會員日",
        "退订", "退訂", "订阅", "訂閱", "电子报", "電子報", "营销", "營銷", "广告", "廣告",
        "账单", "帳單", "对账", "對賬", "发票", "發票", "工资", "工資", "物流", "发货", "發貨",
        "unsubscribe", "newsletter", "promotion", "promo", " sale", "sale ", "discount",
        "coupon", "offer", "deals", "invoice", "receipt", "statement", "shipped", "shipping",
    )

    /**
     * 这条通知值不值得往下走。
     *
     * @param subject 主题行（邮件 App 的通知正文位，通常就是「主题 + 首行摘要」）
     * @param sender 发件人（通知标题位）
     */
    fun hintOf(subject: CharSequence?, sender: CharSequence?): MailHint {
        val subjectText = subject?.toString().orEmpty()
        val senderText = sender?.toString().orEmpty()
        // 强词两个字段都认：发件人写着“XX 验证服务”的时候，它发的确实可能是码
        if (hasCodeIntent(subjectText) || hasCodeIntent(senderText)) return MailHint.Strong
        // 弱词只认主题：发件人叫「Microsoft 帐户团队」不代表这封在发码，拿它放水等于白判
        if (subjectText.isNotBlank() && shouldPoll(subjectText) && !isNoise(subjectText)) {
            return MailHint.Weak
        }
        return MailHint.None
    }

    /**
     * 这段文本像不像发码——强词或弱词命中都算。
     *
     * 保留单参数版本：日志、诊断页这些「只看一段文本」的地方还在用。
     */
    fun shouldPoll(text: CharSequence?): Boolean {
        if (text.isNullOrBlank()) return false
        if (hasCodeIntent(text)) return true
        val lower = text.toString().lowercase()
        return POLL_HINTS.any { lower.contains(it) }
    }

    /** 这段文本像不像营销 / 账单 / 物流：用来否决弱词。 */
    fun isNoise(text: CharSequence?): Boolean {
        if (text.isNullOrBlank()) return false
        val lower = text.toString().lowercase()
        return NEGATIVE_HINTS.any { lower.contains(it) }
    }

    /**
     * 正文（或标题）里有没有「发码」的意图。
     *
     * 大小写不敏感；中文不分大小写，英文统一 `lowercase` 后比。
     */
    fun hasCodeIntent(text: CharSequence?): Boolean {
        if (text.isNullOrBlank()) return false
        val lower = text.toString().lowercase()
        return KEYWORDS.any { lower.contains(it) }
    }
}
