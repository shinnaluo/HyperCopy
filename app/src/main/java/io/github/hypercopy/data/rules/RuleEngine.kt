package io.github.hypercopy.data.rules

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

data class RuleMatch(val rule: RuleConfig, val parameters: Map<String, String>, val intent: Intent)

/** 命中的规则；parse_and_open 时附带已解析出的参数与 Intent。 */
data class ResolvedRule(val rule: RuleConfig, val match: RuleMatch?)

/**
 * 一次遍历同时完成「找规则」和「解析参数」。
 * 以前 matchRule 和 findRule 各扫一遍整张规则表，这里合成一趟，规则越多省得越多。
 */
fun resolveRule(text: String, rules: List<RuleConfig>, packageManager: PackageManager? = null): ResolvedRule? {
    for (rule in rules) {
        if (!rule.enabled) continue
        if (!rule.matchesInput(text)) continue
        if (!rule.target.isInstalled(packageManager)) continue
        if (rule.actionMode == RuleActionMode.ParseAndOpen) {
            val parameters = rule.extractParameters(text)
            // 提取不到捕获组就当没命中，继续往下找，保持原有退让行为
            if (rule.extractionPatterns().isNotEmpty() && parameters.none { it.key.startsWith("r") }) continue
            return ResolvedRule(rule, RuleMatch(rule, parameters, rule.target.toIntent(parameters + ("input" to text))))
        }
        return ResolvedRule(rule, null)
    }
    return null
}

fun matchRule(text: String, rules: List<RuleConfig>, packageManager: PackageManager? = null): RuleMatch? {
    return rules.firstNotNullOfOrNull { rule ->
        if (!rule.enabled) return@firstNotNullOfOrNull null
        if (rule.actionMode != RuleActionMode.ParseAndOpen) return@firstNotNullOfOrNull null
        if (!rule.matchesInput(text)) return@firstNotNullOfOrNull null
        if (!rule.target.isInstalled(packageManager)) return@firstNotNullOfOrNull null
        val parameters = rule.extractParameters(text)
        if (rule.extractionPatterns().isNotEmpty() && parameters.none { it.key.startsWith("r") }) return@firstNotNullOfOrNull null
        RuleMatch(rule, parameters, rule.target.toIntent(parameters + ("input" to text)))
    }
}

/**
 * 目标包没装就当作没命中，继续往下找。
 * 这样「云取 → 对应网盘 → 浏览器」不需要把三条规则写成一条，靠顺序自然逐级退让。
 */
/**
 * 目标包是否已安装：结果缓存 60 秒。
 * 以前每次命中断言都要跨进程问 PackageManager，一轮复制会问好几次；
 * 装上/卸掉 App 后最多一分钟自动失效，不影响「云取 → 官方 → 浏览器」的退让判断。
 */
private val INSTALLED_CACHE = object : LinkedHashMap<String, Pair<Long, Boolean>>(32, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, Boolean>>): Boolean = size > 128
}

private const val INSTALLED_CACHE_TTL_MILLIS = 60_000L

fun RuleTarget.isInstalled(packageManager: PackageManager?): Boolean {
    if (packageName.isBlank() || packageManager == null) return true
    val now = System.currentTimeMillis()
    synchronized(INSTALLED_CACHE) {
        INSTALLED_CACHE[packageName]?.let { (stampedAt, installed) ->
            if (now - stampedAt < INSTALLED_CACHE_TTL_MILLIS) return installed
        }
    }
    val installed = runCatching { packageManager.getApplicationInfo(packageName, 0) }.isSuccess
    synchronized(INSTALLED_CACHE) { INSTALLED_CACHE[packageName] = now to installed }
    return installed
}

fun findRule(text: String, rules: List<RuleConfig>, packageManager: PackageManager? = null): RuleConfig? {
    return rules.firstOrNull { rule ->
        rule.enabled && rule.matchesInput(text) && rule.target.isInstalled(packageManager)
    }
}

fun RuleConfig.directIntent(text: String, packageManager: PackageManager? = null): Intent {
    if (actionMode == RuleActionMode.DirectOpen && target.template.isBlank() && target.packageName.isNotBlank()) {
        return (packageManager?.getLaunchIntentForPackage(target.packageName) ?: Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            setPackage(target.packageName)
        }).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    val parameters = extractParameters(text) + ("input" to text)
    val template = target.template.ifBlank { "${'$'}{input}" }
    return target.copy(template = template).toIntent(parameters)
}

fun RuleConfig.parseIntent(text: String, requireMatch: Boolean = true, extraParameters: Map<String, String> = emptyMap()): Intent? {
    if (requireMatch && !matchesInput(text)) return null
    val parameters = extractParameters(text)
    if (extractionPatterns().isNotEmpty() && parameters.none { it.key.startsWith("r") }) return null
    return target.toIntent(parameters + extraParameters + ("input" to text))
}

fun RuleConfig.matchesInput(text: String): Boolean {
    val patterns = triggerPatterns()
    if (patterns.isEmpty()) return true
    return patterns.any { pattern -> cachedRegex(trimWildcards(pattern))?.containsMatchIn(text) ?: false }
}

/**
 * 触发正则里最常见的写法是 `.*xxx.*`，而 containsMatchIn 本来就允许出现在任意位置，
 * 首尾的 `.*` 只会让引擎多做一轮回溯。这里去掉等价的首尾通配，命中结果不变、开销变小。
 * 带 `^`/`$` 锚的正则保持原样，避免改变语义。
 */
