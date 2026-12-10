package io.github.hypercopy.sms

/**
 * 从一条短信正文里挑出验证码。
 *
 * 逻辑照 ShortX 的「验证码提取综合」搬过来：先用关键词定位，再在全文里找 4-8 位验证码形状的串，
 * 取离关键词**最近**的那一个。关键词表覆盖简体 / 繁体 / 英文三种写法。
 *
 * 用户可以在设置里追加自己的关键词、换掉验证码正则——内置表再全也总有漏的公司写法，
 * 这两项就是把漏的地方补掉。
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
     * 把设置里存的那串文本拆成关键词：逗号、顿号、分号、换行都当分隔符。
     *
     * 顺手去掉空项和纯空白项——用户多敲一个逗号不该让一个空关键词去匹配整篇正文。
     */
    fun parseKeywords(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(',', '，', '、', ';', '；', '\n', '\r')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    /** 用户自定义的正则解析不出来就返回 null，让调用方退回内置那条，别让整条链路因为手误失效。 */
    fun parsePattern(raw: String?): Regex? {
        if (raw.isNullOrBlank()) return null
        return runCatching { Regex(raw) }.getOrNull()
    }

    /**
     * @param extraKeywords 用户在设置里追加的关键词。
     * @param customPattern 用户自定义的验证码正则，null 或非法时用内置的。
     * @return 命中的验证码；没有任何关键词或没有任何候选时返回 null。
     */
    fun extract(
        text: String,
        extraKeywords: List<String> = emptyList(),
        customPattern: Regex? = null,
    ): String? {
        if (text.isBlank()) return null
        val pattern = customPattern ?: CODE_PATTERN
        val matches = pattern.findAll(text).filter { it.value.isNotEmpty() }.toList()
        if (matches.isEmpty()) return null

        // 自定义关键词排前面：用户特意加的，命中优先于内置那些通用词
        val keywords = if (extraKeywords.isEmpty()) {
            KEYWORDS
        } else {
            extraKeywords.sortedByDescending { it.length } + KEYWORDS
        }

        var best: String? = null
        var bestDistance = Int.MAX_VALUE
        var bestAfterKeyword = false

        for (keyword in keywords) {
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

    /** 设置页里那个「测试」用：带上用户当前的关键词和正则跑一遍。 */
    fun test(text: String, rawKeywords: String?, rawPattern: String?): String? {
        return extract(text, parseKeywords(rawKeywords), parsePattern(rawPattern))
    }

    /** 日志 / 活动记录里用，只留长度和末两位，避免把完整验证码写进本地文件。 */
    fun mask(code: String): String {
        if (code.length <= 2) return "*".repeat(code.length)
        return "*".repeat(code.length - 2) + code.takeLast(2)
    }
}