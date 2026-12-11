package io.github.hypercopy.sms

/**
 * 从一条短信正文里挑出验证码。
 *
 * 关键词定位 + 邻近匹配的思路来自 ShortX 的「验证码提取综合」，具体的候选筛选与打分照
 * XposedSmsCode 的 `SmsCodeUtils` 移植，比早先「谁离关键词近就取谁」稳得多：
 *
 * 1. 中英文分流——中文短信按「字母数字码」找，英文短信按「纯数字码」找，英文里找不到再退回字母数字；
 * 2. 前后加边界断言——`123456.231` 这种小数、12 位订单号不会被截出一段当验证码；
 * 3. 去空白重试——`7 9 4 7 0 6` 被空格拆开的短信，先去掉所有空白再匹配一遍；
 * 4. 30 字符邻近窗口——离关键词太远的候选先排除，一个都没有时才退回全部候选，而不是直接判失败；
 * 5. 匹配度分级——6 位纯数字最高，4 位纯数字次之，其他纯数字、字母数字混合、纯字母依次降低，
 *    同级再比距离，距离相同取关键词**后面**那个；日期形状（4 位年份、8 位日期）直接排除。
 *
 * 用户可以在设置里追加关键词、换掉验证码正则——内置表再全也总有漏的公司写法。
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
     * 中文短信用的形状：4-8 位字母数字，前后都不能紧挨着字母数字。
     *
     * 边界断言是关键。没有它，`202312345678` 会被截出前 8 位，`123456.231` 会把小数点前面那段
     * 当验证码——这类误判在账单、物流短信里非常常见。
     */
    private val ALNUM_PATTERN = Regex("""(?<![a-zA-Z0-9])[a-zA-Z0-9]{4,8}(?![a-zA-Z0-9])(?!\.[0-9])""")

    /**
     * 英文短信用的形状：4-8 位纯数字，前后不挨数字，后面还不能接「.数字」。
     *
     * 最后那个 `(?!\.[0-9])` 是小数的补丁：`1234.56` 里的 `1234` 会被它挡掉，
     * 而 `code is 8888.` 这种句号结尾仍然能过。
     */
    private val DIGIT_PATTERN = Regex("""(?<![0-9])[0-9]{4,8}(?![0-9])(?!\.[0-9])""")

    private val HAS_CHINESE = Regex("""[\u4e00-\u9fa5]""")

    /** 候选离关键词超过这么多字符就算「不挨着」。 */
    private const val NEAR_WINDOW = 30

    private const val LEVEL_DATE = -1
    private const val LEVEL_LETTERS = 0
    private const val LEVEL_ALNUM = 1
    private const val LEVEL_DIGITS = 2
    private const val LEVEL_DIGITS_4 = 3
    private const val LEVEL_DIGITS_6 = 4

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
        // 自定义关键词排前面：用户特意加的，命中优先于内置那些通用词
        val keywords = if (extraKeywords.isEmpty()) {
            KEYWORDS
        } else {
            extraKeywords.sortedByDescending { it.length } + KEYWORDS
        }
        val keyword = scanFirstKeyword(text, keywords) ?: return null
        if (customPattern != null) {
            // 自定义正则不区分中英文，原文本、去空白各试一次
            pick(text, keyword, customPattern)?.let { return it }
            return pick(stripSpaces(text), keyword, customPattern)
        }
        val chinese = HAS_CHINESE.containsMatchIn(text)
        return if (chinese) {
            // 中文短信里空格常常是排版噪声，先去空白试
            pick(stripSpaces(text), keyword, ALNUM_PATTERN)
                ?: pick(text, keyword, ALNUM_PATTERN)
        } else {
            // 英文短信原始文本优先（去空白会把相邻单词黏成一个长串），失败再退
            pick(text, keyword, DIGIT_PATTERN)
                ?: pick(stripSpaces(text), keyword, DIGIT_PATTERN)
                ?: pick(text, keyword, ALNUM_PATTERN)
        }
    }

    /** 设置页里那个「测试」用：带上用户当前的关键词和正则跑一遍。 */
    fun test(text: String, rawKeywords: String?, rawPattern: String?): String? {
        return extract(text, parseKeywords(rawKeywords), parsePattern(rawPattern))
    }

    /**
     * 正文里有没有验证码关键词。
     *
     * 用来区分「不是验证码短信」和「是验证码短信但没认出码」——后者才值得记一笔，
     * 也才说明规则或形态需要补。
     */
    fun hasKeyword(text: String, extraKeywords: List<String> = emptyList()): Boolean {
        if (text.isBlank()) return false
        val keywords = if (extraKeywords.isEmpty()) {
            KEYWORDS
        } else {
            extraKeywords + KEYWORDS
        }
        return scanFirstKeyword(text, keywords) != null
    }

    /**
     * 取正文里的公司签名：`【淘宝】`、`[Taobao]` 这类括号内的内容。
     *
     * 通知和记录页显示「淘宝」比显示 1069 开头的号码好认。
     */
    fun parseCompany(text: String): String {
        if (text.isBlank()) return ""
        return COMPANY_PATTERN.findAll(text)
            .map { it.value }
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .trim()
    }

    private val COMPANY_PATTERN = Regex("""(?<=【)[^】]{1,20}(?=】)|(?<=\[)[^\[\]]{1,20}(?=\])""")

    /** 日志 / 活动记录里用，只留长度和末两位，避免把完整验证码写进本地文件。 */
    fun mask(code: String): String {
        if (code.length <= 2) return "*".repeat(code.length)
        return "*".repeat(code.length - 2) + code.takeLast(2)
    }

    /** 第一个出现的关键词；都没有就返回 null。 */
    fun firstKeyword(text: String, extraKeywords: List<String> = emptyList()): String? {
        if (text.isBlank()) return null
        val keywords = if (extraKeywords.isEmpty()) KEYWORDS else extraKeywords + KEYWORDS
        return scanFirstKeyword(text, keywords)
    }

    /** 关键词列表已经拼好，直接扫。 */
    private fun scanFirstKeyword(text: String, keywords: List<String>): String? {
        var best: String? = null
        var bestIndex = Int.MAX_VALUE
        for (keyword in keywords) {
            val index = text.indexOf(keyword)
            if (index in 0 until bestIndex) {
                bestIndex = index
                best = keyword
                if (index == 0) break
            }
        }
        return best
    }

    /** 在给定文本里挑一个候选：先按邻近窗口过滤，再按匹配度、距离、前后顺序排名。 */
    private fun pick(text: String, keyword: String, pattern: Regex): String? {
        val keywordIndices = allIndices(text, keyword)
        if (keywordIndices.isEmpty()) return null
        val candidates = pattern.findAll(text)
            .map { it.value to it.range.first }
            .filter { it.first.isNotEmpty() }
            .toList()
        if (candidates.isEmpty()) return null

        // 关键词可能出现多次（签名里有、正文里又有），按最近的那次算距离
        fun minDistance(index: Int): Int = keywordIndices.minOf { distance(it, index) }
        fun isAfter(index: Int): Boolean = keywordIndices.any { index >= it }

        val near = candidates.filter { minDistance(it.second) <= NEAR_WINDOW }
        val pool = if (near.isEmpty()) candidates else near

        var best: String? = null
        var bestLevel = Int.MIN_VALUE
        var bestDistance = Int.MAX_VALUE
        var bestAfter = false
        for ((code, index) in pool) {
            val level = matchLevel(code)
            // 日期形状只用来排除，不参与兜底：以前整条短信只有日期时
            // （「验证码将在 20241210 前有效」），会把日期原样当验证码返回
            if (level < LEVEL_LETTERS) continue
            val dist = minDistance(index)
            val after = isAfter(index)
            val better = level > bestLevel ||
                (level == bestLevel && dist < bestDistance) ||
                (level == bestLevel && dist == bestDistance && after && !bestAfter)
            if (better) {
                best = code
                bestLevel = level
                bestDistance = dist
                bestAfter = after
            }
        }
        return best
    }

    private fun allIndices(text: String, keyword: String): List<Int> {
        if (keyword.isEmpty()) return emptyList()
        val indices = mutableListOf<Int>()
        var index = text.indexOf(keyword)
        while (index >= 0) {
            indices.add(index)
            index = text.indexOf(keyword, index + keyword.length)
        }
        return indices
    }

    private fun distance(a: Int, b: Int): Int = if (a >= b) a - b else b - a

    private fun matchLevel(code: String): Int {
        if (code.all { it.isDigit() }) {
            // 年月日形状的数字多半是日期，排在所有验证码后面，宁可不选也别选错
            if (isDateLike(code)) return LEVEL_DATE
            return when (code.length) {
                6 -> LEVEL_DIGITS_6
                4 -> LEVEL_DIGITS_4
                else -> LEVEL_DIGITS
            }
        }
        if (code.all { it.isLetter() }) return LEVEL_LETTERS
        return LEVEL_ALNUM
    }

    /** `2024` 这种年份、`20231210` 这种日期；其余数字一律当验证码候选。 */
    private fun isDateLike(code: String): Boolean {
        if (code.length == 4) {
            val year = code.toIntOrNull() ?: return false
            return year in 1900..2099
        }
        if (code.length == 8) {
            val year = code.substring(0, 4).toIntOrNull() ?: return false
            val month = code.substring(4, 6).toIntOrNull() ?: return false
            val day = code.substring(6, 8).toIntOrNull() ?: return false
            return year in 1900..2099 && month in 1..12 && day in 1..31
        }
        return false
    }

    private fun stripSpaces(text: String): String = text.replace(Regex("""\s+"""), "")
}