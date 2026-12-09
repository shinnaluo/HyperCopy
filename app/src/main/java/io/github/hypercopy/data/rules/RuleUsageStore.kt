package io.github.hypercopy.data.rules

import android.content.Context
import androidx.core.content.edit
import io.github.hypercopy.Config
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * 每条规则被命中过多少次。
 *
 * 只用来做「同层候选按使用频率排序」，不参与匹配判定：命中次数读不到、写失败都只是回到原来的顺序。
 * 计数存在 SharedPreferences 的一个 JSON 串里，内存里留一份，复制热路径上不碰磁盘。
 */
object RuleUsageStore {
    private const val KEY_USAGE = "rule_usage_counts"

    @Volatile
    private var cache: MutableMap<String, Int>? = null

    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "HyperCopyRuleUsage")
    }

    fun counts(context: Context): Map<String, Int> = load(context)

    fun record(context: Context, ruleId: String) {
        if (ruleId.isBlank()) return
        val map = load(context)
        map[ruleId] = (map[ruleId] ?: 0) + 1
        schedulePersist(context.applicationContext, map)
    }

    /** 规则被删掉后清掉对应计数，免得 JSON 里越积越多。 */
    fun prune(context: Context, aliveIds: Set<String>) {
        val map = load(context)
        if (map.keys.all { it in aliveIds }) return
        map.keys.retainAll(aliveIds)
        schedulePersist(context.applicationContext, map)
    }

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

    private fun schedulePersist(context: Context, map: MutableMap<String, Int>) {
        val snapshot = JSONObject()
        map.forEach { (key, value) -> snapshot.put(key, value) }
        val payload = snapshot.toString()
        executor.execute {
            runCatching { preferences(context).edit(commit = false) { putString(KEY_USAGE, payload) } }
        }
    }

    private fun preferences(context: Context) =
        context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
}