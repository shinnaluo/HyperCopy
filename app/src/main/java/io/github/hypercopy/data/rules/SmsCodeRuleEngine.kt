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
                val regex = runCatching { Regex(pattern) }.getOrNull()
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

    /** 一条规则在给定文本里挑码：先看关键词后面那一小段，找不到再看全篇。 */
    private fun matchByKeywords(text: String, rule: SmsCodeRule): String? {
        val window = keywordWindow(text, rule.keywords) ?: return null
        return firstCodeIn(window.text, rule, window.keepOut) ?: firstCodeIn(text, rule)
    }

    /**
     * 取最早出现的那个关键词后面 [WINDOW] 个字，并记下窗口里每一处关键词的位置。
     *
     * 关键词本身就是数字（12306、10086、95588）时，挑码那一步要把这些位置跳过去，否则号段会被当成验证码。
     * 关键词为空时返回整段（跟着上面那条规则走全篇找），没有要跳过的地方。
     */
    private fun keywordWindow(text: String, keywords: List<String>): KeywordWindow? {
        val usable = keywords.filter { it.isNotBlank() }
        if (usable.isEmpty()) return KeywordWindow(text, emptyList())
        var bestIndex = -1
        usable.forEach { keyword ->
            val index = text.indexOf(keyword, ignoreCase = true)
            if (index >= 0 && (bestIndex < 0 || index < bestIndex)) bestIndex = index
        }
        if (bestIndex < 0) return null
        val end = (bestIndex + WINDOW).coerceAtMost(text.length)
        val window = text.substring(bestIndex, end)
        val keepOut = usable.flatMap { keyword ->
            generateSequence(window.indexOf(keyword, ignoreCase = true)) { prev ->
                window.indexOf(keyword, prev + 1, ignoreCase = true).takeIf { it >= 0 }
            }.map { start -> start until (start + keyword.length) }.toList()
        }
        return KeywordWindow(window, keepOut)
    }

    private class KeywordWindow(val text: String, val keepOut: List<IntRange>)

    private fun firstCodeIn(
        text: String,
        rule: SmsCodeRule,
        keepOut: List<IntRange> = emptyList()
    ): String? {
        // 形状按「最宽松的并集」一次扫完，再逐个按长度和实际形态筛：
        // 分开扫的话，同一条规则里 Digits 和 Alnum 的先后会影响结果
        val candidates = patternFor(rule.shapes).findAll(text)
        for (candidate in candidates) {
            val range = candidate.range
            if (keepOut.any { range.first <= it.last && range.last >= it.first }) continue
            val value = candidate.value
            if (accepts(value, rule)) return value
        }
        return null
    }

    private fun patternFor(shapes: Set<CodeShape>): Regex = when {
        shapes == setOf(CodeShape.Letters) ->
            Regex("""(?<![0-9A-Za-z])[A-Za-z]{2,16}(?![0-9A-Za-z])""")
        shapes == setOf(CodeShape.Digits) ->
            Regex("""(?<![0-9A-Za-z])[0-9]{2,16}(?![0-9A-Za-z])""")
        else ->
            Regex("""(?<![0-9A-Za-z])[0-9A-Za-z]{2,16}(?![0-9A-Za-z])""")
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

    private fun matchByRegex(text: String, regex: Regex): String? {
        val result = regex.find(text) ?: return null
        // 有分组就取第一组：用户写 `(?<=code:)\s*(\d{6})` 时想要的是捕获到的码，不是整段匹配
        val value = if (result.groupValues.size > 1) result.groupValues[1] else result.value
        return value.takeIf { it.isNotBlank() }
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
