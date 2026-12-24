package io.github.hypercopy.clipboard.handling

import io.github.hypercopy.HyperLog.TAG
import io.github.hypercopy.HyperLog
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * 短链解析：跟 302，也认落地页里埋的真地址。
 *
 * 老版本只跟一跳，而且只认 `Location` 头。可现实里的短链服务三种都有：
 * ① 规规矩矩 302（`pan.baidu.com`、`sourl.cn` 这类）；
 * ② 200 的中间页，真地址在 `<meta refresh>` 或 `window.location` 里（`t.cn` 系）；
 * ③ 连跳两跳（短链 → 自家中转 → 真站）。
 * 现在按 ①②③ 都走，跳数上限 [MAX_HOPS]，每跳 2 秒超时，最多 4 跳 ≈ 8 秒，
 * 全在 [io.github.hypercopy.data.AppIoScope] 里跑，不占主线程。
 */
object OneRedirectResolver {
    private const val TIMEOUT_MILLIS = 2_000

    /** 跳数上限：正常短链 1~2 跳，给到 4 足够，再多就是在绕圈，见过地址就停。 */
    private const val MAX_HOPS = 4

    /** 只看落地页开头，真地址都在 head 里；整页抓下来既慢又没必要。 */
    private const val MAX_BODY_CHARS = 64 * 1024

    fun resolve(url: String): String {
        // 先剥「接口式中转」的外壳：这类链服务器永远回 200，跟跳跟不出东西，
        // 真地址就在 url/target 这类参数里。剥不出来原样返回。
        // 这里只改「拿来匹配的地址」，不参与任何优先级判定。
        var current = RelayLinkUnwrapper.unwrap(normalizeUrl(url))
        val visited = mutableSetOf(current)
        var hops = 0
        while (hops < MAX_HOPS) {
            val next = runCatching { followOnce(current) }
                .getOrElse { error ->
                    HyperLog.d(TAG, "redirect hop failed: ${error.message}")
                    null
                } ?: break
            // 自己跳自己（或绕回走过的地址）就停，别把 4 跳耗在同一个环里
            if (next == current || !visited.add(next)) break
            current = next
            hops++
        }
        if (current != normalizeUrl(url)) HyperLog.d(TAG, "redirect resolved: $current")
        return current
    }

    /** 返回下一跳地址；没有下一跳（已是终点或解析不出来）返回 null。 */
    private fun followOnce(url: String): String? {
        val head = fetch(url, "HEAD")
        if (head.isRedirect) return head.location?.let { resolveLocation(url, it) }
        val get = fetch(url, "GET")
        if (get.isRedirect) return get.location?.let { resolveLocation(url, it) }
        val landing = get.body?.let(LandingPageExtractor::extract) ?: return null
        return resolveLocation(url, landing)
    }

    private fun fetch(url: String, method: String): Response {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = TIMEOUT_MILLIS
            readTimeout = TIMEOUT_MILLIS
            setRequestProperty("User-Agent", "HyperCopy")
        }
        return try {
            val code = connection.responseCode
            val body = if (method == "GET" && code in 200..299 && isHtml(connection.contentType)) {
                runCatching { readCapped(connection) }.getOrNull()
            } else {
                null
            }
            Response(code, connection.getHeaderField("Location"), body)
        } finally {
            connection.disconnect()
        }
    }

    private fun isHtml(contentType: String?): Boolean = contentType?.contains("html", ignoreCase = true) == true

    private fun readCapped(connection: HttpURLConnection): String {
        val builder = StringBuilder()
        InputStreamReader(connection.inputStream, Charsets.UTF_8).use { reader ->
            val buffer = CharArray(4_096)
            while (builder.length < MAX_BODY_CHARS) {
                val read = reader.read(buffer)
                if (read <= 0) break
                builder.append(buffer, 0, minOf(read, MAX_BODY_CHARS - builder.length))
            }
        }
        return builder.toString()
    }

    private fun resolveLocation(baseUrl: String, location: String): String {
        return runCatching { URI(baseUrl).resolve(location.trim()).toString() }.getOrDefault(location.trim())
    }

    private fun normalizeUrl(text: String): String {
        val value = text.trim()
        return if (value.startsWith("http://", true) || value.startsWith("https://", true)) value else "https://$value"
    }

    private data class Response(val code: Int, val location: String?, val body: String?) {
        val isRedirect: Boolean get() = code in 300..399 && !location.isNullOrBlank()
    }
}
