package io.github.hypercopy.data.rules

fun RuleConfig.resolveInputUrl(text: String): String {
    return extractMatchingWebUrl(text)?.let(::normalizeInputUrl) ?: normalizeInputUrl(text)
}

fun extractFirstInputUrl(text: String): String? {
    return WEB_URL_REGEX.findAll(text)
        .flatMap { webUrlCandidates(it.value) }
        .firstOrNull()
        ?.let(::normalizeInputUrl)
}

private fun RuleConfig.extractMatchingWebUrl(text: String): String? {
    return WEB_URL_REGEX.findAll(text)
        .flatMap { webUrlCandidates(it.value) }
        .firstOrNull { candidate -> matchesInput(candidate) || matchesInput(normalizeInputUrl(candidate)) }
}

private fun webUrlCandidates(raw: String): Sequence<String> = sequence {
    val trimmed = raw.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '\uFF0C', '\u3002', '\uFF1B', '\uFF1A', '\uFF01', '\uFF1F')
    val colonSegmentIndex = trimmed.indexOf("/:")
    if (colonSegmentIndex >= 0) yield(trimmed.substring(0, colonSegmentIndex + 1))
    yield(trimmed)
}

fun normalizeInputUrl(text: String): String {
    val value = text.trim()
    // 带 scheme（https:、snssdk2329: 之类）就原样返回，否则补 https://。
    // 这里只做前缀判断，不再走 Uri.parse：那是跨层解析，单位运算几微秒，而这段在每次复制的热路径上。
    return if (SCHEME_PREFIX_REGEX.find(value) != null) value else "https://$value"
}

private val SCHEME_PREFIX_REGEX = Regex("""^[A-Za-z][A-Za-z0-9+.\-]*:""")

private val WEB_URL_REGEX = Regex("""(?:https?://)?[A-Za-z0-9.-]+\.[A-Za-z]{2,}(?:/[^\s]*)?""", RegexOption.IGNORE_CASE)
