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

    /** 权限在运行中失效。 */
    PermissionLost,

    /**
     * 处理这条文本时抛了异常。
     *
     * 以前异常只写日志，日志级别又是关的，结果和「什么都没发生」长得一模一样。
     */
    Failed,

    /** 从短信里提取到验证码，已复制 / 已提示。 */
    SmsCode,

    /**
     * 收到一条短信本身（不管里面有没有验证码）。
     *
     * 以前短信只有「提取到码」才有痕迹，用户想回头找一条没认出码的短信只能进系统短信应用翻；
     * 现在每条短信在记录里留一条，配合 [SmsCode] 就能看出「这条短信来过、但没认出码」。
     */
    Sms,

    /**
     * 一条短信被黑名单拦下来了。
     *
     * 单独一类而不是塞进 [Sms]：被拦的短信不会再进验证码提取，用户排查「某个验证码怎么收不到」时
     * 第一眼就该看到「它被某条规则拦了」，而不是在一堆普通短信里翻。
     */
    Block,

    /**
     * 应用发出一条通知。
     *
     * 单独一类，不和短信混在一起：短信是「进了手机的消息」，通知是「某个应用想让你看一眼」，
     * 排查「我明明看到通知了，怎么没记下来」时，这两件事得分开数。
     */
    Notice;

    companion object {
        fun fromName(name: String): EventKind = EventKind.entries.firstOrNull { it.name == name } ?: NoMatch

        /**
         * 这一版已经删掉、但可能还留在记录文件里的类型。
         *
         * 1.3.0 去掉了 Shizuku 监听，`MonitorRestarted` / `MonitorStopped` 随之删除。
         * 读的时候如果只是回落到 [NoMatch]，这些「监听重启过」的记录会在记录页显示成
         * 「未命中」，还会在下一次落盘时被永久改写成 NoMatch——等于拿假记录覆盖真历史。
         * 这两类单独认出来，读到就丢掉。
         */
        fun retired(name: String): Boolean = name == "MonitorRestarted" || name == "MonitorStopped"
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
    /**
     * 来源：短信记录里是发送方（号码尾号，或解析出的机构名），其他类型留空。
     *
     * 单独一个字段而不是拼进 [detail]：记录页要按来源分组数条数，拼在文案里就只能靠字符串切分，
     * 换语言或改一下分隔符就全废。
     */
    val source: String? = null,
    /**
     * 原始正文摘要（短信正文、通知正文），最多 [BODY_LIMIT] 字。
     *
     * 记录页要在列表里直接看出这条是什么内容，再点进去太麻烦；只留摘要是因为整条正文
     * 里往往带着银行尾号、订单号这类东西，记录页不该变成第二个短信收件箱。
     */
    val body: String? = null,
    /**
     * 命中的验证码规则名（「银行」「通用（中文）」这类）。
     *
     * 单独一个字段而不是塞进 [detail]：detail 是「谁发的」，规则名是「怎么认出来的」，
     * 排查识别不准时这两件事必须分得开，拼在一起就只能靠字符串切。
     */
    val ruleName: String? = null,
    /**
     * 这条验证码来自哪个卡槽（0 起算）。
     *
     * 双卡机器上「哪张卡收的」是真实信息需求：区分工作号与私人号、排查某张卡是不是收不到。
     * null 表示不知道——单卡机、或那条入口没权限问到卡槽，这时记录里不显示卡号，不猜。
     */
    val simSlot: Int? = null,
) {
    companion object {
        /** 正文摘要留多少个字：够看清是哪条短信，又不至于把整条正文存下来。 */
        const val BODY_LIMIT = 120
    }
}

/**
 * 验证码「看得到却没提取出来」的条数。
 *
 * [total] 是所有未识别的验证码事件，[imageMiss] 是其中属于图片码的那部分——
 * 两者分开是因为处理路径完全不同：普通未识别要扩关键词，图片码要改识别。
 */
