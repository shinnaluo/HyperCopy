package io.github.hypercopy.sms

/**
 * 从一条短信正文里挑出验证码。
 *
 * 逻辑照 ShortX 的「验证码提取综合」搬过来：先用关键词定位，再在全文里找 4-8 位验证码形状的串，
 * 取离关键词**最近**的那一个。关键词表覆盖简体 / 繁体 / 英文三种写法。
 *
 * 这里是纯函数，不碰 Android API，方便单测。
 */
object SmsCodeExtractor {

    /** 关键词按长度从长到短排，避免「验证代码」被「验证」这类短词抢先定位。 */
    private val KEYWORDS: List<String> = listOf(
        "验证代码", "校验代码", "检验代码", "激活代码", "确认代码", "动态代码", "安全代码",
        "驗證代碼", "校驗代碼", "檢驗代碼", "確認代碼", "激活代碼", "動態代碼",
        "验证码", "校验码", "检验码", "确认码", "激活码", "动态码", "安全码",
        "登入码", "认证码", "识别码", "短信口令", "动态密码", "交易码", "上网密码", "随机码", "动态口令",
        "驗證碼", "校驗碼", "檢驗碼", "確認碼", "激活碼", "動態碼",
        "登入碼", "認證碼", "識別碼",
        "Code", "code", "CODE",
    )

    /**
     * 4-8 位、要么纯数字要么字母数字混合（必须含字母且数字出现在前 5 位内）。
     * 前半段用来吃「A1B2C3」这类字母数字码，后半段用来吃纯数字验证码。
     */
    private val CODE_PATTERN = Regex(
        """((?=.*[a-zA-Z])(?=.{0,4}\d)[a-zA-Z0-9]{4,8})|(\d{4,8})""",
    )

    /**
     * @return 命中的验证码；没有任何关键词或没有任何候选时返回 null。
     */
    fun extract(text: String): String? {
        if (text.isBlank()) return null
        val matches = CODE_PATTERN.findAll(text).toList()
        if (matches.isEmpty()) return null

        var best: String? = null
        var bestDistance = Int.MAX_VALUE
        var bestAfterKeyword = false

        for (keyword in KEYWORDS) {
            var keywordIndex = text.indexOf(keyword)
            while (keywordIndex >= 0) {
                for (match in matches) {
                    val matchIndex = match.range.first
                    val distance = if (matchIndex >= keywordIndex) {
                        matchIndex - keywordIndex
                    } else {
                        keywordIndex - matchIndex
                    }
                    // 距离一样时优先取关键词后面的那个：「验证码 123456」不会被前面的订单号带跑
                    val afterKeyword = matchIndex >= keywordIndex
                    val better = distance < bestDistance ||
                        (distance == bestDistance && afterKeyword && !bestAfterKeyword)
                    if (better) {
                        best = match.value
                        bestDistance = distance
                        bestAfterKeyword = afterKeyword
                    }
                }
                keywordIndex = text.indexOf(keyword, keywordIndex + keyword.length)
            }
        }
        return best
    }

    /** 日志 / 活动记录里用，只留长度和末两位，避免把完整验证码写进本地文件。 */
    fun mask(code: String): String {
        if (code.length <= 2) return "*".repeat(code.length)
        return "*".repeat(code.length - 2) + code.takeLast(2)
    }
}