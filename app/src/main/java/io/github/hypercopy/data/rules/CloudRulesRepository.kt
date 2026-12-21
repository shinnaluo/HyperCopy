package io.github.hypercopy.data.rules

import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.sms.SmsCodeExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 远端规则仓库。支持从 GitHub API 或加速源拉取规则。
 */
class CloudRulesRepository(private val source: String = Config.CLOUD_SOURCE_GITHUB) {

    suspend fun listRules(folder: String): List<CloudRule> = withContext(Dispatchers.IO) {
        HyperLog.d(TAG, "listRules: source=$source, folder=$folder")
        when (source) {
            Config.CLOUD_SOURCE_ACCELERATED -> listRulesFromAccelerated(folder)
            else -> listRulesFromGithub(folder)
        }
    }

    /**
     * 短信分类下的条目不是 RuleConfig，而是验证码关键词包：
     * `{"name":"验证码通用","keywords":["验证码","动态码"]}`，也接受 `"a,b,c"` 的逗号串。
     */
    suspend fun downloadSmsKeywords(cloudRule: CloudRule): List<String> = withContext(Dispatchers.IO) {
        HyperLog.d(TAG, "downloadSmsKeywords: url=${cloudRule.downloadUrl}")
        if (cloudRule.downloadUrl.isBlank()) throw CloudRuleException(CloudRuleError.MissingDownloadUrl)
        val raw = readText(cloudRule.downloadUrl)
        val json = runCatching { JSONObject(raw) }.getOrElse { throw CloudRuleException(CloudRuleError.ParseFailed, it) }
        val keywords = mutableListOf<String>()
        when (val node = json.opt("keywords")) {
            is JSONArray -> for (i in 0 until node.length()) {
                node.optString(i).trim().takeIf { it.isNotEmpty() }?.let(keywords::add)
            }

            is String -> keywords += SmsCodeExtractor.parseKeywords(node)
            else -> Unit
        }
        // 单条没写 keywords 时，退化成「文件名即关键词」，至少不会静默什么也不加
        if (keywords.isEmpty()) keywords += cloudRule.name
        keywords.distinct()
    }

    suspend fun downloadRule(cloudRule: CloudRule): RuleConfig = withContext(Dispatchers.IO) {
        HyperLog.d(TAG, "downloadRule: url=${cloudRule.downloadUrl}")
        when (source) {
            Config.CLOUD_SOURCE_ACCELERATED -> downloadRuleFromAccelerated(cloudRule)
            else -> downloadRuleFromGithub(cloudRule)
        }
    }

    // ===== 加速源 =====

    private fun listRulesFromAccelerated(folder: String): List<CloudRule> {
        val indexUrl = "$ACCELERATED_BASE/index.json"
        HyperLog.d(TAG, "listRulesFromAccelerated: $indexUrl")
        val (status, body) = httpGet(indexUrl)
        if (status != HttpURLConnection.HTTP_OK) throw CloudRuleException(CloudRuleError.LoadFailed)
        val array = JSONArray(body)
        return buildList {
            for (i in 0 until array.length()) {
                val entry = array.optJSONObject(i) ?: continue
                val file = entry.optString("file")
                if (!file.contains("/$folder/")) continue
                val fileName = file.substringAfterLast("/")
                val parsed = parseRuleFileName(fileName) ?: continue
                add(
                    CloudRule(
                        name = entry.optString("name", parsed.name),
                        packageName = parsed.packageName,
                        fileName = fileName,
                        folder = folder,
                        downloadUrl = "$ACCELERATED_BASE/${file.removePrefix("rules/")}",
                        size = 0L,
                        // index.json 里的内容 hash：客户端拿它和本地记的比对，判断远端是否改过
                        hash = entry.optString("hash"),
                    ),
                )
            }
        }
    }

