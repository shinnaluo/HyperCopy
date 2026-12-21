package io.github.hypercopy.clipboard.handling

/**
 * 从落地页 HTML/内联脚本里抠出真正的跳转地址。
 *
 * 以前只跟 HTTP 302 一跳（[OneRedirectResolver]），可短链服务大多不是这么跳的：
 * `t.cn`、`dwz.cn` 这类先返回一张 200 的中间页，真地址埋在 `<meta http-equiv="refresh">`
 * 或一小段 `window.location = '...'` / `location.replace('...')` 里。这类链接在旧逻辑下
 * 解析「成功」但结果还是原地址，规则再拿它去抽参数自然抽不到，表现就是岛上点了没反应。
 *
 * 只认这三种写法，而且只取第一条看着像 http(s) 的候选：
 * 页面上通常同时有一堆统计脚本和 CDN 地址，按 `<script src>` 取会拿到静态资源，没有意义。
 */
object LandingPageExtractor {
    /** 单条候选的合理上限，超过基本是拼接错误，不必再往下试。 */
    private const val MAX_CANDIDATE_LENGTH = 2_048

    fun extract(html: String): String? {
        if (html.isBlank()) return null
        return candidates(unescape(html))
            .filter { it.isNotBlank() && it.length <= MAX_CANDIDATE_LENGTH }
            .mapNotNull(::normalize)
            .firstOrNull()
    }

    private fun candidates(text: String): Sequence<String> = sequence {
        META_REFRESH_RE.findAll(text).forEach { yield(it.groupValues[1]) }
        WINDOW_LOCATION_RE.findAll(text).forEach { yield(it.groupValues[1]) }
        LOCATION_CALL_RE.findAll(text).forEach { yield(it.groupValues[1]) }
    }

    /** 只留下能当链接用的东西：`javascript:`、`about:blank`、纯相对路径一律丢掉。 */
    private fun normalize(raw: String): String? {
        var value = raw.trim().trim('"', '\'', ',', ';')
        // JSON 里斜杠常被转义成 `\/`，不还原就拼出 `https:\/\/…`
        value = value.replace("\\/", "/")
        if (value.startsWith("//")) return "https:$value"
        if (value.startsWith("http://", true) || value.startsWith("https://", true)) return value
        return null
    }

    /**
     * HTML 实体与 JS 的 `\uXXXX` 转义。
     *
     * 中间页把真地址写进 `content="0;url=…&amp;t=1"` 时，`&amp;` 不还原会把 `&t=1` 当成路径的一部分；
     * `\u0026` 同理会变成字面量 `u0026`。
     */
    private fun unescape(text: String): String {
        if (text.indexOf('&') < 0 && text.indexOf("\\u00") < 0) return text
        var value = text
        value = value
            .replace("\\u002F", "/").replace("\\u002f", "/")
            .replace("\\u003A", ":").replace("\\u003a", ":")
            .replace("\\u003D", "=").replace("\\u003d", "=")
            .replace("\\u0026", "&")
        ENTITY_RE.findAll(value).forEach { match ->
            val decoded = decodeEntity(match.groupValues[1]) ?: return@forEach
            value = value.replace(match.value, decoded)
        }
        return value
    }

    private fun decodeEntity(body: String): String? = when {
        body.startsWith("#x", true) -> body.drop(2).toIntOrNull(16)?.let { it.toChar().toString() }
        body.startsWith("#") -> body.drop(1).toIntOrNull()?.let { it.toChar().toString() }
        else -> when (body.lowercase()) {
            "amp" -> "&"
            "quot" -> "\""
            "apos" -> "'"
            "lt" -> "<"
            "gt" -> ">"
            "nbsp" -> " "
            else -> null
        }
    }

    private val ENTITY_RE = Regex("""&(#[xX][0-9a-fA-F]+|#\d+|[a-zA-Z]+);""")

    /** `<meta http-equiv="refresh" content="0;url=https://…">`，属性顺序不固定，直接找 `content` 里的 url=。 */
    private val META_REFRESH_RE = Regex(
        """(?is)<meta[^>]*?content\s*=\s*["'][^"']*?url\s*=\s*([^"'\s>]+)""",
    )

    /** `window.location = '…'`／`window.location.href = '…'`／`document.location = …` */
    private val WINDOW_LOCATION_RE = Regex(
        """(?is)(?:window|document|top|self|parent)?\.?location(?:\.href)?\s*=\s*["']([^"']{4,})["']""",
    )

    /** `location.replace('…')`／`location.assign('…')` */
    private val LOCATION_CALL_RE = Regex(
        """(?is)location\.(?:replace|assign)\(\s*["']([^"']{4,})["']""",
    )
}
