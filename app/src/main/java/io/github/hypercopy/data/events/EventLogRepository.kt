package io.github.hypercopy.data.events

import android.content.Context
import io.github.hypercopy.HyperLog
import org.json.JSONArray
import org.json.JSONObject

/** 一次剪贴板处理的结果类型。 */
enum class EventKind {
    /** 命中规则并已发起跳转。 */
    Matched,

    /** 看起来像链接，但没有规则匹配。 */
    NoMatch,

    /** 被 App 名单或「同 App 不跳」挡掉。 */
    Skipped,

    /** WebView 解析超时，已回退到原始链接。 */
    Timeout,

    /** Intent 启动失败。 */
    LaunchFailed,

    /** Shizuku 监听子进程异常退出后自动重建。 */
    MonitorRestarted,

    /** 监听连续重建失败，已停止。 */
    MonitorStopped,

    /** 权限在运行中失效。 */
    PermissionLost,

    /** 从短信里提取到验证码，已复制 / 已提示。 */
    SmsCode;

    companion object {
        fun fromName(name: String): EventKind = EventKind.entries.firstOrNull { it.name == name } ?: NoMatch
    }
}

data class EventEntry(
    val at: Long,
    val kind: EventKind,
    val detail: String,
)

/**
 * 活动记录：把「命中 / 未命中 / 跳过 / 超时 / 启动失败 / 监听重建」按时间倒序留在本地。
 *
 * 只在内核里留最近 [MAX_ENTRIES] 条，不上传；写入按 [FLUSH_INTERVAL_MILLIS] 合并，
 * 复制很密集时不会每次都落盘。
 */
object EventLogRepository {
    private const val TAG = "HyperCopy"
    private const val FILE_NAME = "hypercopy_events.json"
    private const val MAX_ENTRIES = 100
    private const val FLUSH_INTERVAL_MILLIS = 1_000L

    private val lock = Any()
    private var cache: MutableList<EventEntry>? = null
    private var lastFlushAt = 0L
    private var dirty = false

    fun record(context: Context, kind: EventKind, detail: String) {
        val appContext = context.applicationContext
        synchronized(lock) {
            val list = load(appContext)
            list.add(0, EventEntry(System.currentTimeMillis(), kind, detail))
            while (list.size > MAX_ENTRIES) list.removeAt(list.lastIndex)
            val now = System.currentTimeMillis()
            if (now - lastFlushAt >= FLUSH_INTERVAL_MILLIS) {
                if (write(appContext, list)) {
                    lastFlushAt = now
                    dirty = false
                }
            } else {
                dirty = true
            }
        }
    }

    fun read(context: Context): List<EventEntry> {
        val appContext = context.applicationContext
        synchronized(lock) {
            val list = load(appContext)
            if (dirty && write(appContext, list)) dirty = false
            return list.toList()
        }
    }

    fun clear(context: Context) {
        val appContext = context.applicationContext
        synchronized(lock) {
            val list = load(appContext)
            list.clear()
            write(appContext, list)
            dirty = false
        }
    }

    private fun load(context: Context): MutableList<EventEntry> {
        cache?.let { return it }
        val list = mutableListOf<EventEntry>()
        val file = context.filesDir.resolve(FILE_NAME)
        if (file.exists()) {
            val text = runCatching { file.readText() }.getOrNull()
            if (!text.isNullOrBlank()) {
                runCatching {
                    val array = JSONArray(text)
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        list.add(
                            EventEntry(
                                at = item.optLong("at", 0L),
                                kind = EventKind.fromName(item.optString("kind")),
                                detail = item.optString("detail"),
                            ),
                        )
                    }
                }.onFailure { HyperLog.w(TAG, "read events failed: ${it.message}") }
            }
        }
        cache = list
        return list
    }

    private fun write(context: Context, list: List<EventEntry>): Boolean {
        val array = JSONArray()
        list.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("at", entry.at)
                    put("kind", entry.kind.name)
                    put("detail", entry.detail)
                },
            )
        }
        val file = context.filesDir.resolve(FILE_NAME)
        return runCatching { file.writeText(array.toString()) }
            .onFailure { HyperLog.w(TAG, "write events failed: ${it.message}") }
            .isSuccess
    }
}