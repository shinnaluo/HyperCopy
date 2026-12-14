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