data class CodeMissSummary(val total: Int, val imageMiss: Int)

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

    /**
     * 短信记录最多这么多条。
     *
     * 短信和跳转事件不是一类东西：一天几十条很正常，100 条的总名额一天就满了。
     * 单独给一份名额，跳转事件那边照旧。
     */
    internal const val MAX_SMS_MESSAGES = 200

    /**
     * 通知记录最多这么多条。
     *
     * 通知比短信更密（群消息、下载进度、天气预警），给太少一上午就满了，
     * 给太多又会把跳转事件和验证码挤到看不见，300 条大约是一两天的量。
     */
    internal const val MAX_NOTICES = 300

    /** 记录只留 3 天：验证码几分钟就失效，跳转事件过了两天也没人再回头看。 */
    internal const val KEEP_MILLIS = 3L * 24 * 60 * 60 * 1000

    /**
     * 短信记录留 7 天。
     *
     * 验证码的寿命是分钟级，短信不是：用户回头找一条「前几天的登录提醒」很常见。
     * 两类的保留期分开，页面上按类型各说一句，别再用一个数字笼统带过。
     */
    internal const val SMS_KEEP_MILLIS = 7L * 24 * 60 * 60 * 1000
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
        source: String? = null,
        body: String? = null,
        ruleName: String? = null,
        simSlot: Int? = null,
    ) {
        val appContext = context.applicationContext
        synchronized(lock) {
            val list = load(appContext)
            list.add(
                0,
                EventEntry(
                    at = System.currentTimeMillis(),
                    kind = kind,
                    detail = detail,
                    code = code,
                    ruleId = ruleId,
                    imageMiss = imageMiss,
                    source = source,
                    body = body?.take(EventEntry.BODY_LIMIT),
                    ruleName = ruleName,
                    simSlot = simSlot,
                ),
            )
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
        val list = JsonListStore.readItems(context, FILE_NAME, TAG).mapNotNullTo(mutableListOf()) { entryOf(it) }
        val kept = retainWithinWindow(list, System.currentTimeMillis())
        // 老条目过期、或文件里本来就有超量的记录（旧版本写的 / 从备份恢复的），读到就一起收口。
        // 只用标记 dirty，落盘交给后台线程：这里可能正跑在主线程上
        if (kept.size != list.size) dirty = true
        val result = trimToLimits(kept, MAX_ENTRIES, MAX_SMS_CODES).toMutableList()
        if (result.size != kept.size) dirty = true
        cache = result
        return result
    }

    private fun write(context: Context, list: List<EventEntry>): Boolean =
        JsonListStore.write(context, FILE_NAME, toArray(list), TAG)

    /**
     * 整份记录导出，给整包备份用。
     *
     * 记录是用户唯一能看到的历史（验证码、短信、通知、拦截都在这一份里），
     * 只备份配置不备份记录，换机之后「记录」和「统计」两页就是空的。
     */
    fun exportJson(context: Context): JSONArray = toArray(read(context))

    /**
     * 用备份里的记录覆盖本地，返回写进去的条数。
     *
     * 不和 [load] 一样按保留期再滤一遍：备份是那一刻的快照，跨时区换机时
     * 本地时钟可能还没校准，先滤就把刚备份下来的记录全判成过期了。只按上限裁。
     */
    @Synchronized
    fun restore(context: Context, array: JSONArray): Int {
        val appContext = context.applicationContext
        val entries = buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                entryOf(item)?.let { add(it) }
            }
        }
        val trimmed = trimToLimits(entries, MAX_ENTRIES, MAX_SMS_CODES)
        val written = JsonListStore.write(appContext, FILE_NAME, toArray(trimmed), TAG)
        if (written) {
            synchronized(lock) {
                cache = trimmed.toMutableList()
                dirty = false
            }
        }
        return if (written) trimmed.size else 0
    }

    private fun toArray(list: List<EventEntry>): JSONArray {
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
                    entry.source?.let { put("src", it) }
                    entry.body?.let { put("txt", it) }
                    entry.ruleName?.let { put("ruleName", it) }
                    entry.simSlot?.let { put("slot", it) }
                },
            )
        }
        return array
    }

    private fun entryOf(item: JSONObject): EventEntry? {
        val kindName = item.optString("kind")
        // 这一版已经删掉的事件类型（旧的监听重启/停止）：丢掉，不做降级映射
        if (EventKind.retired(kindName)) return null
        return EventEntry(
            at = item.optLong("at", 0L),
            kind = EventKind.fromName(kindName),
            detail = item.optString("detail"),
            code = item.optString("code").takeIf { it.isNotEmpty() },
            ruleId = item.optString("rule").takeIf { it.isNotEmpty() },
            imageMiss = item.optBoolean("img", false),
            source = item.optString("src").takeIf { it.isNotEmpty() },
            body = item.optString("txt").takeIf { it.isNotEmpty() },
            ruleName = item.optString("ruleName").takeIf { it.isNotEmpty() },
            // 老记录没这个字段：optInt 的缺省 -1 正好当成「不知道」，不用给它写迁移
            simSlot = item.optInt("slot", -1).takeIf { it >= 0 },
        )
    }
}

/**
 * 一条记录该留多久。
 *
 * 验证码和跳转事件都是 3 天（码几分钟就失效，跳转事件过了两天也没人回头看），
 * 短信留 7 天（用户回头找一条登录提醒很常见）。两类分开算，不再拿一个数字笼统套所有记录。
 */
internal fun retentionMillisOf(kind: EventKind): Long =
    if (kind == EventKind.Sms) EventLogRepository.SMS_KEEP_MILLIS else EventLogRepository.KEEP_MILLIS

/**
 * 只留下各自保留期内的记录。
 *
 * 单独拎出来是为了能直接单测：这一层不碰文件也不碰 Context。时间戳在未来的（改过系统时间）
 * 一并保留，用户刚记的一条不该因为时钟不准被吞掉。
 */
