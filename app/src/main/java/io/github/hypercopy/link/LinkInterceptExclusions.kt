package io.github.hypercopy.link

/**
 * 「点链接拦截」的按应用排除项。
 *
 * 和「拦截名单」是两个方向的东西：名单决定**哪些 App 的链接要接**，排除项决定这些 App 里
 * **哪些链接别接**。典型用法是微信里聊到的自家内网地址、某个 App 的站内跳转——那些地址规则本来
 * 也认得（浏览器兜底），但用户在那个 App 里就是想让它自己在内部打开。
 *
 * 只管「点链接」，不管「复制」：复制是用户主动发起的一次动作，按规则跳天经地义；
 * 点链接是浏览顺手点一下，才需要网开一面。
 *
 * 整个对象是纯函数、不碰 Android：hook 在 system_server 里对**每一条** startActivity 调用它，
 * 出错就是系统进程崩。放在这里可以逐条单测，hook 侧只负责把 map 递进来。
 */
object LinkInterceptExclusions {

    /** 广播里把「包名 + 规则」打成一行用的分隔符（Unit Separator，正常包名与域名里不会有）。 */
    const val SEPARATOR = "\u001f"

    /**
     * 用户输入的一段文本 → 排除项列表。
     *
     * 换行、逗号、空格都当分隔符：用户要么一行写一条，要么一行写一串，两种都顺手。
     */
    fun parse(raw: String): List<String> = raw
        .split('\n', ',', '，', ';', '；', ' ', '\t')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()

    /** 排除项列表 → 给用户看的多行文本（一行一条，方便再编辑）。 */
    fun format(patterns: List<String>): String = patterns.joinToString("\n")

    /** 这个 App 的这条链接要不要放行。 */
    fun excludedFor(exclusions: Map<String, List<String>>, callerPackage: String?, url: String?): Boolean {
        if (callerPackage.isNullOrBlank() || url.isNullOrBlank()) return false
        val patterns = exclusions[callerPackage] ?: return false
        return matches(patterns, url)
    }

    /** 任意一条命中就算排除。 */
    fun matches(patterns: List<String>, url: String?): Boolean {
        if (patterns.isEmpty() || url.isNullOrBlank()) return false
        val host = hostOf(url)
        return patterns.any { matchesOne(it, url, host) }
    }

    /**
     * 单条排除项。
     *
     * 带点、不带斜杠的当**域名**看：`115.com` 要连 `www.115.com` 一起排掉，但不该顺手把
     * `not115.com` 也排掉，所以按「等于或者以 `.域名` 结尾」比，而不是 `contains`。
     * 其余一律按子串（路径、参数、中文关键词都是这种）。
     */
    private fun matchesOne(pattern: String, url: String, host: String?): Boolean {
        val domain = pattern.trim().removePrefix(".").lowercase()
        if (domain.isEmpty()) return false
        if (domain.contains('.') && !domain.contains('/') && !domain.contains(' ')) {
            // 认成域名就只按域名的规矩判，不再退回子串：退回的话 `115.com` 会把
            // `115.com.cn`（另一个站）也一起排掉
            if (host == null) return url.contains(domain, ignoreCase = true)
            val normalized = host.lowercase()
            return normalized == domain || normalized.endsWith(".$domain")
        }
        return url.contains(pattern, ignoreCase = true)
    }

    /** 取 host；解析不出来就当没有（那就只剩子串匹配那条路）。 */
    private fun hostOf(url: String): String? = runCatching {
        java.net.URI(url.trim()).host?.substringBefore(':')?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** {包名: [规则]} → 广播用的 `包名␟规则` 列表。 */
    fun flatten(exclusions: Map<String, List<String>>): List<String> {
        val lines = ArrayList<String>()
        exclusions.forEach { (pkg, patterns) ->
            if (pkg.isBlank()) return@forEach
            patterns.forEach { pattern ->
                val trimmed = pattern.trim()
                if (trimmed.isNotEmpty() && !trimmed.contains(SEPARATOR)) lines += "$pkg$SEPARATOR$trimmed"
            }
        }
        return lines
    }

    /** 广播列表还原成 map；空、坏行一律跳过（hook 侧不能因为一条脏数据整体失效）。 */
    fun inflate(lines: List<String>?): Map<String, List<String>> {
        if (lines.isNullOrEmpty()) return emptyMap()
        val result = LinkedHashMap<String, MutableList<String>>()
        lines.forEach { line ->
            val index = line.indexOf(SEPARATOR)
            if (index <= 0 || index == line.length - 1) return@forEach
            val pkg = line.substring(0, index).trim()
            val pattern = line.substring(index + SEPARATOR.length).trim()
            if (pkg.isEmpty() || pattern.isEmpty()) return@forEach
            result.getOrPut(pkg) { ArrayList() }.add(pattern)
        }
        return result
    }
}
