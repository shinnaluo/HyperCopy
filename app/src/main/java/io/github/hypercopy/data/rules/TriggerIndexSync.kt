package io.github.hypercopy.data.rules

import android.content.Context
import android.content.Intent
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog

/**
 * 把「当前启用规则的触发正则」同步到 system_server 里的 hook。
 *
 * hook 收到后先在系统进程里粗筛一遍：不命中就直接丢，不再向 App 发广播。
 * 这样绝大多数无关复制不会唤醒 App 进程，也就不需要任何常驻保活。
 * 同步失败或从未同步时，hook 保持「全部转发」的旧行为，不会漏跳。
 */
object TriggerIndexSync {
    private const val TAG = "HyperCopy"

    fun sync(context: Context) {
        val appContext = context.applicationContext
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
                    patterns.addAll(triggers)
                }
            }
            val intent = Intent(Config.ACTION_SYNC_TRIGGERS)
                .putStringArrayListExtra(Config.EXTRA_TRIGGER_PATTERNS, patterns)
                .putExtra(Config.EXTRA_TRIGGER_MATCH_ALL, matchAll)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            appContext.sendBroadcast(intent, Config.PERMISSION_SYNC_TRIGGERS)
            HyperLog.d(TAG, "sync trigger index: patterns=${patterns.size}, matchAll=$matchAll")
        }.onFailure { throwable ->
            HyperLog.d(TAG, "sync trigger index failed", throwable)
        }
    }
}