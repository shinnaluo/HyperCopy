package io.github.hypercopy.clipboard.handling

import android.content.Context
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.jump.PendingJump
import io.github.hypercopy.clipboard.jump.PendingJumpCoordinator
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.rules.RuleActionMode
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.ResolvedRule
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleUsageStore
import io.github.hypercopy.data.rules.orderRulesByUsage
import io.github.hypercopy.data.rules.stripTrackingParams
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.rules.directIntent
import io.github.hypercopy.data.rules.parseIntent
import io.github.hypercopy.data.rules.resolveInputUrl
import io.github.hypercopy.data.rules.resolveRuleCandidates
import kotlin.concurrent.thread

object ClipboardTextHandler {
    private const val TAG = "HyperCopy"
    private const val DUPLICATE_WINDOW_MILLIS = 1_500L

    /** 候选上限：岛上最多两个按钮，候选页列出三条封顶，和规则侧保持一致。 */
    private const val MAX_JUMP_CHOICES = 3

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
        if (shouldSkipByAppList(source, settings.appListWorkMode, settings.appListPackages)) {
            record(appContext, EventKind.Skipped, R.string.event_detail_app_list, appLabel(appContext, source))
            return
        }

        if (settings.systemLinkHandling) {
            val systemJump = SystemLinkHandler.createJump(appContext, input)
            if (systemJump != null && !shouldIgnoreJump(source, systemJump.packageName, settings.ignoreJumpApp)) {
                record(appContext, EventKind.Matched, R.string.event_detail_system_link, appLabel(appContext, systemJump.packageName))
                submitJump(appContext, systemJump, settings.systemLinkClearClipboardAfterJump)
                return
            }
        }

