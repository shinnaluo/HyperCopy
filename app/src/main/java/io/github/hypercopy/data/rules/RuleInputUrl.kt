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
    val trimmed = raw.trimEnd(
        '.', ',', ';', ':', '!', '?', ')', ']', '}',
        // 全角标点：从微信、QQ、小红书里复制出来的链接常被中文括号或句号包住
        '\uFF0C', '\u3002', '\uFF1B', '\uFF1A', '\uFF01', '\uFF1F',
        '\uFF09', '\u300B', '\u300D', '\u300F', '\u3009', '\uFF3D',
    )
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

/**
 * 链接形状。
 *
 * 路径部分只收 URL 里合法的 ASCII 字符，不再用 `[^\s]*`：中文分享文本里链接后面经常**不留空格**
 * 就接商品名或提取码（`https://pan.baidu.com/s/1abc提取码：ab12`），`[^\s]*` 会把后面的中文一起吞进去，
 * 打开时自然就是坏链接。遇到中文、全角标点就断开，剩下的交给调用方。
 */
private val WEB_URL_REGEX = Regex(
    """(?:https?://)?[A-Za-z0-9.-]+\.[A-Za-z]{2,}(?:/[A-Za-z0-9\-._~:/?#\[\]@!$&'()*+,;=%]*)?""",
    RegexOption.IGNORE_CASE,
)
