package io.github.hypercopy.data.rules

import android.content.Context
import androidx.core.content.edit
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.AppIoScope
import kotlinx.coroutines.launch

/**
 * 首次安装时铺一份内置规则，让「装完就能用」不需要联网去规则仓库一条条点。
 *
 * 三条约定：
 *
 * 1. **只铺一次**：装完就打个标记，以后用户把规则删光了也不会再自己长回来 ——
 *    否则「我明明删了它又回来了」会被当成幽灵 bug。
 * 2. **只在规则为空时铺**：老用户升级、或者已经手动导入过规则的，一条都不动。
 * 3. **规则仓库仍然是更新源**：内置这份是「离线底子」，不是「权威版本」；
 *    云端有更新的条目由用户在云规则页自己装，不会被内置版本挤掉。
 */
object BootstrapRules {
    private const val PREFS = "hypercopy_bootstrap"
    private const val KEY_SEEDED = "bootstrap_rules_seeded"
    private const val ASSET = "bootstrap_rules.json"

    /** 在后台线程调；失败只记一行日志，绝不影响 App 启动。 */
    fun ensureSeeded(context: Context) {
        AppIoScope.launch {
            runCatching { seed(context.applicationContext) }
                .onFailure { HyperLog.d(HyperLog.TAG, "seed bootstrap rules failed", it) }
        }
    }

    private fun seed(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_SEEDED, false)) return
        val repository = RuleRepository(context)
        // 已经有规则（升级上来、或者用户先导入了备份）就不插手，只记账
        if (repository.readRules().isNotEmpty()) {
            prefs.edit { putBoolean(KEY_SEEDED, true) }
            return
        }
        val text = runCatching {
            context.assets.open(ASSET).bufferedReader().use { it.readText() }
        }.getOrNull()
        if (text.isNullOrBlank()) {
            HyperLog.d(HyperLog.TAG, "bootstrap rules asset missing")
            return
        }
        val rules = runCatching { rulesFromJson(text) }.getOrNull().orEmpty()
        if (rules.isEmpty()) {
            HyperLog.d(HyperLog.TAG, "bootstrap rules asset empty")
            return
        }
        // groupKey 一律留空：分组按包名推断，跟着用户自己的分组表走，不硬塞云端那份
        repository.persistRules(rules.map { it.copy(groupKey = null) })
        repository.autoAssignGroups { DefaultRuleGroups.inferGroupKey(it) }
        // 新铺的规则要立刻进 hook 的触发索引，否则头几分钟里 hook 还是「全量转发」
        TriggerIndexSync.sync(context)
        prefs.edit { putBoolean(KEY_SEEDED, true) }
        HyperLog.d(HyperLog.TAG, "bootstrap rules seeded: " + rules.size)
    }
}
