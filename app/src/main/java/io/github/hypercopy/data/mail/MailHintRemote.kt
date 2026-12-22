package io.github.hypercopy.data.mail

import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 从云端规则仓库拉邮箱标题判据。
 *
 * 规则仓库（shinnaluo/HyperCopy_Rules）里 `mail/hints.json` 是**唯一一份**邮箱词表，
 * 不走 `index.json`：那份目录是给跳转规则逐条列条目用的，词表只有一个文件，写死路径更省事，
 * 也不用为了加词去改索引脚本。
 *
 * 格式与 [MailHintRules] 对齐：
 * ```json
 * { "version": 3, "strong": ["验证码"], "weak": ["登录"], "negative": ["促销"] }
 * ```
 */
object MailHintRemote {

    private const val URL_ACCELERATED =
        "https://cdn.jsdelivr.net/gh/shinnaluo/HyperCopy_Rules@main/mail/hints.json"
    private const val URL_GITHUB =
        "https://raw.githubusercontent.com/shinnaluo/HyperCopy_Rules/main/mail/hints.json"
    private const val TAG = "HyperCopy-MailHints"
    private const val TIMEOUT_MS = 15_000

    /**
     * 拉一份云端词表，拉不到返回 null（调用方只提示，不动本地词表）。
     *
     * 加速源拉不动就换 GitHub 原链再试一次：CDN 缓存偶尔抽风，而这两个地址是同一份内容。
     */
    suspend fun fetch(source: String): MailHintRules? = withContext(Dispatchers.IO) {
        val urls = if (source == Config.CLOUD_SOURCE_ACCELERATED) {
            listOf(URL_ACCELERATED, URL_GITHUB)
        } else {
            listOf(URL_GITHUB, URL_ACCELERATED)
        }
        for (url in urls) {
            val rules = runCatching { fetchFrom(url) }
                .onFailure { HyperLog.w(TAG, "fetch $url failed", it) }
                .getOrNull()
            if (rules != null && !rules.isEmpty) {
                HyperLog.d(TAG, "fetched ${url}, v${rules.version}, strong=${rules.strong.size}")
                return@withContext rules
            }
        }
        null
    }

    private fun fetchFrom(url: String): MailHintRules? {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            setRequestProperty("User-Agent", "HyperCopy")
            // jsDelivr 的 @main 有缓存，加个时间戳参数免得一直拿到旧词表
            setRequestProperty("Cache-Control", "no-cache")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            return MailHintRules.fromJson(JSONObject(body)).copy(source = MailHintRules.SOURCE_CLOUD)
        } finally {
            connection.disconnect()
        }
    }
}
