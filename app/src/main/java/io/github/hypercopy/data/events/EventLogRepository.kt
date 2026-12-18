package io.github.hypercopy.data.events

import io.github.hypercopy.HyperLog.TAG
import android.content.Context
import android.os.SystemClock
import io.github.hypercopy.data.JsonListStore
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** 一次剪贴板处理的结果类型。 */
enum class EventKind {
    /** 命中规则并已发起跳转。 */
    Matched,

    /** 看起来像链接，但没有规则匹配。 */
    NoMatch,

    /** 被 App 名单或「同 App 不跳」挡掉。 */
    Skipped,

    /** 网页解析失败（超时或解析不到跳转参数），已退到系统链接。 */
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
    /**
     * 这条是不是「图片码没认出来」。
     *
     * 以前靠 detail 的中文前缀判断，等于把展示文案当数据用：文案一改、或者换语言，
     * 判定就失效。现在写成结构化字段，detail 只负责给人看。
     */
    val imageMiss: Boolean = false,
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
    private const val FILE_NAME = "hypercopy_events.json"

    /**
     * 老版本写下的图片码记录用的前缀。
     *
     * 新记录都带 [EventEntry.imageMiss] 字段，这个前缀只用来识别升级前那几天留下的旧条目，
     * 等它们超出保留期就自然淘汰。不要再往 detail 里拼这个字符串。
     */
    const val IMAGE_MISS_PREFIX = "图片码未识别"
    private const val MAX_ENTRIES = 100

    /**
     * 验证码在 [MAX_ENTRIES] 里最多占这么多条。
     *
     * 这是个硬上限，不是「超量才动」的保底：一天里收了几十条码时，最早的码会先于 3 天期限被裁掉。
     * 留这个上限是为了不让验证码把事件记录（命中 / 未命中 / 跳过）整段挤没——排查问题时
     * 既要看码，也要看复制了却没跳的那些。记录页底部那句说明必须和这里保持一致。
     */
    private const val MAX_SMS_CODES = 30

    /** 记录只留 3 天：验证码几分钟就失效，跳转事件过了两天也没人再回头看。 */
    internal const val KEEP_MILLIS = 3L * 24 * 60 * 60 * 1000
    private const val FLUSH_INTERVAL_MILLIS = 1_000L

    private val lock = Any()
    private var cache: MutableList<EventEntry>? = null

    /**
     * 上次真正写盘的时刻，用单调时钟。
     *
     * 原来用的是墙上时钟：用户把时间往回改一次，`now - lastFlushAt` 就是负数，算出来的
     * 「还差多久」比窗口还大，这一次写盘会被排到一小时后——这段时间里的记录只在内存里，
     * 进程一被回收就全没了。单调时钟不会有这个问题，重启后从 0 开始，最多多写一次。
     */
    private var lastFlushAt = 0L

    /** 有待落盘的改动；跨线程读写，标成 volatile。 */
    @Volatile
    private var dirty = false

    /** 已经排了一次写盘任务：连续复制只排一次，不再「命中一次就整表序列化」。 */
    @Volatile
    private var flushPending = false

