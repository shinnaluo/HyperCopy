package io.github.hypercopy.clipboard.handling

import android.content.Context
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.clipboard.jump.PendingJump
import io.github.hypercopy.clipboard.jump.PendingJumpCoordinator
import io.github.hypercopy.data.rules.RuleActionMode
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleUsageStore
import io.github.hypercopy.data.rules.orderRulesByUsage
import io.github.hypercopy.data.rules.stripTrackingParams
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.rules.directIntent
import io.github.hypercopy.data.rules.parseIntent
import io.github.hypercopy.data.rules.resolveInputUrl
import io.github.hypercopy.data.rules.resolveRule
import kotlin.concurrent.thread

object ClipboardTextHandler {
    private const val TAG = "HyperCopy"
    private const val DUPLICATE_WINDOW_MILLIS = 1_500L

    /** 设置变化不频繁，但复制可能很密集；1 秒内的快照直接复用，省掉几次 prefs 读取。 */
    private const val SETTINGS_TTL_MILLIS = 1_000L

    private var lastText: String = ""
    private var lastHandledAt: Long = 0L

    private var cachedSettings: SettingsRepository.ClipboardSettings? = null
    private var cachedSettingsAt = 0L

    @Volatile
    private var rulesRepository: RuleRepository? = null

    /**
     * 按使用次数排好序的规则列表缓存。
     *
     * 排序会生成一个新的 List 实例，而 RuleEngine 的正则编译缓存是按列表实例命中的：
     * 不缓存这个结果，每复制一次就要把全部规则的正则重编译一遍。
     * 只有规则文件变了（列表实例换新）或命中计数变了才重排。
     */
    private var orderedRulesSource: List<RuleConfig>? = null
    private var orderedRules: List<RuleConfig> = emptyList()
    private var orderedUsageVersion = -1L

    private fun settingsFor(context: Context): SettingsRepository.ClipboardSettings {
        val now = System.currentTimeMillis()
        cachedSettings?.let { snapshot ->
            if (now - cachedSettingsAt < SETTINGS_TTL_MILLIS) return snapshot
        }
        val snapshot = SettingsRepository(context).readClipboardSettings()
        cachedSettings = snapshot
        cachedSettingsAt = now
        return snapshot
    }

    private fun rulesFor(context: Context, settings: SettingsRepository.ClipboardSettings): List<RuleConfig> {
        val rawRules = (rulesRepository ?: RuleRepository(context).also { rulesRepository = it }).readRules()
        if (!settings.usageOrdering) return rawRules
        val usageVersion = RuleUsageStore.version()
        if (rawRules === orderedRulesSource && usageVersion == orderedUsageVersion) return orderedRules
        val ordered = orderRulesByUsage(rawRules, RuleUsageStore.counts(context))
        orderedRulesSource = rawRules
        orderedRules = ordered
        orderedUsageVersion = usageVersion
        return ordered
    }

    fun handle(context: Context, text: String, source: String) {
        val input = text.trim()
        if (input.isEmpty() || input.length > Config.CLIPBOARD_TEXT_MAX_LENGTH) return

        val now = System.currentTimeMillis()
        if (input == lastText && now - lastHandledAt < DUPLICATE_WINDOW_MILLIS) return
        lastText = input
        lastHandledAt = now

        val appContext = context.applicationContext
        val settings = settingsFor(appContext)
        if (shouldSkipByAppList(source, settings.appListWorkMode, settings.appListPackages)) return

        if (settings.systemLinkHandling) {
            val systemJump = SystemLinkHandler.createJump(appContext, input)
            if (systemJump != null && !shouldIgnoreJump(source, systemJump.packageName, settings.ignoreJumpApp)) {
                submitJump(appContext, systemJump, settings.systemLinkClearClipboardAfterJump)
                return
            }
        }

        val rules = rulesFor(appContext, settings)
        val resolved = resolveRule(input, rules, appContext.packageManager) ?: return
        val rule = resolved.rule
        RuleUsageStore.record(appContext, rule.id)
        when (rule.actionMode) {
            RuleActionMode.ParseAndOpen -> {
                val match = resolved.match ?: return
                val intent = if (settings.stripTrackingParams) match.intent.stripTrackingParamsOrSelf() else match.intent
                val targetPackageName = jumpPackageName(appContext, rule.target.packageName, intent)
                if (shouldIgnoreJump(source, targetPackageName, settings.ignoreJumpApp)) {
                    HyperLog.d(TAG, "ignore jump in target app before notification: source=$source target=$targetPackageName")
                    return
                }
                submitJump(
                    appContext,
                    PendingJump.IntentJump(
                        title = rule.name,
                        intent = intent,
                        packageName = targetPackageName,
                    ),
                    rule.clearClipboardAfterJump,
                )
            }
            RuleActionMode.DirectOpen -> {
                val directIntent = rule.directIntent(input, appContext.packageManager)
                val intent = if (settings.stripTrackingParams) directIntent.stripTrackingParamsOrSelf() else directIntent
                val targetPackageName = jumpPackageName(appContext, rule.target.packageName, intent)
                if (shouldIgnoreJump(source, targetPackageName, settings.ignoreJumpApp)) {
                    HyperLog.d(TAG, "ignore jump in target app before notification: source=$source target=$targetPackageName")
                    return
                }
                submitJump(
                    appContext,
                    PendingJump.IntentJump(
                        title = rule.name,
                        intent = intent,
                        packageName = targetPackageName,
                    ),
                    rule.clearClipboardAfterJump,
                )
            }
            RuleActionMode.WebViewResolveAndOpen -> {
                if (shouldIgnoreJump(source, rule.target.packageName, settings.ignoreJumpApp)) return
                startWebViewResolve(appContext, rule, input, settings.stripTrackingParams)
            }
        }
    }