private fun trimWildcards(pattern: String): String {
    if (pattern.isEmpty() || pattern.contains('^') || pattern.contains('$')) return pattern
    var trimmed = pattern
    if (trimmed.startsWith(".*")) trimmed = trimmed.substring(2)
    if (trimmed.endsWith(".*")) trimmed = trimmed.dropLast(2)
    return trimmed.ifEmpty { pattern }
}

fun RuleConfig.extractParameters(text: String): Map<String, String> {
    val values = mutableMapOf<String, String>()
    var legacyIndex = 1
    extractionPatterns().forEachIndexed { patternIndex, pattern ->
        val match = cachedRegex(pattern)?.find(text) ?: return@forEachIndexed
        match.groups.drop(1).forEachIndexed { groupIndex, group ->
            val value = group?.value ?: return@forEachIndexed
            if (groupIndex == 0) values["r${patternIndex + 1}"] = value
            values["r${patternIndex + 1}_${groupIndex + 1}"] = value
            values["p${legacyIndex++}"] = value
        }
    }
    extractAccessCode(text)?.let { values["code"] = it }
    return values
}

/**
 * 访问码/提取码：从「提取码：ab12」「密码: ab12」「?pwd=ab12」或 115 分享链接的「#ab12」后缀里取。
 * 模板里写 ${code} 就能用；没取到时占位符会被清成空串。
 */
fun extractAccessCode(text: String): String? {
    ACCESS_CODE_KEYWORD_REGEX.find(text)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { return it }
    ACCESS_CODE_FRAGMENT_REGEX.find(text)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { return it }
    return null
}

private val ACCESS_CODE_KEYWORD_REGEX = Regex(
    """(?:提取码|提取密码|访问码|访问密码|密码|pwd|password)\s*[:：=]\s*([A-Za-z0-9]{4,8})""",
    RegexOption.IGNORE_CASE,
)

/** 115 老格式：https://115.com/s/xxxx#abcd，井号后四位就是访问码。 */
private val ACCESS_CODE_FRAGMENT_REGEX = Regex(
    """115(?:cdn)?\.com/s/[A-Za-z0-9]+#([A-Za-z0-9]{4})""",
    RegexOption.IGNORE_CASE,
)

fun RuleConfig.triggerPatterns(): List<String> = triggerRegexes.ifEmpty { listOf(matchRegex) }.filter { it.isNotBlank() }

fun RuleConfig.extractionPatterns(): List<String> = extractionRegexes.ifEmpty { listOf(parameterRegex) }.filter { it.isNotBlank() }

fun RuleTarget.toIntent(parameters: Map<String, String>): Intent {
    val resolved = resolveTemplate(parameters)
    return when (type) {
        RuleTargetType.Intent -> runCatching { Intent.parseUri(resolved, Intent.URI_INTENT_SCHEME) }
            .getOrElse { Intent(action, Uri.parse(resolved)) }
        RuleTargetType.Url -> Intent(action, Uri.parse(resolved))
    }.apply {
        if (packageName.isNotBlank()) setPackage(packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

internal fun RuleTarget.resolveTemplate(
    parameters: Map<String, String>,
    encode: (String) -> String = Uri::encode,
): String {
    // ${urlenc:X} 先把 X 里的第一个链接取出来再编码，专门用于「把 URL 塞进另一个 URL 的 query 参数」
    // （闲鱼 h5Url、美团 inner_url、1688 plugin?url 这类），避免原链里的 & 把外层参数截断。
    val encodedResolved = URLENC_PLACEHOLDER_REGEX.replace(template) { match ->
        val key = match.groupValues[1]
        val value = parameters[key].orEmpty()
        encode(extractFirstInputUrl(value) ?: value)
    }
    val urlResolved = URL_PLACEHOLDER_REGEX.replace(encodedResolved) { match ->
        val key = match.groupValues[1]
        parameters[key]?.let { extractFirstInputUrl(it) ?: it }.orEmpty()
    }
    val resolved = parameters.entries.fold(urlResolved) { value, entry ->
        val replacement = if (entry.key == "input" || entry.key == "redirectUrl") entry.value else encode(entry.value)
        value
            .replace("${'$'}{raw:${entry.key}}", entry.value)
            .replace("${'$'}{${entry.key}}", replacement)
    }
    return TEMPLATE_PLACEHOLDER_REGEX.replace(resolved, "")
}

private val URLENC_PLACEHOLDER_REGEX = Regex("""\$\{urlenc:([^}]+)\}""")
private val URL_PLACEHOLDER_REGEX = Regex("""\$\{url:([^}]+)\}""")
private val TEMPLATE_PLACEHOLDER_REGEX = Regex("""\$\{(?:raw:|urlenc:)?[^}]+\}""")

/**
 * 正则编译缓存：38 条规则里同一批 pattern 在一次复制中会被反复匹配，
 * 每次 new Regex 都要重新编译，是单次处理的固定开销。上限 256 条，命中即复用。
 */
private val REGEX_CACHE = object : LinkedHashMap<String, Regex>(64, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Regex>): Boolean = size > 256
}

internal fun cachedRegex(pattern: String): Regex? = synchronized(REGEX_CACHE) {
    REGEX_CACHE[pattern] ?: runCatching { Regex(pattern) }.getOrNull()?.also { REGEX_CACHE[pattern] = it }
}
