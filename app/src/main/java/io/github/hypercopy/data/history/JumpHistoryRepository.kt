package io.github.hypercopy.data.history

import android.content.Context
import io.github.hypercopy.HyperLog
import org.json.JSONArray
import org.json.JSONObject

/** 一次跳转记录：跳了哪个规则、落到哪个 App、跳的是哪条链接。 */
data class JumpHistoryEntry(
    val at: Long,
    val ruleName: String,
    val appLabel: String,
    val packageName: String,
    val link: String,
    val trigger: String,
)

/**
 * 跳转历史：跳转真正发起或用户确认后追加一条，只在本地留最近 [MAX_ENTRIES] 条。
 * 纯本地文件，不上传；只存规则名、包名和链接，不存剪贴板全文。
 */
class JumpHistoryRepository(private val context: Context) {

    @Synchronized
    fun read(): List<JumpHistoryEntry> {
        val file = context.filesDir.resolve(FILE_NAME)
        if (!file.exists()) return emptyList()
        val text = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        return runCatching {
            val array = JSONArray(text)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(
                        JumpHistoryEntry(
                            at = item.optLong("at", 0L),
                            ruleName = item.optString("ruleName"),
                            appLabel = item.optString("appLabel"),
                            packageName = item.optString("packageName"),
                            link = item.optString("link"),
                            trigger = item.optString("trigger"),
                        ),
                    )
                }
            }
        }.getOrElse {
            HyperLog.w(TAG, "read jump history failed: ${it.message}")
            emptyList()
        }
    }

    @Synchronized
    fun record(
        ruleName: String,
        appLabel: String,
        packageName: String,
        link: String,
        trigger: String,
        at: Long = System.currentTimeMillis(),
    ) {
        val entry = JumpHistoryEntry(
            at = at,
            ruleName = ruleName.take(MAX_TEXT_LENGTH),
            appLabel = appLabel.take(MAX_TEXT_LENGTH),
            packageName = packageName.take(MAX_TEXT_LENGTH),
            link = link.take(MAX_LINK_LENGTH),
            trigger = trigger,
        )
        val next = (listOf(entry) + read()).take(MAX_ENTRIES)
        persist(next)
    }

    @Synchronized
    fun clear() {
        runCatching { context.filesDir.resolve(FILE_NAME).delete() }
    }

    private fun persist(entries: List<JumpHistoryEntry>) {
        runCatching {
            val array = JSONArray()
            entries.forEach { entry ->
                array.put(
                    JSONObject()
                        .put("at", entry.at)
                        .put("ruleName", entry.ruleName)
                        .put("appLabel", entry.appLabel)
                        .put("packageName", entry.packageName)
                        .put("link", entry.link)
                        .put("trigger", entry.trigger),
                )
            }
            context.filesDir.resolve(FILE_NAME).writeText(array.toString())
        }.onFailure { HyperLog.w(TAG, "write jump history failed: ${it.message}") }
    }

    companion object {
        private const val TAG = "HyperCopy"
        const val FILE_NAME = "jump_history.json"
        const val MAX_ENTRIES = 100
        private const val MAX_TEXT_LENGTH = 64
        private const val MAX_LINK_LENGTH = 180
    }
}