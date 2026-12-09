package io.github.hypercopy.data.rules

import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 把「当前启用规则的触发正则」同步到 system_server 里的 hook。
 *
 * hook 收到后先在系统进程里粗筛一遍：不命中就直接丢，不再向 App 发广播。
 * 这样绝大多数无关复制不会唤醒 App 进程，也就不需要任何常驻保活。
 * 同步失败或从未同步时，hook 保持「全部转发」的旧行为，不会漏跳。
 *
 * 调用侧（每次规则落盘）可能连续触发很多次（拖拽排序、批量开关），
 * 这里合并成一趟：250ms 内只投递一次广播，队列里的后续改动跟着这一次一起生效。
 *
 * 进程被剪贴板广播拉起时也会同步一次（system_server 重启后 hook 内存为空，靠它补回索引）。
 * 为了省掉这次几乎没有意义的重复投递，带上指纹：内容一模一样且 5 分钟内同步过就跳过；
 * 超过窗口再发一次，避免 hook 侧真的丢了索引后一直退化成全量转发。
 */
object TriggerIndexSync {
    private const val TAG = "HyperCopy"
    private const val DEBOUNCE_MILLIS = 250L

    private const val KEY_TRIGGER_FINGERPRINT = "trigger_index_fingerprint"
    private const val KEY_TRIGGER_SYNCED_AT = "trigger_index_synced_at"

    /** 重复同步的跳过窗口：够覆盖「连续复制几次」的冷启动，又短到不会挡住 hook 恢复正常。 */
    private const val SKIP_WINDOW_MILLIS = 5 * 60_000L

    private val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "HyperCopyTriggerSync")
    }

    @Volatile
    private var pending = false

    fun sync(context: Context) {
        val appContext = context.applicationContext
        if (pending) return
        pending = true
        runCatching {
            scheduler.schedule({ flush(appContext) }, DEBOUNCE_MILLIS, TimeUnit.MILLISECONDS)
        }.onFailure {
            // 线程池不可用（极端情况）就退化成同步发一次，别把索引漏掉
            pending = false
            flush(appContext)
        }
    }

    private fun flush(appContext: Context) {
        try {
            doSync(appContext)
        } finally {
            pending = false
        }
    }

    private fun doSync(appContext: Context) {
        runCatching {
            val rules = RuleRepository(appContext).readRules().filter { it.enabled }
            val patterns = ArrayList<String>()
            var matchAll = rules.isEmpty()
            for (rule in rules) {
                val triggers = (if (rule.triggerRegexes.isNotEmpty()) rule.triggerRegexes else listOf(rule.matchRegex))
                    .filter { it.isNotBlank() }
                if (triggers.isEmpty()) {
                    // 没有触发条件的规则永远命中，粗筛必须放行全部
                    matchAll = true
                } else {
                    triggers.forEach { patterns.add(trimTriggerWildcards(it)) }
                }
            }
            // 去重：多条规则常共用同一个域名，重复下发只会让 system_server 多编译几遍
            val uniquePatterns = ArrayList(LinkedHashSet(patterns))
            val fingerprint = fingerprintOf(uniquePatterns, matchAll)
            val prefs = appContext.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val lastSyncedAt = prefs.getLong(KEY_TRIGGER_SYNCED_AT, 0L)
            if (fingerprint == prefs.getInt(KEY_TRIGGER_FINGERPRINT, Int.MIN_VALUE) &&
                now - lastSyncedAt < SKIP_WINDOW_MILLIS
            ) {
                HyperLog.d(TAG, "trigger index unchanged, skip sync")
                return@runCatching
            }
            val intent = Intent(Config.ACTION_SYNC_TRIGGERS)
                .putStringArrayListExtra(Config.EXTRA_TRIGGER_PATTERNS, uniquePatterns)
                .putExtra(Config.EXTRA_TRIGGER_MATCH_ALL, matchAll)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            appContext.sendBroadcast(intent, Config.PERMISSION_SYNC_TRIGGERS)
            prefs.edit(commit = false) {
                putInt(KEY_TRIGGER_FINGERPRINT, fingerprint)
                putLong(KEY_TRIGGER_SYNCED_AT, now)
            }
            HyperLog.d(TAG, "sync trigger index: patterns=${uniquePatterns.size}, matchAll=$matchAll")
        }.onFailure { throwable ->
            HyperLog.d(TAG, "sync trigger index failed", throwable)
        }
    }

    /** 与顺序有关的轻量指纹：同样的正则列表 + matchAll 一定算出同样的值。 */
    private fun fingerprintOf(patterns: List<String>, matchAll: Boolean): Int {
        var hash = 17
        patterns.forEach { pattern -> hash = hash * 31 + pattern.hashCode() }
        return hash * 31 + if (matchAll) 1 else 0
    }

    /** 与引擎侧一致：去掉等价的首尾 .*，系统进程里的合并正则体积能小一截。 */
    private fun trimTriggerWildcards(pattern: String): String {
        if (pattern.isEmpty() || pattern.contains('^') || pattern.contains('$')) return pattern
        var trimmed = pattern
        if (trimmed.startsWith(".*")) trimmed = trimmed.substring(2)
        if (trimmed.endsWith(".*")) trimmed = trimmed.dropLast(2)
        return trimmed.ifEmpty { pattern }
    }
}