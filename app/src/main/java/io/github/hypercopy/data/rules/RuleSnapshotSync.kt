package io.github.hypercopy.data.rules

import android.content.Context
import io.github.hypercopy.App
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.AppIoScope
import kotlinx.coroutines.launch

/**
 * 把启用规则整份推到 hook 侧共享的 prefs，供「原生复制直达」进程自己判。
 *
 * 为什么不是让 App 算完再把结果递过去：系统气泡是复制后几百毫秒就冒出来的，
 * 那时 App 可能还没被拉起来；反过来，气泡只活几秒，也等不起一次冷启动。
 * 唯一稳的做法是让那个进程拿着同一份规则、调同一个 [resolveRuleCandidates]。
 *
 * 推的是「启用规则」而不是全部：禁用规则在匹配里本来就会被跳过，白占几十 KB。
 * 内容没变就不重复写——这条路径会跟着每次规则落盘走，包括拖拽排序那种连续写入。
 */
object RuleSnapshotSync {

    @Volatile
    private var pending = false

    fun sync(context: Context) {
        val appContext = context.applicationContext
        if (pending) return
        pending = true
        AppIoScope.launch {
            try {
                flush(appContext)
            } finally {
                pending = false
            }
        }
    }

    private fun flush(appContext: Context) {
        runCatching {
            // 没连上 LSPosed 就没处写：hook 侧读不到快照时会退回「不改写」，不报错也不丢功能
            val service = App.xposedService ?: return@runCatching
            val rules = RuleRepository(appContext).readRules().filter { it.enabled }
            val json = rulesToJson(rules)
            val prefs = service.getRemotePreferences(Config.PREFS_NAME)
            if (prefs.getString(Config.KEY_RULES_SNAPSHOT, null) == json) return@runCatching
            val committed = prefs.edit()
                .putString(Config.KEY_RULES_SNAPSHOT, json)
                .putLong(Config.KEY_RULES_SNAPSHOT_AT, System.currentTimeMillis())
                .commit()
            HyperLog.d(
                HyperLog.TAG,
                "sync rules snapshot: count=${rules.size}, bytes=${json.length}, committed=$committed",
            )
        }.onFailure { throwable ->
            HyperLog.d(HyperLog.TAG, "sync rules snapshot failed", throwable)
        }
    }
}
