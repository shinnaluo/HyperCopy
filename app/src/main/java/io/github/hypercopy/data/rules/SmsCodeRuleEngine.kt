package io.github.hypercopy.data.rules

/**
 * 验证码规则匹配。
 *
 * 按 [SmsCodeRule.priority] 从高到低逐条试，第一条出码就停——和信驿 Relay 的规则包同一个思路：
 * 专项规则（银行、运营商、开发者平台）压在上面，通用规则压在最下面兜底。
 *
 * 纯函数、不碰 Android API，单测可以直接喂短信正文。
 */
object SmsCodeRuleEngine {

    /** 关键词后面看多远。验证码短信基本都是「验证码 123456」这种紧邻写法，60 字足够覆盖一句话。 */
    private const val WINDOW = 60

    fun match(text: String, rules: List<SmsCodeRule>): SmsCodeMatch? {
        if (text.isBlank()) return null
        // orderBy 而不是 sortedBy：同优先级的相对顺序按列表原样保留（自定义规则排在前面），
        // 免得两条同分规则每次匹配结果都不同
        val ordered = rules.filter { it.enabled }
            .sortedWith(
                compareByDescending<SmsCodeRule> { it.priority }
                    .thenBy { it.builtin },
            )
        val normalized = normalizeWidth(text)
        val compact = stripSpaces(normalized)
        val views = listOf(normalized, compact)
        for (rule in ordered) {
            // 自定义正则：只按它取，不再看关键词和形状——用户既然写了正则，就按他的意思来
            val pattern = rule.regex?.takeIf { it.isNotBlank() }
            if (pattern != null) {
                val regex = cachedRegex(pattern)
                if (regex != null) {
                    views.forEach { view ->
                        matchByRegex(view, regex)?.let { return SmsCodeMatch(it, rule) }
                    }
                }
                continue
            }
            views.forEach { view ->
                matchByKeywords(view, rule)?.let { return SmsCodeMatch(it, rule) }
            }
        }
        return null
    }

    /**
     * 一条规则在给定文本里挑码：先看关键词后面那一小段，找不到再看全篇。
     *
     * 全篇这一遍同样要跳过关键词本身——窗口取不到码的短信（码在第 60 字之后）退回全篇扫描时，
     * 原来没有任何排除，「【铁路12306】…您的验证码为 726451」会把 `12306` 当成码。
     */
    private fun matchByKeywords(text: String, rule: SmsCodeRule): String? {
        val keywords = rule.keywords.filter { it.isNotBlank() }
        if (keywords.isEmpty()) return firstCodeIn(text, rule, emptyList())
        val window = keywordWindow(text, keywords) ?: return null
        return firstCodeIn(window, rule, keywords) ?: firstCodeIn(text, rule, keywords)
    }

    /**
     * 取最早出现的那个关键词后面 [WINDOW] 个字。
     *
     * 关键词本身就是数字（12306、10086、95588）时，挑码那一步要把这些位置跳过去，否则号段会被当成验证码，
     * 所以这里只负责切窗口，跳过关键词的区间交给 [keywordRanges] 一并算——窗口和全篇两遍都要用同一份。
     */
    private fun keywordWindow(text: String, keywords: List<String>): String? {
        var bestIndex = -1
        keywords.forEach { keyword ->
            val index = text.indexOf(keyword, ignoreCase = true)
            if (index >= 0 && (bestIndex < 0 || index < bestIndex)) bestIndex = index
        }
        if (bestIndex < 0) return null
        val end = (bestIndex + WINDOW).coerceAtMost(text.length)
        return text.substring(bestIndex, end)
    }

    /** 每一处关键词的字符区间：候选和它有任何重叠就说明取到的是关键词本身，不能当码。 */
    private fun keywordRanges(text: String, keywords: List<String>): List<IntRange> = buildList {
        keywords.forEach { keyword ->
            if (keyword.isEmpty()) return@forEach
            var index = text.indexOf(keyword, 0, ignoreCase = true)
            while (index >= 0) {
                add(index until (index + keyword.length))
                index = text.indexOf(keyword, index + keyword.length, ignoreCase = true)
            }
        }
    }

    /**
     * 在给定文本里挑第一个算数的候选。
     *
     * 形状、长度通过之后还要过 [SmsCodeGuards] 的四道闸：打码手机号尾号、已过期旧码、
     * 前面贴着「订单 / 积分 / 航班」这类非码标签、9 位以上落在订单电话语境里。
     * 这几道闸原本只在老提取器里有，规则库排在前面就绕过去了，同一批语料两边给出的码不一样。
     */
    private fun firstCodeIn(
        text: String,
        rule: SmsCodeRule,
        keywords: List<String> = emptyList(),
    ): String? {
        val keepOut = if (keywords.isEmpty()) emptyList() else keywordRanges(text, keywords)
        val candidates = patternFor(rule.shapes).findAll(text)
        for (candidate in candidates) {
            val range = candidate.range
            if (keepOut.any { range.first <= it.last && range.last >= it.first }) continue
            val value = candidate.value
            if (!accepts(value, rule)) continue
            if (SmsCodeGuards.isMaskedTail(text, range.first)) continue
            if (SmsCodeGuards.looksExpired(text, range.last + 1)) continue
            if (SmsCodeGuards.looksLikeNonCodeLabel(text, range.first)) continue
            if (value.length >= 9 && SmsCodeGuards.inStopContext(text, range.first, WINDOW)) continue
            return value
        }
        return null
    }

