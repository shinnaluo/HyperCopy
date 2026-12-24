package io.github.hypercopy.clipboard.handling

import java.net.URI
import java.net.URLDecoder
import java.util.Base64

/**
 * 中转链解包：把「外层跳转壳」里的目标地址抠出来。
 *
 * 短链服务有三种，前两种我们已经能处理（302 跟跳、落地页里抠 meta refresh /
 * window.location），第三种是**接口式中转**：外层地址本身不跳转，只是把真实地址塞在
 * 查询参数里，由页面脚本或客户端自己再发起一次跳转。钉钉、QQ 邮箱这类外链中转都是这种。
 *
 * 对这类链接，只跟 HTTP 跳转是跟不出结果的——服务器永远返回 200，Location 头不存在，
 * 落地页里也没有 meta refresh。规则拿这串壳去匹配自然一条都命中不了，用户的体感就是
 * 「复制了却没反应」。
 *
 * 这里只做一件事：在发起网络请求之前，先把参数里明显是网页地址的那一层剥掉。
 * 贝壳（外层）本身不丢，剥不出来就原样返回，不影响原有链路。
 */
object RelayLinkUnwrapper {

    /**
     * 常见的中转参数名。只认这些名字，避免把普通商品链接里的
     * `?u=12345`、`?to=2` 这类参数误当成地址。
     */
    private val PARAM_NAMES = setOf(
        "url",
        "target",
        "redirect",
        "redirecturl",
        "redirect_url",
        "link",
        "to",
        "u",
        "jump",
        "goto",
    )

    /** 套娃中转见过两层的（外层 → 自家短链 → 真站），再深基本是在绕圈。 */
    private const val MAX_DEPTH = 3

    /** 真实网页地址的长度上限，超了基本是拼接错误。 */
    private const val MAX_URL_LENGTH = 2_048

    /** 剥壳；剥不出来返回原地址。 */
    fun unwrap(raw: String): String {
        var current = raw.trim()
        if (current.isEmpty()) return current
        repeat(MAX_DEPTH) {
            val next = unwrapOnce(current) ?: return current
            if (next == current) return current
            current = next
        }
        return current
    }

    /** 只剥一层；没有可剥的参数返回 null。 */
    private fun unwrapOnce(url: String): String? {
        val query = runCatching { URI(url).rawQuery }.getOrNull() ?: return null
        if (query.isBlank()) return null
        for (pair in query.split('&')) {
            val name = pair.substringBefore('=', "").lowercase()
            if (name !in PARAM_NAMES) continue
            val value = pair.substringAfter('=', "")
            if (value.isBlank()) continue
            val decoded = decodeCandidates(value).firstOrNull { isWebUrl(it) } ?: continue
            if (decoded != url) return decoded
        }
        return null
    }

    /**
     * 参数值可能是原样地址、百分号编码、base64（含 url-safe 变体），
     * 也可能编码后又被 base64 套了一层。按可能性逐层试。
     */
    private fun decodeCandidates(value: String): List<String> {
        val list = mutableListOf<String>()
        val percent = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
        list += percent
        list += base64Candidates(value)
        if (percent != value) list += base64Candidates(percent)
        return list
    }

    private fun base64Candidates(value: String): List<String> {
        // 太短的值解出来只会是乱码，先挡掉，省一次异常构造
        if (value.length < 8) return emptyList()
        val normalized = value.replace('-', '+').replace('_', '/')
        val padded = normalized + "=".repeat((4 - normalized.length % 4) % 4)
        val decoded = runCatching {
            String(Base64.getDecoder().decode(padded), Charsets.UTF_8)
        }.getOrNull() ?: return emptyList()
        val unescaped = runCatching { URLDecoder.decode(decoded, "UTF-8") }.getOrDefault(decoded)
        return listOf(decoded, unescaped)
    }

    /** 是不是一个像样的 http(s) 地址：协议对、长度合理、没有空白。 */
    fun isWebUrl(value: String): Boolean {
        if (value.isEmpty() || value.length > MAX_URL_LENGTH) return false
        if (value.any { it.isWhitespace() }) return false
        val lower = value.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://")
    }
}
