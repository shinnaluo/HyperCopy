package io.github.hypercopy.data.rules

import android.content.Context
import androidx.core.content.edit
import io.github.hypercopy.Config
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * 每条规则被命中过多少次。
 *
 * 只用来做「同层候选按使用频率排序」，不参与匹配判定：命中次数读不到、写失败都只是回到原来的顺序。
 * 计数存在 SharedPreferences 的一个 JSON 串里，内存里留一份，复制热路径上不碰磁盘。
 *
 * 落盘是合并的：每命中一次只加内存计数并登记一个 15 秒后的写盘任务，
 * 连续复制只会产生一次 prefs 写入，不再「命中一次就整表序列化写一遍」。
 */
object RuleUsageStore {
    private const val KEY_USAGE = "rule_usage_counts"

    /** 计数只影响排序顺序，晚点落盘没有副作用，顺便把多次写入压成一次。 */
    private const val PERSIST_DELAY_MILLIS = 15_000L

    @Volatile
    private var cache: MutableMap<String, Int>? = null

    /** 计数版本号：每命中一次自增，排序缓存靠它判断要不要重排。 */
    @Volatile
    private var version = 0L

    @Volatile
    private var pendingPersist: ScheduledFuture<*>? = null

    /**
     * 串行化「快照 + 写盘」。
     *
     * 清零/删规则清理与那个 15 秒的延迟落盘任务会撞在一起：落盘任务先在锁内取快照、
     * 再去写盘，中间清零跑完了，写进去的还是清零前的旧快照——用户点了「重置使用频率」，
     * 过一会儿计数又回来了。把取快照和写盘放进同一把锁，两个操作只能一前一后。
     */
    private val writeLock = Any()

    private val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "HyperCopyRuleUsage").also { it.isDaemon = true }
    }

    fun counts(context: Context): Map<String, Int> = load(context)

    fun version(): Long = version

    fun record(context: Context, ruleId: String) {
        if (ruleId.isBlank()) return
        val map = load(context)
        synchronized(map) { map[ruleId] = (map[ruleId] ?: 0) + 1 }
        version++
        schedulePersist(context.applicationContext)
    }

    /**
     * 清零全部计数。
     *
     * 计数只增不减，用上一段时间后「同层按使用频率排序」就被几条老规则长期占住，
     * 新加的规则永远排在后面。给一个重来的入口，比让这列变成历史包袱好。
     */
    fun reset(context: Context) {
        val map = load(context)
        pendingPersist?.cancel(false)
        pendingPersist = null
        synchronized(writeLock) {
            synchronized(map) { map.clear() }
            version++
            writeLocked(context, map)
        }
    }

    /**
     * 只保留还存在的规则 id。
     *
     * 计数表按 id 累加，规则删掉之后那个 id 不会自己从表里消失：
     * 攒上几轮「清空后重导」，诊断页的「历史命中」就会包含一堆不存在的规则。
     */
    fun retainOnly(context: Context, keepIds: Set<String>) {
        val map = load(context)
        pendingPersist?.cancel(false)
        pendingPersist = null
        synchronized(writeLock) {
            val removed = synchronized(map) {
                // 剪枝口径只写一份：[pruneUsageCounts] 是纯函数、有单测钉着，这里直接用它。
                // 以前这段领着自己的 while 循环，单测守的却是另一个函数——测试全绿也证明不了一行线上代码。
                val kept = pruneUsageCounts(map, keepIds)
                if (kept.size == map.size) return
                val count = map.size - kept.size
                map.clear()
                map.putAll(kept)
                count
            }
            if (removed == 0) return
            version++
            writeLocked(context, map)
        }
    }

    /**
     * 读计数表，进程内只解析一次。
     *
     * 加同步的原因：第一次调用可能同时来自复制链路和界面，两边各建一份 map 再各自赋值，
     * 后写的会把先写的整张表顶掉——已经累计的命中数就这么没了，而「按使用频率排序」
     * 会一直建立在残缺的计数上。
     */
    @Synchronized
    private fun load(context: Context): MutableMap<String, Int> {
        cache?.let { return it }
        val map = mutableMapOf<String, Int>()
        runCatching {
            val raw = preferences(context).getString(KEY_USAGE, null) ?: return@runCatching
            val json = JSONObject(raw)
            json.keys().forEach { key ->
                val value = json.optInt(key, 0)
                if (value > 0) map[key] = value
            }
        }
        cache = map
        return map
    }

    /**
     * 只登记一个延迟写盘任务：一批连续命中在最后一次之后 15 秒写一次 prefs。
     * 定时器不可用（极端情况）就同步写一次，别把计数彻底丢了。
     */
    private fun schedulePersist(context: Context) {
        if (pendingPersist != null) return
        val scheduled = runCatching {
            scheduler.schedule({ flush(context) }, PERSIST_DELAY_MILLIS, TimeUnit.MILLISECONDS)
        }.getOrNull()
        if (scheduled == null) {
            flush(context)
            return
        }
        pendingPersist = scheduled
    }

    private fun flush(context: Context) {
        pendingPersist = null
        synchronized(writeLock) {
            val map = cache ?: return
            writeLocked(context, map)
        }
    }

    /** 取快照并写盘。调用方必须已经持有 [writeLock]。 */
    private fun writeLocked(context: Context, map: MutableMap<String, Int>) {
        val snapshot = JSONObject()
        synchronized(map) { map.forEach { (key, value) -> snapshot.put(key, value) } }
        val payload = snapshot.toString()
        runCatching { preferences(context).edit(commit = false) { putString(KEY_USAGE, payload) } }
    }

    private fun preferences(context: Context) =
        context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
}

/**
 * 删规则之后该留下哪些计数：只留还在的规则 id。
 *
 * 抽成纯函数是为了把口径钉住——计数表按 id 累加，规则删掉后那个 id 不会自己消失，
 * 攒上几轮「清空后重导」，诊断页的「历史命中」就会混进一批不存在的规则。
 */
internal fun pruneUsageCounts(counts: Map<String, Int>, keepIds: Set<String>): Map<String, Int> =
    counts.filterKeys { it in keepIds }
