package io.github.hypercopy.data.events

import android.content.Context
import io.github.hypercopy.data.JsonListStore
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

    /**
     * 处理这条文本时抛了异常。
     *
     * 以前异常只写日志，日志级别又是关的，结果和「什么都没发生」长得一模一样。
     */
    Failed,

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
    /**
     * 验证码事件的明文码，点一下就能复制。
     *
     * 验证码只在这里留一份历史：活动记录已经按时间倒序排好，
     * 再单独维护一张记录表就得把同一件事记两遍。
     */
    val code: String? = null,
    /**
     * 命中的是哪条规则。规则页的「命中 N 次」直接数这里，
     * 和活动记录天生同源，不会再出现两套数字对不上的情况。
     */
    val ruleId: String? = null,
)

/**
 * 验证码「看得到却没提取出来」的条数。
 *
 * [total] 是所有未识别的验证码事件，[imageMiss] 是其中属于图片码的那部分——
 * 两者分开是因为处理路径完全不同：普通未识别要扩关键词，图片码要改识别。
 */
data class CodeMissSummary(val total: Int, val imageMiss: Int) {
    val hasMiss: Boolean get() = total > 0
}

/**
 * 活动记录：把「命中 / 未命中 / 跳过 / 超时 / 启动失败 / 监听重建」按时间倒序留在本地。
 *
 * 只在内核里留最近 [MAX_ENTRIES] 条、且不超过 [KEEP_MILLIS]（3 天），不上传；写入按 [FLUSH_INTERVAL_MILLIS] 合并，
 * 复制很密集时不会每次都落盘。
 */
object EventLogRepository {
    private const val TAG = "HyperCopy"
    private const val FILE_NAME = "hypercopy_events.json"

    /**
     * 图片码未识别记录的固定前缀。
     *
     * 写（[io.github.hypercopy.sms.SmsCodeDispatcher.recordImageMiss]）和数（[codeMissSummary]）
     * 都从这里取，改文案时不会出现「写的是新词、数的还是旧词」。
     */
    const val IMAGE_MISS_PREFIX = "图片码未识别"
    private const val MAX_ENTRIES = 100
    private const val MAX_SMS_CODES = 30

    /** 记录只留 3 天：验证码几分钟就失效，跳转事件过了两天也没人再回头看。 */
    internal const val KEEP_MILLIS = 3L * 24 * 60 * 60 * 1000
    private const val FLUSH_INTERVAL_MILLIS = 1_000L

    private val lock = Any()
    private var cache: MutableList<EventEntry>? = null
    private var lastFlushAt = 0L
    private var dirty = false