    // 三种形状各自只有一条正则，提成常量：以前每条规则、每遍文本都重新编译一次，
    // 短信进规则库时每条规则还要跑窗口 + 全篇两遍，正则编译纯属白做。
    private val LETTERS_PATTERN = Regex("""(?<![0-9A-Za-z])[A-Za-z]{2,16}(?![0-9A-Za-z])""")
    private val DIGITS_PATTERN = Regex("""(?<![0-9A-Za-z])[0-9]{2,16}(?![0-9A-Za-z])""")
    private val ALNUM_PATTERN = Regex("""(?<![0-9A-Za-z])[0-9A-Za-z]{2,16}(?![0-9A-Za-z])""")

    // 自定义正则按 pattern 串缓存：规则库加载后基本不变，以前同一条规则每来一条短信都现场编译一次，
    // 属于重复固定开销；上限 256 条，命中即复用，编译失败的不缓存（沿用 fail-open：坏正则每条仍跳过）。
    private val REGEX_CACHE = object : LinkedHashMap<String, Regex>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Regex>): Boolean = size > 256
    }

    private fun cachedRegex(pattern: String): Regex? = synchronized(REGEX_CACHE) {
        REGEX_CACHE[pattern] ?: runCatching { Regex(pattern) }.getOrNull()?.also { REGEX_CACHE[pattern] = it }
    }

    private fun patternFor(shapes: Set<CodeShape>): Regex = when {
        shapes == setOf(CodeShape.Letters) -> LETTERS_PATTERN
        shapes == setOf(CodeShape.Digits) -> DIGITS_PATTERN
        else -> ALNUM_PATTERN
    }

    /**
     * 这个候选算不算数。
     *
     * 长度之外还有两条硬条件：声明了 Alnum 就必须真的混着字母和数字（否则六位订单号也会被算成码），
     * 声明了 Digits 就只能是数字；日期形状（4 位年份、8 位日期）一律排除。
     */
    private fun accepts(value: String, rule: SmsCodeRule): Boolean {
        if (value.length !in rule.minLength..rule.maxLength) return false
        val hasDigit = value.any { it.isDigit() }
        val hasLetter = value.any { it.isLetter() }
        val shapeMatches = when {
            hasDigit && hasLetter -> CodeShape.Alnum in rule.shapes
            hasDigit -> CodeShape.Digits in rule.shapes
            else -> CodeShape.Letters in rule.shapes
        }
        if (!shapeMatches) return false
        // git 短哈希（03716b4）形状和 7 位字母数字码一模一样，靠这条挡住 CI 邮件里的提交号
        if (SmsCodeGuards.looksLikeShortHash(value)) return false
        return !looksLikeDate(value)
    }

    /** 4 位年份、8 位日期（20261221）不是验证码，别把它们当码。 */
    private fun looksLikeDate(value: String): Boolean {
        if (value.length == 4 && value.all { it.isDigit() }) {
            val year = value.toIntOrNull() ?: return false
            return year in 1900..2099
        }
        if (value.length == 8 && value.all { it.isDigit() }) {
            val month = value.substring(4, 6).toIntOrNull() ?: return false
            val day = value.substring(6, 8).toIntOrNull() ?: return false
            return month in 1..12 && day in 1..31
        }
        return false
    }

    /**
     * 按用户写的正则取码。
     *
     * 除了「用户明说了取什么」之外只留两条判据，和老提取器的 `pickCustom` 一模一样：
     * 空匹配往下找、日期形状跳过。以前这里只 `find` 一次就返回，第一个能匹上的往往是
     * 「有效期至 20261210」——`\d{8}` 这种手抖写法在派发链路给出日期，兜底链路却给出真正的码，
     * 同一条规则两条链路两个结果。
     */
    private fun matchByRegex(text: String, regex: Regex): String? {
        for (result in regex.findAll(text)) {
            // 有分组就取第一组：用户写 `(?<=code:)\s*(\d{6})` 时想要的是捕获到的码，不是整段匹配
            val value = if (result.groupValues.size > 1) result.groupValues[1] else result.value
            if (value.isBlank()) continue
            if (looksLikeDate(value)) continue
            return value
        }
        return null
    }

    /** 全角数字转半角：少数国产模板会把码写成 `１２３４５６`。 */
    private fun normalizeWidth(text: String): String {
        val builder = StringBuilder(text.length)
        text.forEach { char ->
            when (char) {
                in '\uFF10'..'\uFF19' -> builder.append('0' + (char - '\uFF10'))
                '\u3000' -> builder.append(' ')
                else -> builder.append(char)
            }
        }
        return builder.toString()
    }

    private fun stripSpaces(text: String): String = text.filterNot { it.isWhitespace() || it == '\u3000' }
}
