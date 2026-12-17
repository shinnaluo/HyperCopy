package io.github.hypercopy.data.rules

import android.content.Context
import io.github.hypercopy.App
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.settings.SettingsRepository
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * 把「点击拦截」要用的那套东西同步给宿主进程里的 hook。
 *
 * 剪贴板那条链路靠广播同步（system_server 里注册了 receiver），而点击拦截跑在
 * 各个来源应用自己的进程里，收不到我们发给系统进程的私有广播；这里改走
 * libxposed 的 remote prefs：App 进程写、任意被 hook 的进程读，同一份数据。
 *
 * 带过去的是预计算过的精简表，不是原始规则：宿主进程里没有我们的 PackageManager
 * 可见性，查不到别家应用名、也不该在那儿重跑一遍规则引擎。所以这里把
 * 「触发正则 → 目标应用（含显示名与直达组件）」先拍平成 JSON：
 *
 * ```json
 * {"rules":[{"n":"淘宝短链","rx":["^https?://m\\.tb\\.cn/"],
 *            "apps":[{"p":"com.taobao.taobao","n":"淘宝","c":"包/类"}]}]}
 * ```
 *
 * 只带链接类规则：点开的那一下只有一个 URL，「识别一段分享文案」是复制链路的活。
 */
object TapConfigSync {

    private const val TAG = "HyperCopy"
    private const val DEBOUNCE_MILLIS = 250L
    private const val SCHEMA_VERSION = 1

    private val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "HyperCopyTapSync")
    }

    @Volatile
    private var pending = false

    /** 规则落盘后顺手调：250ms 内多次改动只推一次。 */
    fun sync(context: Context) {
        val appContext = context.applicationContext
        if (pending) return
        pending = true
        runCatching {
            scheduler.schedule({ flush(appContext) }, DEBOUNCE_MILLIS, TimeUnit.MILLISECONDS)
        }.onFailure {
            pending = false
            flush(appContext)
        }
    }

    /**
     * 设置页刚改完开关就立刻推：用户下一步很可能就去点链接，不能等去抖。
     *
     * 但还是丢给后台线程：`flush` 要读一遍规则文件，调用点是设置页的点击回调，
     * 在主线程读盘会把开关的反应时间拖出可见的卡顿。
     */
    fun syncNow(context: Context) {
        val appContext = context.applicationContext
        runCatching { scheduler.execute { flush(appContext) } }.onFailure { flush(appContext) }
    }

    /** 一条规则拍平后的一行：正则列表 + 目标应用。 */
    data class TapRuleEntry(val name: String, val patterns: List<String>, val apps: List<TapApp>)

    data class TapApp(val packageName: String, val label: String, val component: String)

    /**
     * 拍平：只留启用中的链接类规则，且必须既有触发正则又有目标包名——
     * 缺一个的话 hook 就算命中也拿不出候选，留着只是白占内存。
     */
    fun tapRuleEntries(
        rules: List<RuleConfig>,
        labelOf: (String) -> String?,
    ): List<TapRuleEntry> = rules.mapNotNull { rule ->
        if (!rule.enabled || rule.category != RuleCategory.Link) return@mapNotNull null
        val patterns = rule.triggerPatterns().filter { it.isNotBlank() }
        val pkg = rule.target.packageName.trim()
        if (patterns.isEmpty() || pkg.isEmpty()) return@mapNotNull null
        TapRuleEntry(
            name = rule.name,
            patterns = patterns,
            apps = listOf(
                TapApp(
                    packageName = pkg,
                    label = labelOf(pkg)?.takeIf { it.isNotBlank() } ?: pkg,
                    component = rule.target.component,
                ),
            ),
        )
    }

    /** 序列化成 hook 侧直接吃的 JSON。 */
    fun buildPayload(entries: List<TapRuleEntry>): String {
        val arr = JSONArray()
        entries.forEach { entry ->
            val apps = JSONArray()
            entry.apps.forEach { app ->
                val json = JSONObject().put("p", app.packageName).put("n", app.label)
                if (app.component.isNotBlank()) json.put("c", app.component)
                apps.put(json)
            }
            arr.put(JSONObject().put("n", entry.name).put("rx", JSONArray(entry.patterns)).put("apps", apps))
        }
        return JSONObject().put("v", SCHEMA_VERSION).put("rules", arr).toString()
    }

    private fun flush(appContext: Context) {
        try {
            runCatching {
                val service = App.xposedService ?: return
                val enabled = SettingsRepository(appContext).readTapMenu()
                val rules = RuleRepository(appContext).readRules()
                val labels = HashMap<String, String?>()
                val entries = tapRuleEntries(rules) { pkg -> labels.getOrPut(pkg) { appLabel(appContext, pkg) } }
                val json = buildPayload(entries)
                val prefs = service.getRemotePreferences(Config.PREFS_NAME)
                // 内容没变就不写：remote prefs 每次读写都是一次跨进程调用
                if (prefs.getBoolean(Config.KEY_TAP_MENU, false) == enabled &&
                    prefs.getString(Config.KEY_TAP_RULES, null) == json
                ) {
                    return
                }
                prefs.edit()
                    .putBoolean(Config.KEY_TAP_MENU, enabled)
                    .putString(Config.KEY_TAP_RULES, json)
                    .commit()
                HyperLog.d(TAG, "tap menu config synced: enabled=$enabled, rules=${rules.size}")
            }.onFailure { HyperLog.d(TAG, "sync tap menu config failed", it) }
        } finally {
            pending = false
        }
    }

    private fun appLabel(context: Context, pkg: String): String? = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()
}