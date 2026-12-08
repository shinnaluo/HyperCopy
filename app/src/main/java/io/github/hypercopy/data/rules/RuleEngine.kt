package io.github.hypercopy.data.rules

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

data class RuleMatch(val rule: RuleConfig, val parameters: Map<String, String>, val intent: Intent)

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
fun RuleTarget.isInstalled(packageManager: PackageManager?): Boolean {
    if (packageName.isBlank() || packageManager == null) return true
    return runCatching { packageManager.getApplicationInfo(packageName, 0) }.isSuccess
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
    return patterns.any { pattern -> cachedRegex(pattern)?.containsMatchIn(text) ?: false }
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
    return values
}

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
    val urlResolved = URL_PLACEHOLDER_REGEX.replace(template) { match ->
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

private val URL_PLACEHOLDER_REGEX = Regex("""\$\{url:([^}]+)\}""")
private val TEMPLATE_PLACEHOLDER_REGEX = Regex("""\$\{(?:raw:)?[^}]+\}""")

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