    /** 落盘一律走这条后台线程：广播接收、首页 onResume 都在主线程，不能在那里写文件。 */
    private val flushExecutor = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "HyperCopyEventFlush").also { it.isDaemon = true }
    }

    fun record(
        context: Context,
        kind: EventKind,
        detail: String,
        code: String? = null,
        ruleId: String? = null,
        imageMiss: Boolean = false,
    ) {
        val appContext = context.applicationContext
        synchronized(lock) {
            val list = load(appContext)
            list.add(0, EventEntry(System.currentTimeMillis(), kind, detail, code, ruleId, imageMiss))
            trim(list)
            dirty = true
        }
        scheduleFlush(appContext)
    }

    /**
     * 读历史，只读不写。
     *
     * 以前这里发现 dirty 就当场写盘，而首页 ON_RESUME 就是在主线程调它——
     * 冷启动回首页偶尔会顿一下。现在写盘交给 [flushExecutor]，这里只负责把它排上。
     */
    fun read(context: Context): List<EventEntry> {
        val appContext = context.applicationContext
        val snapshot = synchronized(lock) {
            val list = load(appContext)
            // 进程可能是长驻的：缓存建好之后就再没人回来裁剪，3 天前的记录会一直挂在页面上，
            // 和「只留 3 天」的说法对不上。读的时候顺手清一次，最多 100 条，代价可忽略。
            prune(list)
            list.toList()
        }
        if (dirty) scheduleFlush(appContext)
        return snapshot
    }

    /**
     * 排一次写盘：一秒内的连续改动合并成一次，最近的写入时间用来算该等多久。
     */
    private fun scheduleFlush(context: Context) {
        if (flushPending) return
        flushPending = true
        val elapsed = SystemClock.elapsedRealtime() - lastFlushAt
        // 两头都夹住：时钟异常时最多等一个窗口，绝不会排到「一小时后」
        val delay = (FLUSH_INTERVAL_MILLIS - elapsed).coerceIn(0L, FLUSH_INTERVAL_MILLIS)
        val scheduled = runCatching {
            flushExecutor.schedule({ flushNow(context) }, delay, TimeUnit.MILLISECONDS)
        }.getOrNull()
        if (scheduled == null) flushNow(context)
    }

    private fun flushNow(context: Context) {
        flushPending = false
        synchronized(lock) {
            val list = cache ?: return
            if (!dirty) return
            if (write(context, list)) {
                dirty = false
                lastFlushAt = SystemClock.elapsedRealtime()
            }
        }
    }

    /** 时间窗口 + 条数上限一起裁。写入和读取走同一条，页面上的条数才不会两边不一样。 */
    private fun prune(list: MutableList<EventEntry>) {
        var changed = false
        val kept = retainWithinWindow(list, System.currentTimeMillis())
        if (kept.size != list.size) {
            list.clear()
            list.addAll(kept)
            changed = true
        }
        val limited = trimToLimits(list, MAX_ENTRIES, MAX_SMS_CODES)
        if (limited.size != list.size) {
            list.clear()
            list.addAll(limited)
            changed = true
        }
        if (changed) dirty = true
    }

    private fun trim(list: MutableList<EventEntry>) = prune(list)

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
                    imageMiss = item.optBoolean("img", false),
                ),
            )
        }
        val kept = retainWithinWindow(list, System.currentTimeMillis())
        // 老条目过期、或文件里本来就有超量的记录（旧版本写的 / 从备份恢复的），读到就一起收口。
        // 只用标记 dirty，落盘交给后台线程：这里可能正跑在主线程上
        if (kept.size != list.size) dirty = true
        val result = trimToLimits(kept, MAX_ENTRIES, MAX_SMS_CODES).toMutableList()
        if (result.size != kept.size) dirty = true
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
                    if (entry.imageMiss) put("img", true)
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
    isCodeMiss() && (imageMiss || detail.startsWith(EventLogRepository.IMAGE_MISS_PREFIX))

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

/**
 * 按条数上限裁剪：先删最旧的记录，但验证码另有 [maxSmsCodes] 条的上限。
 *
 * 一次复制就可能刷出「命中 + 启动」好几条跳转记录，纯按时间裁剪会把刚收到的验证码挤掉，
 * 所以验证码即使更旧也排在非验证码之后被删；反过来，验证码本身也不能无限占位——
 * 超过 [maxSmsCodes] 条时同样从最旧的开始删，给事件记录留出名额。入参约定 index 0 是最新的。
 *
 * 不需要裁剪时原样返回（同一个实例），调用方可以据此判断有没有改动。
 */
internal fun trimToLimits(entries: List<EventEntry>, maxEntries: Int, maxSmsCodes: Int): List<EventEntry> {
    val smsCount = entries.count { it.kind == EventKind.SmsCode }
    if (entries.size <= maxEntries && smsCount <= maxSmsCodes) return entries
    val kept = entries.toMutableList()
    var smsKept = smsCount
    var index = kept.lastIndex
    while (index >= 0 && (kept.size > maxEntries || smsKept > maxSmsCodes)) {
        if (kept[index].kind == EventKind.SmsCode) {
            if (smsKept <= maxSmsCodes) {
                index--
                continue
            }
            smsKept--
        }
        kept.removeAt(index)
        index--
    }
    return kept
}