        val rules = rulesFor(appContext, settings)
        val candidates = resolveRuleCandidates(input, rules, appContext.packageManager, MAX_JUMP_CHOICES)
        val resolved = candidates.firstOrNull()
        if (resolved == null) {
            // 普通文字也算「未命中」会把记录刷满，只看像链接的输入
            if (looksLikeUrl(input)) {
                record(appContext, EventKind.NoMatch, R.string.event_detail_no_match, source.ifBlank { preview(input) })
            }
            return
        }
        val rule = resolved.rule
        RuleUsageStore.record(appContext, rule.id)
        when (rule.actionMode) {
            RuleActionMode.ParseAndOpen -> {
                val match = resolved.match ?: return
                val intent = if (settings.stripTrackingParams) match.intent.stripTrackingParamsOrSelf() else match.intent
                val targetPackageName = jumpPackageName(appContext, rule.target.packageName, intent)
                if (shouldIgnoreJump(source, targetPackageName, settings.ignoreJumpApp)) {
                    HyperLog.d(TAG, "ignore jump in target app before notification: source=$source target=$targetPackageName")
                    record(appContext, EventKind.Skipped, R.string.event_detail_ignored, appLabel(appContext, targetPackageName))
                    return
                }
                record(appContext, EventKind.Matched, R.string.event_detail_matched, rule.name, appLabel(appContext, targetPackageName), ruleId = rule.id)
                submitJump(
                    appContext,
                    PendingJump.IntentJump(
                        title = rule.name,
                        intent = intent,
                        packageName = targetPackageName,
                    ),
                    rule.clearClipboardAfterJump,
                    alternatives = buildAlternatives(appContext, input, candidates.drop(1), settings, source, targetPackageName),
                )
            }
            RuleActionMode.DirectOpen -> {
                val directIntent = rule.directIntent(input, appContext.packageManager)
                val intent = if (settings.stripTrackingParams) directIntent.stripTrackingParamsOrSelf() else directIntent
                val targetPackageName = jumpPackageName(appContext, rule.target.packageName, intent)
                if (shouldIgnoreJump(source, targetPackageName, settings.ignoreJumpApp)) {
                    HyperLog.d(TAG, "ignore jump in target app before notification: source=$source target=$targetPackageName")
                    record(appContext, EventKind.Skipped, R.string.event_detail_ignored, appLabel(appContext, targetPackageName))
                    return
                }
                record(appContext, EventKind.Matched, R.string.event_detail_matched, rule.name, appLabel(appContext, targetPackageName), ruleId = rule.id)
                submitJump(
                    appContext,
                    PendingJump.IntentJump(
                        title = rule.name,
                        intent = intent,
                        packageName = targetPackageName,
                    ),
                    rule.clearClipboardAfterJump,
                    alternatives = buildAlternatives(appContext, input, candidates.drop(1), settings, source, targetPackageName),
                )
            }
            RuleActionMode.WebViewResolveAndOpen -> {
                if (shouldIgnoreJump(source, rule.target.packageName, settings.ignoreJumpApp)) return
                record(appContext, EventKind.Matched, R.string.event_detail_matched, rule.name, appLabel(appContext, rule.target.packageName), ruleId = rule.id)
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

    private fun submitJump(
        context: Context,
        jump: PendingJump,
        clearClipboardAfterJump: Boolean,
        alternatives: List<PendingJump> = emptyList(),
    ) {
        HyperLog.d(TAG, "submit jump notification: target=${jump.packageName} alternatives=${alternatives.size}")
        PendingJumpCoordinator.submit(context, jump, clearClipboardAfterJump, alternatives)
    }

    /**
     * 把候选链里剩下的规则也解析成落点，供岛上第二个按钮和候选页使用。
     *
     * 和主候选走完全一样的三步：剥追踪参数、确定目标包、拦「就在目标应用里复制」；
     * 目标包和主候选重复的丢掉，一个 App 只留一个按钮。
     * WebView 类候选要在后台解析网页跳转，点一下再等几秒才能跳，体验反而更差，这里直接跳过。
     */
    private fun buildAlternatives(
        context: Context,
        input: String,
        candidates: List<ResolvedRule>,
        settings: SettingsRepository.ClipboardSettings,
        source: String,
        primaryPackage: String,
    ): List<PendingJump> {
        if (candidates.isEmpty()) return emptyList()
        val result = mutableListOf<PendingJump>()
        for (candidate in candidates) {
            val rule = candidate.rule
            val rawIntent = when (rule.actionMode) {
                RuleActionMode.ParseAndOpen -> candidate.match?.intent
                RuleActionMode.DirectOpen -> rule.directIntent(input, context.packageManager)
                else -> null
            } ?: continue
            val intent = if (settings.stripTrackingParams) rawIntent.stripTrackingParamsOrSelf() else rawIntent
            val targetPackageName = jumpPackageName(context, rule.target.packageName, intent)
            if (targetPackageName.isBlank()) continue
            if (targetPackageName == primaryPackage) continue
            if (shouldIgnoreJump(source, targetPackageName, settings.ignoreJumpApp)) continue
            result += PendingJump.IntentJump(
                title = rule.name,
                intent = intent,
                packageName = targetPackageName,
            )
        }
        return result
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

    /** 记一条活动记录；失败只影响可观测性，不影响跳转本身。 */
    private fun record(
        context: Context,
        kind: EventKind,
        templateRes: Int,
        vararg args: String,
        ruleId: String? = null,
    ) {
        runCatching {
            EventLogRepository.record(context, kind, context.getString(templateRes, *args), ruleId = ruleId)
        }
    }

    private fun appLabel(context: Context, packageName: String): String {
        if (packageName.isBlank()) return ""
        return runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)
    }

    private fun preview(text: String): String {
        val single = text.replace('\n', ' ').trim()
        return if (single.length <= 48) single else single.take(48) + "…"
    }

    private fun looksLikeUrl(text: String): Boolean {
        val head = text.take(2048)
        return head.contains("://") || head.startsWith("www.", ignoreCase = true)
    }

}