    fun record(
        context: Context,
        kind: EventKind,
        detail: String,
        code: String? = null,
        ruleId: String? = null,
    ) {
        val appContext = context.applicationContext
        synchronized(lock) {
            val list = load(appContext)
            list.add(0, EventEntry(System.currentTimeMillis(), kind, detail, code, ruleId))
            trim(list)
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

    /**
     * 每条规则在这份活动记录里命中了几次。
     *
     * 规则页只展示这个数，不再读 RuleUsageStore：那张表是累计值、还会给「被跳过」的命中记数，
     * 和用户在活动记录里看到的条数天然不一致。这里按 Matched 事件数，两边永远对得上。
     */
    fun matchedCounts(context: Context): Map<String, Int> =
        read(context)
            .asSequence()
            .filter { it.kind == EventKind.Matched }
            .mapNotNull { it.ruleId }
            .groupingBy { it }
            .eachCount()

    fun clear(context: Context) {
        val appContext = context.applicationContext
        synchronized(lock) {
            val list = load(appContext)
            list.clear()
            write(appContext, list)
            dirty = false
        }
    }

    /**
     * 裁剪历史：先删最旧的非验证码事件。
     *
     * 一次复制就可能刷出「命中 + 启动」好几条跳转记录，纯按时间裁剪会把刚收到的验证码挤掉，
     * 所以验证码单独留 [MAX_SMS_CODES] 条保底，超出总量上限时才动它。
     */
    private fun trim(list: MutableList<EventEntry>) {
        val kept = retainWithinWindow(list, System.currentTimeMillis())
        if (kept.size != list.size) {
            list.clear()
            list.addAll(kept)
        }
        var smsKept = list.count { it.kind == EventKind.SmsCode }
        var index = list.lastIndex
        while (index >= 0 && (list.size > MAX_ENTRIES || smsKept > MAX_SMS_CODES)) {
            val entry = list[index]
            if (entry.kind == EventKind.SmsCode) {
                if (smsKept <= MAX_SMS_CODES) {
                    index--
                    continue
                }
                smsKept--
            }
            list.removeAt(index)
            index--
        }
    }

    private fun load(context: Context): MutableList<EventEntry> {
        cache?.let { return it }
        val list = mutableListOf<EventEntry>()
        JsonListStore.readItems(context, FILE_NAME, TAG).forEach { item ->
            list.add(
                EventEntry(
                    at = item.optLong("at", 0L),
                    kind = EventKind.fromName(item.optString("kind")),
                    detail = item.optString("detail"),
                    code = item.optString("code").takeIf { it.isNotEmpty() },
                    ruleId = item.optString("rule").takeIf { it.isNotEmpty() },
                ),
            )
        }
        val kept = retainWithinWindow(list, System.currentTimeMillis())
        if (kept.size != list.size) write(context, kept)
        val result = kept.toMutableList()
        cache = result
        return result
    }

    private fun write(context: Context, list: List<EventEntry>): Boolean {
        val array = JSONArray()
        list.forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("at", entry.at)
                    put("kind", entry.kind.name)
                    put("detail", entry.detail)
                    entry.code?.let { put("code", it) }
                    entry.ruleId?.let { put("rule", it) }
                },
            )
        }
        return JsonListStore.write(context, FILE_NAME, array, TAG)
    }
}

/**
 * 只留下 [EventLogRepository.KEEP_MILLIS] 内的记录。
 *
 * 单独拎出来是为了能直接单测：这一层不碰文件也不碰 Context。时间戳在未来的（改过系统时间）
 * 一并保留，用户刚记的一条不该因为时钟不准被吞掉。
 */
internal fun retainWithinWindow(entries: List<EventEntry>, now: Long): List<EventEntry> {
    val cutoff = now - EventLogRepository.KEEP_MILLIS
    return entries.filter { it.at >= cutoff }
}

/**
 * 这条记录是不是「验证码没提取出来」。
 *
 * 判据是「验证码事件且没有 code」，不匹配 detail 文案：成功提取的码一律带 code。
 * 首页的「错过 N 条」和活动记录页的「未识别」筛选共用这一条界限，两处数字才不会打架。
 */
internal fun EventEntry.isCodeMiss(): Boolean =
    kind == EventKind.SmsCode && code.isNullOrBlank()

/** 是不是「图片码没认出来」——未识别的子集，处理方向完全不同（改识别 vs 扩关键词）。 */
internal fun EventEntry.isImageMiss(): Boolean =
    isCodeMiss() && detail.startsWith(EventLogRepository.IMAGE_MISS_PREFIX)

/**
 * 数「验证码没提取出来」的条数，纯函数，方便直接单测。
 *
 * 只认验证码事件；带 code 的是提取成功的，不算错过。图片码单独数一份，
 * 因为那是唯一能靠改识别逻辑改善的一类。
 */
internal fun summarizeMisses(entries: List<EventEntry>): CodeMissSummary {
    var total = 0
    var imageMiss = 0
    entries.forEach { entry ->
        if (!entry.isCodeMiss()) return@forEach
        total++
        if (entry.isImageMiss()) imageMiss++
    }
    return CodeMissSummary(total, imageMiss)
}