    private fun downloadRuleFromAccelerated(cloudRule: CloudRule): RuleConfig {
        if (cloudRule.downloadUrl.isBlank()) throw CloudRuleException(CloudRuleError.MissingDownloadUrl)
        HyperLog.d(TAG, "downloadRuleFromAccelerated: ${cloudRule.downloadUrl}")
        val raw = readText(cloudRule.downloadUrl)
        val parsed = parseCloudRuleContent(raw)
        val stableId = "cloud_${cloudRule.folder}_${cloudRule.fileNameWithoutExt()}"
        val category = resolveCategory(cloudRule.folder, parsed.category)
        return parsed.copy(id = stableId, name = cloudRule.name, category = category)
    }

    // ===== GitHub =====

    private fun listRulesFromGithub(folder: String): List<CloudRule> {
        val endpoint = "$GITHUB_API_BASE/repos/$REPO/contents/$folder"
        val response = readJsonArray(endpoint)
        return buildList {
            for (index in 0 until response.length()) {
                val entry = response.optJSONObject(index) ?: continue
                if (entry.optString("type") != "file") continue
                val fileName = entry.optString("name")
                if (!fileName.endsWith(".json", ignoreCase = true)) continue
                val parsed = parseRuleFileName(fileName) ?: continue
                add(
                    CloudRule(
                        name = parsed.name,
                        packageName = parsed.packageName,
                        fileName = fileName,
                        folder = folder,
                        downloadUrl = entry.optString("download_url"),
                        size = entry.optLong("size", 0L),
                    ),
                )
            }
        }
    }

    private fun downloadRuleFromGithub(cloudRule: CloudRule): RuleConfig {
        if (cloudRule.downloadUrl.isBlank()) throw CloudRuleException(CloudRuleError.MissingDownloadUrl)
        val raw = readText(cloudRule.downloadUrl)
        val parsed = parseCloudRuleContent(raw)
        val stableId = "cloud_${cloudRule.folder}_${cloudRule.fileNameWithoutExt()}"
        val category = resolveCategory(cloudRule.folder, parsed.category)
        return parsed.copy(id = stableId, name = cloudRule.name, category = category)
    }

    // ===== 通用 =====

    private fun resolveCategory(folder: String, parsed: RuleCategory): RuleCategory = when (folder) {
        FOLDER_LINK -> RuleCategory.Link
        FOLDER_TEXT -> when (parsed) {
            RuleCategory.Text, RuleCategory.Address, RuleCategory.Express -> parsed
            else -> RuleCategory.Text
        }
        else -> parsed
    }

    private fun readJsonArray(url: String): JSONArray {
        val (status, body) = httpGet(url)
        if (status == HttpURLConnection.HTTP_NOT_FOUND) return JSONArray()
        if (status != HttpURLConnection.HTTP_OK) throw CloudRuleException(CloudRuleError.LoadFailed)
        return JSONArray(body)
    }

    private fun readText(url: String): String {
        val (status, body) = httpGet(url)
        if (status != HttpURLConnection.HTTP_OK) throw CloudRuleException(CloudRuleError.DownloadFailed)
        return body
    }