    private fun startWebViewResolve(
        context: Context,
        rule: RuleConfig,
        input: String,
        stripTracking: Boolean,
    ) {
        val rawUrl = rule.resolveInputUrl(input)
        val resolveUrl = if (stripTracking) stripTrackingParams(rawUrl) else rawUrl
        if (rule.parseAfterRedirect) {
            thread(name = "HyperCopyRedirectResolve") {
                val redirectedUrl = OneRedirectResolver.resolve(resolveUrl)
                HyperLog.d(TAG, "redirect parse url: $redirectedUrl")
                val intent = rule.parseIntent(
                    redirectedUrl,
                    requireMatch = false,
                    extraParameters = mapOf("input" to input, "redirectUrl" to redirectedUrl),
                ) ?: run {
                    HyperLog.d(TAG, "redirect parse no parameters: $redirectedUrl")
                    return@thread
                }
                val targetPackageName = jumpPackageName(context, rule.target.packageName, intent)
                submitJump(
                    context,
                    PendingJump.IntentJump(
                        title = rule.name,
                        intent = intent,
                        packageName = targetPackageName,
                    ),
                    rule.clearClipboardAfterJump,
                )
            }
            return
        }
        submitJump(
            context,
            PendingJump.WebViewJump(
                title = rule.name,
                url = resolveUrl,
                packageName = rule.target.packageName,
            ),
            rule.clearClipboardAfterJump,
        )
    }

    private fun submitJump(context: Context, jump: PendingJump, clearClipboardAfterJump: Boolean) {
        HyperLog.d(TAG, "submit jump notification: target=${jump.packageName}")
        PendingJumpCoordinator.submit(context, jump, clearClipboardAfterJump)
    }

    private fun shouldIgnoreJump(source: String, targetPackageName: String, ignoreJumpApp: Boolean): Boolean {
        return ignoreJumpApp && source.isNotBlank() && source == targetPackageName
    }

    private fun jumpPackageName(context: Context, configPackageName: String, intent: android.content.Intent): String {
        if (configPackageName.isNotBlank()) return configPackageName
        return intent.`package` ?: intent.component?.packageName ?: intent.resolveActivity(context.packageManager)?.packageName.orEmpty()
    }

    private fun shouldSkipByAppList(source: String, workMode: String, packages: Set<String>): Boolean {
        if (source.isBlank()) return false
        return when (workMode) {
            Config.APP_LIST_WORK_MODE_BLACKLIST -> source in packages
            Config.APP_LIST_WORK_MODE_WHITELIST -> source !in packages
            else -> false
        }
    }

    /**
     * 打开前把 URL 里的跟踪参数摘掉。没变化就返回原 Intent，避免每次复制都多建一个对象。
     */
    private fun android.content.Intent.stripTrackingParamsOrSelf(): android.content.Intent {
        val current = data ?: return this
        val raw = current.toString()
        val cleaned = stripTrackingParams(raw)
        if (cleaned == raw) return this
        HyperLog.d(TAG, "strip tracking params: $cleaned")
        return android.content.Intent(this).setData(android.net.Uri.parse(cleaned))
    }

}
