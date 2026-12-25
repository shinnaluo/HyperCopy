package io.github.hypercopy.link

import android.content.Context
import android.content.SharedPreferences
import io.github.hypercopy.Config
import org.json.JSONArray
import org.json.JSONObject

/**
 * 最近一次「点链接拦截」真的发生过的证据。
 *
 * 「点链接拦截」这条链路横跨两个进程：system_server 里的 hook 决定要不要改道，
 * 改道之后才落到 App 的 [io.github.hypercopy.clipboard.handling.LinkInterceptActivity]。
 * 用户开了开关、也选了应用，点链接却什么都没变——这时要分清是
 *
 * 1. hook 没装上 / LSPosed 没勾选本模块；
 * 2. hook 装上了，但这条链接没命中规则（按设计就该原样放行）；
 * 3. 改道成功了，但规则判定后没找到目标应用。
 *
 * 落点处记一行时间戳，就把第 1 种情况排除掉：**只要这一行有时间，就说明 hook 在跑**。
 * 记录只写在本机 prefs 里，不进整包备份（属于本机运行状态，跨设备搬过去只会误导诊断）。
 */
object LinkInterceptProbe {
    private const val PREFS = "hypercopy_link_probe"
    private const val KEY_AT = "at"
    private const val KEY_SOURCE = "source"
    private const val KEY_HOST = "host"
    private const val KEY_VERDICT = "verdict"
    private const val KEY_TARGET = "target"
    private const val KEY_KEYS = "keys"

    /** 来源包名和链接主机名都可能很长，诊断页一行放不下，超出的截掉。 */
    private const val MAX_TEXT = 48

    /** 判定记录上限：够看清「点了几次分别卡在哪」，又不至于把 prefs 撑大。 */
    private const val MAX_ATTEMPTS = 6

    data class Event(val at: Long, val source: String, val host: String)

    /**
     * 一次判定（成功也算）。
     *
     * [verdict] 用 [LinkProbeVerdict] 的取值；[keys] 是那次 Intent extras 的键名，
     * 只在没认出地址时才带——它就是判断「客户端换了键名」的直接证据。
     */
    data class Attempt(
        val at: Long,
        val verdict: String,
        val source: String,
        val target: String,
        val host: String,
        val keys: String,
    )

    fun record(context: Context, source: String, url: String) {
        runCatching {
            prefs(context).edit()
                .putLong(KEY_AT, System.currentTimeMillis())
                .putString(KEY_SOURCE, clamp(source))
                .putString(KEY_HOST, clamp(hostOf(url)))
                .apply()
        }
    }

    /** hook 判定完推过来的那条：只按最近几条留，最新的一条排最前。 */
    fun recordAttempt(context: Context, attempt: Attempt) {
        runCatching {
            val attempts = ArrayList(readAttempts(context))
            attempts.add(0, attempt.copy(at = if (attempt.at > 0L) attempt.at else System.currentTimeMillis()))
            val array = JSONArray()
            attempts.take(MAX_ATTEMPTS).forEach { item ->
                array.put(
                    JSONObject()
                        .put(KEY_AT, item.at)
                        .put(KEY_VERDICT, item.verdict)
                        .put(KEY_SOURCE, clamp(item.source))
                        .put(KEY_TARGET, clamp(item.target))
                        .put(KEY_HOST, clamp(item.host))
                        .put(KEY_KEYS, clamp(item.keys)),
                )
            }
            prefs(context).edit().putString(Config.KEY_LINK_PROBE_ATTEMPTS, array.toString()).apply()
        }
    }

    fun readAttempts(context: Context): List<Attempt> = runCatching {
        val raw = prefs(context).getString(Config.KEY_LINK_PROBE_ATTEMPTS, null) ?: return emptyList()
        val array = JSONArray(raw)
        val result = ArrayList<Attempt>(array.length())
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            result.add(
                Attempt(
                    at = item.optLong(KEY_AT, 0L),
                    verdict = item.optString(KEY_VERDICT, ""),
                    source = item.optString(KEY_SOURCE, ""),
                    target = item.optString(KEY_TARGET, ""),
                    host = item.optString(KEY_HOST, ""),
                    keys = item.optString(KEY_KEYS, ""),
                ),
            )
        }
        result
    }.getOrDefault(emptyList())

    fun clearAttempts(context: Context) {
        runCatching { prefs(context).edit().remove(Config.KEY_LINK_PROBE_ATTEMPTS).apply() }
    }

    fun read(context: Context): Event? = runCatching {
        val prefs = prefs(context)
        val at = prefs.getLong(KEY_AT, 0L)
        if (at <= 0L) {
            null
        } else {
            Event(
                at = at,
                source = prefs.getString(KEY_SOURCE, "").orEmpty(),
                host = prefs.getString(KEY_HOST, "").orEmpty(),
            )
        }
    }.getOrNull()

    /**
     * 只留主机名：诊断要回答的是「哪个站的链接被接过」，完整链接可能带 token，
     * 不该为了排查把它落到另一个地方存起来。
     *
     * 不用 `android.net.Uri`：这段要在 JVM 单测里跑，而单测环境里 `Uri` 是桩，
     * 这里又只需要主机名，按字符串切就够，还省得为一个字段走一遍解析。
     */
    internal fun hostOf(url: String): String {
        // 只认网页链接：诊断栏写的是「哪个站点」，tbopen:// 这类专属 scheme 的「主机名」
        // 显示出来只会让人以为 HyperCopy 接管过它（实际按策略一律放行）
        if (!LinkInterceptPolicy.isWebScheme(url.substringBefore("://", ""))) return ""
        val rest = url.substringAfter("://", "")
        if (rest.isEmpty()) return ""
        return rest.substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfter('@')
            .substringBefore(':')
    }

    private fun clamp(value: String): String =
        if (value.length > MAX_TEXT) value.take(MAX_TEXT - 1) + "…" else value

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
