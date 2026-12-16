package io.github.hypercopy.data.history

import android.content.Context
import io.github.hypercopy.data.AtomicWrite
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
    val trigger: String,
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
                trigger = item.optString("trigger"),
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
        trigger: String,
        result: String = JumpResult.OK,
        reason: String = "",
        at: Long = System.currentTimeMillis(),
    ) {
        val entry = JumpHistoryEntry(
            at = at,
            ruleName = ruleName.take(MAX_TEXT_LENGTH),
            appLabel = appLabel.take(MAX_TEXT_LENGTH),
            packageName = packageName.take(MAX_TEXT_LENGTH),
            link = link.take(MAX_LINK_LENGTH),
            trigger = trigger,
            result = result,
            reason = reason.take(MAX_TEXT_LENGTH),
        )
        val next = (listOf(entry) + read()).take(MAX_ENTRIES)
        persist(next)
    }

    @Synchronized
    fun clear() {
        // 主文件 + .bak 一起删：只删主文件的话，下次读会退回备份，清掉的历史又回来了
        runCatching { AtomicWrite.delete(context.filesDir.resolve(FILE_NAME)) }
    }

    private fun persist(entries: List<JumpHistoryEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("at", entry.at)
                    .put("ruleName", entry.ruleName)
                    .put("appLabel", entry.appLabel)
                    .put("packageName", entry.packageName)
                    .put("link", entry.link)
                    .put("trigger", entry.trigger)
                    .put("result", entry.result)
                    .put("reason", entry.reason),
            )
        }
        JsonListStore.write(context, FILE_NAME, array, TAG)
    }

    companion object {
        private const val TAG = "HyperCopy"
        const val FILE_NAME = "jump_history.json"
        const val MAX_ENTRIES = 100
        private const val KEEP_MILLIS = 3L * 24 * 60 * 60 * 1000
        private const val MAX_TEXT_LENGTH = 64
        private const val MAX_LINK_LENGTH = 180
    }
}