    private fun httpGet(url: String): HttpResult {
        var connection: HttpURLConnection? = null
        return try {
            HyperLog.d(TAG, "httpGet: $url")
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", ACCEPT_HEADER)
                setRequestProperty("User-Agent", USER_AGENT)
                instanceFollowRedirects = true
            }
            val code = connection.responseCode
            val body = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()
                ?.use { it.readText() }
                .orEmpty()
            HyperLog.d(TAG, "httpGet: code=$code, body.length=${body.length}")
            HttpResult(code, body)
        } catch (e: Exception) {
            HyperLog.e(TAG, "httpGet failed: $url", e)
            throw CloudRuleException(CloudRuleError.NetworkError, e)
        } finally {
            connection?.disconnect()
        }
    }

    private fun parseRuleFileName(fileName: String): ParsedFileName? {
        if (!fileName.endsWith(".json", ignoreCase = true)) return null
        val base = fileName.removeSuffix(".json").removeSuffix(".JSON")
        val underscoreIndex = base.lastIndexOf('_')
        return if (underscoreIndex > 0 && underscoreIndex < base.length - 1) {
            ParsedFileName(base.substring(0, underscoreIndex), base.substring(underscoreIndex + 1))
        } else {
            ParsedFileName(base, "")
        }
    }

    private data class ParsedFileName(val name: String, val packageName: String)

    private data class HttpResult(val status: Int, val body: String)

    companion object {
        private const val TAG = "HyperCopy-CloudRules"
        private const val GITHUB_API_BASE = "https://api.github.com"
        // 指向本仓库的 fork：规则改动 push 到 main，App 下次拉取即生效
        private const val REPO = "shinnaluo/HyperCopy_Rules"
        // 加速源读仓库根目录的 index.json，文件走 jsDelivr，不依赖自建静态站
        private const val ACCELERATED_BASE = "https://cdn.jsdelivr.net/gh/shinnaluo/HyperCopy_Rules@main"
        private const val FOLDER_LINK = "link"
        private const val FOLDER_TEXT = "text"
        private const val TIMEOUT_MS = 15_000
        private const val ACCEPT_HEADER = "application/vnd.github+json"
        private const val USER_AGENT = "HyperCopy"
    }
}

data class CloudRule(
    val name: String,
    val packageName: String,
    val fileName: String,
    val folder: String,
    val downloadUrl: String,
    val size: Long,
    /** 远端内容 hash（加速源才有）；空串表示这一条不参与更新比对 */
    val hash: String = "",
) {
    fun fileNameWithoutExt(): String =
        if (fileName.endsWith(".json", ignoreCase = true)) fileName.removeSuffix(".json").removeSuffix(".JSON") else fileName

    val category: RuleCategory
        get() = if (folder == "text") RuleCategory.Text else RuleCategory.Link
}

enum class CloudRuleError {
    MissingDownloadUrl,
    LoadFailed,
    DownloadFailed,
    NetworkError,
    ParseFailed,
}

class CloudRuleException(val error: CloudRuleError, cause: Throwable? = null) : Exception(error.name, cause)

/**
 * 云端规则文件的正文 -> 一条规则。
 *
 * 形状判断复用 [rulesFromJson]，不再自己抄一遍 `[` / `{` / `rules` 那三个分支。
 *
 * 关键是最后那道「到底有没有匹配条件」的检查：空正文、`[]`、`{}`、`{"error":"..."}`、
 * 以及根本不是 JSON 的一页 HTML（加速源被运营商或代理插了公告页就是这么来的），
 * 以前全都会解析成一条「匹配正则和触发器都是空的」规则。它不进触发索引、永远匹配不到任何文本，
 * 却照样装进规则库、版本账也记上 hash——用户看到的是「已添加」，之后再点「下载全部」
 * 也不会重下，因为账上写着已经是最新。留着它在库里只会占一行、并在体检里刷一条问题。
 * 解析不出来就报解析失败，让上层弹「云端内容解析失败」，比装作装好了强。
 */
internal fun parseCloudRuleContent(text: String): RuleConfig {
    val parsed = try {
        rulesFromJson(text).firstOrNull()
    } catch (e: Exception) {
        throw CloudRuleException(CloudRuleError.ParseFailed, e)
    }
    return usableCloudRule(parsed)
}

/**
 * 解析结果到底是不是一条能用的规则。
 *
 * 只认一件事：有没有匹配条件。没有匹配正则、也没有触发器，这条规则永远匹配不到任何文本。
 * 拆出来是为了能直接单测——`org.json` 在单测里是空实现，走真 JSON 反而测不到这段判断。
 */
internal fun usableCloudRule(rule: RuleConfig?): RuleConfig {
    if (rule == null) throw CloudRuleException(CloudRuleError.ParseFailed)
    if (rule.matchRegex.isBlank() && rule.triggerRegexes.none { it.isNotBlank() }) {
        throw CloudRuleException(CloudRuleError.ParseFailed)
    }
    return rule
}

