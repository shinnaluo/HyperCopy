package io.github.hypercopy.data.block

/**
 * 拦截判定：纯函数，不碰 Context、不碰文件，方便直接单测。
 *
 * 判定顺序只有两层，别再加第三层：
 * 1. 总开关关着 → 一律不拦（规则留着，开关拨回去立刻生效）；
 * 2. 白名单命中 → 一律放行，哪怕同时命中黑名单。把银行/公司短号误拦掉，用户会以为
 *    「验证码收不到了」，而少拦一条营销短信最多只是多看一眼通知——两种错的代价不对等；
 * 3. 黑名单按顺序逐条比，第一条命中的生效。
 */
object SmsBlockMatcher {

    /**
     * 号码归一：只留数字，去掉 `+86` 前缀。
     *
     * 同一条短信，广播里可能给 `+8610690000`，短信库里存的是 `10690000`，
     * 用户在规则里手填的又是 `1069 0000`。不归一，同一条规则在三个地方表现都不一样。
     *
     * 以前只在「去掉非数字后仍长于 11 位」时才去 `86`，于是 11 位手机号正常、
     * 带国码的短号（`+8610690000` → `8610690000`）反而归一不了，规则里写 `10690000` 匹配不上。
     * 国内发送号里不存在「86 开头」的合法号码，只要去掉 86 还剩 5 位以上，就按国码处理。
     */
    fun normalizeSender(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        return if (digits.length > 6 && digits.startsWith("86")) digits.removePrefix("86") else digits
    }

    /** 白名单里任意一条等于这个号码、或者是它的前缀，就算放行。 */
    fun isWhitelisted(config: SmsBlockConfig, sender: String): Boolean {
        val normalized = normalizeSender(sender)
        if (normalized.isEmpty()) return false
        return config.whitelist.any { entry ->
            val pattern = normalizeSender(entry)
            pattern.isNotEmpty() && (normalized == pattern || normalized.startsWith(pattern))
        }
    }

    /** 逐条比对，返回第一条命中的规则；没命中返回 null。 */
    fun match(
        config: SmsBlockConfig,
        sender: String,
        body: String,
    ): SmsBlockHit? {
        if (!config.enabled) return null
        if (isWhitelisted(config, sender)) return null
        val normalized = normalizeSender(sender)
        config.rules.forEach { rule ->
            if (!rule.enabled || rule.pattern.isBlank()) return@forEach
            if (matches(rule, normalized, body)) return SmsBlockHit(rule, rule.action)
        }
        return null
    }

    private fun matches(rule: SmsBlockRule, normalizedSender: String, body: String): Boolean =
        when (rule.target) {
            BlockTarget.Sender -> normalizedSender == normalizeSender(rule.pattern)
            BlockTarget.Segment -> {
                val prefix = normalizeSender(rule.pattern)
                prefix.isNotEmpty() && normalizedSender.startsWith(prefix)
            }
            BlockTarget.SenderRegex -> regex(rule.pattern)?.containsMatchIn(normalizedSender) == true
            BlockTarget.ContentRegex -> regex(rule.pattern)?.containsMatchIn(body) == true
        }

    /**
     * 拦截规则正则按 pattern 串缓存：规则库加载后基本不变，以前每条短信对每条 SenderRegex /
     * ContentRegex 规则都现场编译一次，属于重复固定开销；上限 256 条，命中即复用。
     */
    private val REGEX_CACHE = object : LinkedHashMap<String, Regex>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Regex>): Boolean = size > 256
    }

    /**
     * 用户手填的正则可能是错的（少个括号、用了不支持的语法）。
     *
     * 这里吞掉异常返回 null：一条坏正则不该让整条拦截链失效，也不该让收短信这条路径崩掉。
     * 编译失败的不进缓存——坏正则每条仍按 fail-open 跳过，不会被一份旧的坏解析结果钉住。
     */
    internal fun regex(pattern: String): Regex? = synchronized(REGEX_CACHE) {
        REGEX_CACHE[pattern] ?: runCatching { Regex(pattern) }.getOrNull()?.also { REGEX_CACHE[pattern] = it }
    }
}
