package io.github.hypercopy.mail

/**
 * 「这条邮件通知值不值得动手」的判据。
 *
 * 通知监听原来的逻辑是：正文里没有数字，就去 OCR 通知自带的大图，认不出再催一次 IMAP。
 * 问题是营销邮件几乎每条都符合「没有数字」——促销图、新品海报、发票通知，全都会被拉去跑
 * ML Kit（几百毫秒到几秒）再顺手拨一次 IMAP。一天十几封广告，等于十几轮白干。
 *
 * 这里用一个很窄的意图词表先过一道：只有像「这次是让你填码」的邮件才继续往下走。
 * 词表刻意保守——宁可漏掉一封（15 分钟的定时轮询仍会覆盖），也不让每封广告都触发 OCR。
 */
internal object MailIntent {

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
        "口令", "一次性密码", "一次性密碼",
        "verification code", "verify code", "security code", "passcode",
        "one-time", "one time code", "otp", "2fa", "two-factor",
        "verification", "verify your", "sign-in code", "login code",
    )

    /**
     * 主题/正文弱词：用来回答「这封要不要立刻去收一次」，判据比 [KEYWORDS] 松。
     *
     * 强词是「这封八成就是验证码」，弱词只是「这封有点关系」——邮件主题很少会把「验证码」
     * 三个字写全，Gmail 常写 “Security alert”、“New sign-in”，国内银行常写「登录提醒」
     * 「身份校验」。漏掉的代价是晚 15 分钟（定时轮询仍在跑），误判的代价是多拨一次 IMAP。
     */
    private val POLL_HINTS = listOf(
        "验证", "驗證", "校验", "校驗", "登录", "登入", "帳号", "帐号", "账号", "账户", "帐户", "賬戶",
        "安全提醒", "安全通知", "异常登录", "異常用戶", "身份", "动态码", "動態碼",
        "口令", "激活", "激活碼", "绑定", "綁定", "重置", "找回", "确认", "確認",
        "code", "verif", "sign in", "sign-in", "signin", "log in", "login", "logon",
        "security", "secure", "passcode", "password", "otp", "auth", "alert", "one-time",
    )

    /**
     * 这条邮件通知值不值得立刻收一次信。
     *
     * 只看主题/正文这一串文本：命中任何强词或弱词就算。以前这里是无条件催收信，
     * 促销、发货、账单通知照样触发一轮「查一次 + 连查 5 次」，一天几十次白白拨号。
     */
    fun shouldPoll(text: CharSequence?): Boolean {
        if (text.isNullOrBlank()) return false
        if (hasCodeIntent(text)) return true
        val lower = text.toString().lowercase()
        return POLL_HINTS.any { lower.contains(it) }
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