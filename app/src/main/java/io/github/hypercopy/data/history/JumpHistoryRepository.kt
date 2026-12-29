package io.github.hypercopy.data.history

import io.github.hypercopy.HyperLog.TAG
import android.content.Context
import io.github.hypercopy.data.JsonListStore
import org.json.JSONArray
import org.json.JSONObject

/** 一次跳转记录：跳了哪个规则、落到哪个 App、跳的是哪条链接，以及最后跳成没跳成。 */
data class JumpHistoryEntry(
    val at: Long,
    val ruleName: String,
    val appLabel: String,
    val packageName: String,
    val link: String,
    /** 结果码：`ok` / `open_app_only` / `failed`，老记录为空串。 */
    val result: String = "",
    /** 结果补充说明，只在非 `ok` 时有意义。 */
    val reason: String = "",
)

/** 跳转结果码，存进 [JumpHistoryEntry.result]。 */
object JumpResult {
    const val OK = "ok"

    /** 目标应用没注册这类链接入口，只把 App 拉起来。 */
    const val OPEN_APP_ONLY = "open_app_only"
    const val FAILED = "failed"

    /** 失败原因：目标没注册这类链接（云取这类只认剪贴板的 App 就是这样）。 */
    const val REASON_TARGET_REJECTS = "target_rejects"

    /** 失败原因：授权/启动这一步返回失败。 */
    const val REASON_LAUNCH_FAILED = "launch_failed"

    /**
     * 命中了、也弹出来了，但岛/通知到点自己收走，用户一下都没点。
     *
     * 这不算失败（没人点过，谈不上成没成），可对用户来说和「没反应」长得一样：
     * 以前这种情况一步记录都不留，只能靠回忆。记一条就能在记录页看到「复制过、命中了哪个 App」，
     * 并从这里再跳一次。
     */
    const val EXPIRED = "expired"
}

/**
 * 跳转历史：跳转真正发起或用户确认后追加一条，只在本地留最近 [MAX_ENTRIES] 条、且不超过 3 天。
 * 纯本地文件，不上传；只存规则名、包名和链接，不存剪贴板全文。
 */
class JumpHistoryRepository(private val context: Context) {

    @Synchronized
    fun read(): List<JumpHistoryEntry> {
        val cutoff = System.currentTimeMillis() - KEEP_MILLIS
        return JsonListStore.readItems(context, FILE_NAME, TAG).map { item ->
            JumpHistoryEntry(
                at = item.optLong("at", 0L),
                ruleName = item.optString("ruleName"),
                appLabel = item.optString("appLabel"),
                packageName = item.optString("packageName"),
                link = item.optString("link"),
                result = item.optString("result"),
                reason = item.optString("reason"),
            )
        }.filter { it.at >= cutoff }
    }

    @Synchronized
    fun record(
        ruleName: String,
        appLabel: String,
        packageName: String,
        link: String,
        result: String = JumpResult.OK,
        reason: String = "",
        at: Long = System.currentTimeMillis(),
    ) {
        val entry = JumpHistoryEntry(
            at = at,
            ruleName = ruleName.take(MAX_TEXT_LENGTH),
            appLabel = appLabel.take(MAX_TEXT_LENGTH),
            packageName = packageName.take(MAX_TEXT_LENGTH),
            link = clipJumpLink(link),
            result = result,
            reason = reason.take(MAX_TEXT_LENGTH),
        )
        val next = (listOf(entry) + read()).take(MAX_ENTRIES)
        persist(next)
    }

    /** 整份历史导出，给整包备份用；过期条目照旧先滤掉。 */
    @Synchronized
    fun exportJson(): JSONArray = toArray(read())

    /**
     * 用备份里的历史覆盖本地，返回写进去的条数。
     *
     * 恢复时不按时间窗再滤一次：备份是「那一刻的快照」，跨时区换机、系统时间不齐时会
     * 把刚备份下来的记录全判成过期。这里只做条数上限。
     */
    @Synchronized
    fun restoreJson(array: JSONArray): Int {
        val entries = parseEntries(array).take(MAX_ENTRIES)
        // 写盘失败不能照报全条数：和记录/名册/词表同一口径，落盘成没成要如实说，
        // 否则坏段在 FullBackup.sectionFailed 里数不出来，用户换机后历史是空的才发现
        val written = persist(entries)
        return if (written) entries.size else 0
    }

    private fun toArray(entries: List<JumpHistoryEntry>): JSONArray {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("at", entry.at)
                    .put("ruleName", entry.ruleName)
                    .put("appLabel", entry.appLabel)
                    .put("packageName", entry.packageName)
                    .put("link", entry.link)
                    .put("result", entry.result)
                    .put("reason", entry.reason),
            )
        }
        return array
    }

    private fun parseEntries(array: JSONArray): List<JumpHistoryEntry> = buildList {
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            add(
                JumpHistoryEntry(
                    at = item.optLong("at", 0L),
                    ruleName = item.optString("ruleName"),
                    appLabel = item.optString("appLabel"),
                    packageName = item.optString("packageName"),
                    link = item.optString("link"),
                    result = item.optString("result"),
                    reason = item.optString("reason"),
                ),
            )
        }
    }

    private fun persist(entries: List<JumpHistoryEntry>): Boolean =
        JsonListStore.write(context, FILE_NAME, toArray(entries), TAG)

    companion object {
        const val FILE_NAME = "jump_history.json"
        const val MAX_ENTRIES = 100
        private const val KEEP_MILLIS = 3L * 24 * 60 * 60 * 1000
        private const val MAX_TEXT_LENGTH = 64
    }
}