internal fun retainWithinWindow(entries: List<EventEntry>, now: Long): List<EventEntry> =
    entries.filter { it.at >= now - retentionMillisOf(it.kind) }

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
 * 记录分成三组各自计名额：跳转事件、验证码、短信。
 *
 * 以前只有「验证码 vs 其余」两档，短信进来以后必须再分一层：一天几十条短信会按 100 条的总名额
 * 把跳转事件挤干净，而跳转事件恰恰是排查「为什么没跳」时唯一能看的东西。
 */
private enum class LimitGroup { Jump, SmsCode, Sms, Notice }

private fun limitGroupOf(kind: EventKind): LimitGroup = when (kind) {
    EventKind.SmsCode -> LimitGroup.SmsCode
    EventKind.Sms -> LimitGroup.Sms
    EventKind.Notice -> LimitGroup.Notice
    else -> LimitGroup.Jump
}

/**
 * 记录页顶部那几行统计。
 *
 * 全是纯计数，放在这里而不是页面里：页面每次重组都要算一遍，算错了也看不出来；
 * 单独拎出来就能对「今天」的边界直接写单测。
 */
data class RecordStats(
    /** 今天识别出的验证码条数（带码的那种）。 */
    val codesToday: Int = 0,
    /** 今天没认出来的验证码条数。 */
    val codeMissesToday: Int = 0,
    /** 今天收到的短信条数。 */
    val smsToday: Int = 0,
    /** 7 天内收到的短信条数。 */
    val sms7d: Int = 0,
    /** 今天记录到的通知条数。 */
    val noticeToday: Int = 0,
)

/** 当天零点的墙上时间戳，按本地时区算（用户看到的「今天」就是手机的今天）。 */
internal fun startOfDay(at: Long): Long {
    val calendar = java.util.Calendar.getInstance()
    calendar.timeInMillis = at
    calendar.set(java.util.Calendar.HOUR_OF_DAY, 0)
    calendar.set(java.util.Calendar.MINUTE, 0)
    calendar.set(java.util.Calendar.SECOND, 0)
    calendar.set(java.util.Calendar.MILLISECOND, 0)
    return calendar.timeInMillis
}

/** 数记录页顶部的几个数。纯函数，不碰文件，方便直接单测。 */
internal fun summarizeRecords(entries: List<EventEntry>, now: Long): RecordStats {
    val dayStart = startOfDay(now)
    val weekStart = now - EventLogRepository.SMS_KEEP_MILLIS
    var codes = 0
    var misses = 0
    var smsToday = 0
    var sms7d = 0
    var noticeToday = 0
    entries.forEach { entry ->
        when (entry.kind) {
            EventKind.SmsCode -> {
                if (entry.at < dayStart) return@forEach
                if (entry.code.isNullOrBlank()) misses++ else codes++
            }
            EventKind.Sms -> {
                if (entry.at < weekStart) return@forEach
                sms7d++
                if (entry.at >= dayStart) smsToday++
            }
            EventKind.Notice -> if (entry.at >= dayStart) noticeToday++
            else -> Unit
        }
    }
    return RecordStats(
        codesToday = codes,
        codeMissesToday = misses,
        smsToday = smsToday,
        sms7d = sms7d,
        noticeToday = noticeToday,
    )
}

/**
 * 按条数上限裁剪：每组各自封顶，超了就删这一组里最旧的，别的组一条不动。
 *
 * 一次复制就可能刷出「命中 + 启动」好几条跳转记录，纯按时间裁剪会把刚收到的验证码挤掉；
 * 反过来，验证码/短信也不能无限占位，超了就从自己组里最旧的开始删，给别的组留出名额。
 * 入参约定 index 0 是最新的。不需要裁剪时原样返回（同一个实例），调用方据此判断有没有改动。
 */
internal fun trimToLimits(entries: List<EventEntry>, maxEntries: Int, maxSmsCodes: Int): List<EventEntry> {
    fun limitOf(group: LimitGroup): Int = when (group) {
        LimitGroup.Jump -> maxEntries
        LimitGroup.SmsCode -> maxSmsCodes
        LimitGroup.Sms -> EventLogRepository.MAX_SMS_MESSAGES
        LimitGroup.Notice -> EventLogRepository.MAX_NOTICES
    }

    val counts = HashMap<LimitGroup, Int>()
    entries.forEach { counts[limitGroupOf(it.kind)] = (counts[limitGroupOf(it.kind)] ?: 0) + 1 }
    fun overflowed(): LimitGroup? = LimitGroup.entries.firstOrNull { (counts[it] ?: 0) > limitOf(it) }

    var group: LimitGroup? = overflowed() ?: return entries
    val kept = entries.toMutableList()
    while (true) {
        val over = group ?: break
        val index = kept.indexOfLast { limitGroupOf(it.kind) == over }
        if (index < 0) break
        kept.removeAt(index)
        counts[over] = (counts[over] ?: 1) - 1
        group = overflowed()
    }
    return kept
}
