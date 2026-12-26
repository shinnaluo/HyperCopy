package io.github.hypercopy.clipboard.handling

import io.github.hypercopy.HyperLog.TAG
import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.jump.PendingJump
import io.github.hypercopy.clipboard.jump.PendingJumpCoordinator
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.packageLabel
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.rules.RuleActionMode
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.ResolvedRule
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleUsageStore
import io.github.hypercopy.data.rules.orderRulesByUsage
import io.github.hypercopy.data.rules.stripTrackingParams
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.notify.FrozenTargetNotice
import io.github.hypercopy.data.rules.directIntent
import io.github.hypercopy.data.rules.parseIntent
import io.github.hypercopy.data.rules.resolveInputUrl
import io.github.hypercopy.data.rules.firstMissingTargetMatch
import io.github.hypercopy.data.rules.isDisabled
import io.github.hypercopy.data.rules.redispatchRule
import io.github.hypercopy.data.rules.resolveRuleCandidates
import io.github.hypercopy.data.AppIoScope
import kotlinx.coroutines.launch

object ClipboardTextHandler {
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
        // 设置缓存的期限也走单调时钟：改系统时间不该让刚改的设置 1 秒内读不到（或一直读不到）
        val now = SystemClock.elapsedRealtime()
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
        val ordered = runCatching { orderRulesByUsage(rawRules, RuleUsageStore.counts(context)) }
            .onFailure { HyperLog.e(TAG, "usage ordering failed, fall back to raw order", it) }
            .getOrDefault(rawRules)
        orderedRulesSource = rawRules
        orderedRules = ordered
        orderedUsageVersion = usageVersion
        return ordered
    }

    /**
     * [userInitiated] 为真时跳过 App 名单。
     *
     * 名单是给「被动监听」用的：我在某些应用里复制东西，不希望它自作主张跳走。但用户在系统菜单里
     * 选中文字点「HyperCopy」、或者把文本分享过来，是**他主动要求处理这一次**——这时候再拿名单
     * 去挡就成了「我点了它，它装作没看见」。白名单模式尤其明显：名单里没有那个应用，于是点菜单
     * 也永远没反应。所以这两条入口传 true，其余调用点保持默认。
     */
    fun handle(context: Context, text: String, source: String, userInitiated: Boolean = false) {
        val input = text.trim()
        if (input.isEmpty() || input.length > Config.CLIPBOARD_TEXT_MAX_LENGTH) return

        // 单调时钟：用户手动改系统时间时 currentTimeMillis 会跳，往回跳一秒就等于
        // 让「重复内容」的判定一直成立，同一条链接再复制也不会被处理
        val now = SystemClock.elapsedRealtime()
        // 去重只服务于被动监听：剪贴板会把同一条内容重复上报，1.5 秒内再收到一次应当丢掉。
        // 主动入口（系统菜单、点链接拦截）是用户明确点了这一次——尤其是点链接拦截，
        // 用户从候选页回来再点同一个链接想换个 App 打开，被去重吞掉就成了「点了没反应」。
        if (!userInitiated && input == lastText && now - lastHandledAt < DUPLICATE_WINDOW_MILLIS) return
        lastText = input
        lastHandledAt = now

        val appContext = context.applicationContext
        val settings = settingsFor(appContext)
        if (!userInitiated && shouldSkipByAppList(source, settings.appListWorkMode, settings.appListPackages)) {
            // 来源不明时包名标签是空串，记录里会剩一个没有名字的「App 名单 ·」，说明不了任何事
            val label = appContext.packageLabel(source).ifBlank { appContext.getString(R.string.event_source_unknown) }
            record(appContext, EventKind.Skipped, R.string.event_detail_app_list, label)
            return
        }

        val rules = rulesFor(appContext, settings)
        // 浏览器兜底规则不该和专属 App 平起平坐：淘宝短链只给淘宝，Edge 这类通用浏览器
        // 只有在一条专属规则都没命中时才算候选。包名判定走 SystemLinkHandler 那一份，
        // 和「规则 vs 系统链接」用的口径完全一致。
        val candidates = resolveRuleCandidates(
            text = input,
            rules = rules,
            packageManager = appContext.packageManager,
            limit = Config.MAX_JUMP_CHOICES,
            isGenericBrowser = { packageName -> SystemLinkHandler.isGenericWebPackage(appContext, packageName) },
        )
        val resolved = candidates.firstOrNull()

        // 规则和系统链接谁先走：规则落到具体 App 就听规则的；规则只落到通用浏览器
        // （规则包里常见 `https?://` 兜底），而这条链接有专属 App 能处理，才交回系统链接。
        // 早先是系统链接无条件优先，官方 App 能接走的链接直接绕过规则——不记命中，
        // 规则里配的清空剪贴板也不生效。
        if (resolved != null && settings.systemLinkHandling) {
            val ruleTarget = primaryTargetPackage(appContext, resolved, input)
            if (SystemLinkHandler.prefersSystemLink(appContext, input, ruleTarget) &&
                submitSystemLink(appContext, input, settings, source)
            ) {
                return
            }
        }

        if (resolved == null) {
            recordNoMatch(appContext, input, rules, settings, source, alwaysRecord = userInitiated)
            return
        }
        val rule = resolved.rule
        // 命中计数不在这一层加：谁真把用户送过去了（直跳 / 点岛上的按钮 / 候选页挑一条），
        // 由 PendingJumpCoordinator 在跳转成功那一刻统一记一次
        when (rule.actionMode) {
            RuleActionMode.ParseAndOpen -> {
                // 命中规则却算不出跳转参数：以前这里直接 return，记录里什么都不留，
                // 用户看到的就是「复制了一下，没反应，也没有任何记录」
                val match = resolved.match ?: run {
                    HyperLog.d(TAG, "matched rule produced no parameters: ${rule.name}")
                    record(appContext, EventKind.NoMatch, R.string.event_detail_no_match, source.ifBlank { preview(input) })
                    return
                }
                submitIntentJump(appContext, rule, match.intent, settings, source, input, candidates)
            }
            RuleActionMode.DirectOpen -> {
                val directIntent = rule.directIntent(input, appContext.packageManager)
                submitIntentJump(appContext, rule, directIntent, settings, source, input, candidates)
            }
            RuleActionMode.WebViewResolveAndOpen -> {
                if (shouldIgnoreJump(source, rule.target.packageName, settings.ignoreJumpApp)) {
                    recordIgnoredSameApp(appContext, source, rule.target.packageName)
                    return
                }
                recordMatched(appContext, rule, rule.target.packageName)
                // 候选照给：同一条链接能去别的 App 打开这件事，跟主规则走的是「直接发 Intent」还是
                // 「先用无头 WebView 解析一跳」无关。以前这两条路径把候选整个丢掉，岛上一个按钮都没有。
                startWebViewResolve(
                    appContext,
                    rule,
                    input,
                    settings,
                    source,
                    rules = rules,
                    alternatives = buildAlternatives(
                        appContext,
                        input,
                        candidates.drop(1),
                        settings,
                        source,
                        rule.target.packageName,
                    ),
                )
            }
        }
    }

    /**
     * 一条规则都没命中：先交系统链接，交不出去再记一笔「为什么没反应」。
     *
     * 这段原来整个摊在 [handle] 里，三层 if 套在一起，两处 `record(EventKind.NoMatch, ...)`
     * 夹着 `return`，读的时候得自己把「哪几个出口」数一遍。收成一个带名字的函数之后，
     * 主流程只剩「命中就跳、没命中就交给这里」两条线。
     */
    private fun recordNoMatch(
        context: Context,
        input: String,
        rules: List<RuleConfig>,
        settings: SettingsRepository.ClipboardSettings,
        source: String,
        alwaysRecord: Boolean = false,
    ) {
        // 规则没命中才轮到系统链接兜底
        if (submitSystemLink(context, input, settings, source)) return
        // 普通文字也算「未命中」会把记录刷满，只看像链接的输入。
        // 但用户从系统菜单主动送过来的一次，必须留下记录：他点了「HyperCopy」却什么都没发生，
        // 记录里也空着，就分不清是没规则还是流程坏了。
        if (!alwaysRecord && !looksLikeUrl(input)) return
        // 命中了、但目标 App 没装：以前和「没命中」一样静默，用户只能自己猜。
        // 只在候选真的为空时才查这一下，不影响正常跳转。
        val missing = firstMissingTargetMatch(input, rules, context.packageManager)
        if (missing != null) {
            record(
                context,
                EventKind.NoMatch,
                R.string.event_detail_target_missing,
                missing.name,
                context.packageLabel(missing.target.packageName),
            )
            return
        }
        record(context, EventKind.NoMatch, R.string.event_detail_no_match, source.ifBlank { preview(input) })
    }

    /**
     * 两条 Intent 分支（解析式 / 直接跳）只差 intent 从哪来。
     *
     * 「剥跟踪参数 → 算目标包 → 同 App 不跳 → 记命中 → 提交」这一段以前在两个分支里各写一遍，
     * 细节上已经走偏过一次（v1.219 发现两条路对「目标 App 装没装」的处理不一致）。
     * 现在只留一处，以后改哪一步都不会漏掉另一条路。
     */
    private fun submitIntentJump(
        context: Context,
        rule: RuleConfig,
        intent: android.content.Intent,
        settings: SettingsRepository.ClipboardSettings,
        source: String,
        input: String,
        candidates: List<ResolvedRule>,
    ) {
        val jumpIntent = if (settings.stripTrackingParams) intent.stripTrackingParamsOrSelf() else intent
        val targetPackageName = jumpPackageName(context, rule.target.packageName, jumpIntent)
        // 冻结（停用）的 App：`getApplicationInfo` 照样成功，所以它在候选里是「装了」，
        // 跳转发出去却是静默失败，记录里还写着「命中」——最迷惑的一种失败。
        // 这里只补一条说明，跳照发、优先级不动：万一系统仍能接住，用户不该因为我们多疑而少一次成功。
        if (rule.target.isDisabled(context.packageManager)) {
            record(
                context,
                EventKind.Skipped,
                R.string.event_detail_target_disabled,
                rule.name,
                context.packageLabel(targetPackageName),
            )
            // 冻结态下这一跳基本不会成功。只在记录里写一行等于什么都没说——用户翻不到记录，
            // 只会觉得「复制了没反应」，所以补一条能直接解冻的提醒，跳照发（万一系统仍能接住）
            val label = context.packageLabel(targetPackageName)
            val posted = FrozenTargetNotice.post(
                context,
                targetPackageName,
                label,
                input,
                source,
            )
            // 通知渠道被关、通知权限没给时那条提醒是发不出去的，这时只剩 Toast 能说一句；
            // 两者都不响，用户面对的就是最原始的「复制了没反应」。
            if (!posted) toastOnMain(context, context.getString(R.string.frozen_target_toast, label))
        }
        if (shouldIgnoreJump(source, targetPackageName, settings.ignoreJumpApp)) {
            recordIgnoredSameApp(context, source, targetPackageName)
            return
        }
        recordMatched(context, rule, targetPackageName)
        submitJump(
            context,
            PendingJump.IntentJump(
                title = rule.name,
                intent = jumpIntent,
                packageName = targetPackageName,
                ruleId = rule.id,
                smallWindow = rule.smallWindow,
            ),
            rule.clearClipboardAfterJump,
            alternatives = buildAlternatives(context, input, candidates.drop(1), settings, source, targetPackageName),
            sourceText = input,
        )
    }

    private fun startWebViewResolve(
        context: Context,
        rule: RuleConfig,
        input: String,
        settings: SettingsRepository.ClipboardSettings,
        source: String,
        rules: List<RuleConfig>,
        alternatives: List<PendingJump>,
    ) {
        val stripTracking = settings.stripTrackingParams
        val rawUrl = rule.resolveInputUrl(input)
        val resolveUrl = if (stripTracking) {
            runCatching { stripTrackingParams(rawUrl) }.getOrElse {
                HyperLog.e(TAG, "strip tracking params failed, keep original", it)
                rawUrl
            }
        } else {
            rawUrl
        }
        if (rule.parseAfterRedirect) {
            AppIoScope.launch {
                val redirectedUrl = OneRedirectResolver.resolve(resolveUrl)
                HyperLog.d(TAG, "redirect parse url: $redirectedUrl")
                // 松开短链之后，真地址常常归另一条规则管（短链 → 淘宝/夸克分享页）。
                // 这里换规则重拼一次意图，换不到就还用入口这条。
                val effective = redispatchRule(
                    resolvedUrl = redirectedUrl,
                    currentRuleId = rule.id,
                    rules = rules,
                    packageManager = context.packageManager,
                    isGenericBrowser = { packageName -> SystemLinkHandler.isGenericWebPackage(context, packageName) },
                )
                if (effective != null) HyperLog.d(TAG, "redispatch ${rule.name} -> ${effective.name}")
                // 换到哪条规则，后面的模板、目标包、清空开关就都跟那条走
                val activeRule = effective ?: rule
                val intent = activeRule.parseIntent(
                    redirectedUrl,
                    requireMatch = false,
                    extraParameters = mapOf("input" to input, "redirectUrl" to redirectedUrl),
                ) ?: run {
                    // 以前这里直接 return：活动记录里已经写着「命中规则」，用户却什么都没等到，
                    // 也没有任何地方说明是解析失败。现在记一条，并退到「交给能打开这个链接的 App」。
                    HyperLog.d(TAG, "redirect parse no parameters: $redirectedUrl")
                    record(
                        context,
                        EventKind.Timeout,
                        R.string.event_detail_parse_failed,
                        activeRule.name,
                    )
                    // 兜底两道：先交给「专属 App」，交不出去再交给浏览器。
                    // 系统链接那一步用的是「专属 App」口径（通用浏览器被明确排除），
                    // 所以短链解开后落到一个「只有浏览器能打开」的普通网页时，它必然交不出去——
                    // 以前这里就直接结束了，用户看到的是复制完什么都没发生。
                    if (!fallbackToSystemLink(context, redirectedUrl, settings, source)) {
                        fallbackToBrowser(context, redirectedUrl, activeRule.name, settings, source)
                    }
                    return@launch
                }
                val targetPackageName = jumpPackageName(context, activeRule.target.packageName, intent)
                // 换规则之后要重判一次「就在目标应用里复制」：入口规则判的是它自己的目标包，
                // 而短链解开后落到哪条规则、去哪个 App，是这时候才知道的。
                // 用户从淘宝复制 t.cn 短链、解开后归淘宝规则，正是这个设置该拦住的场景。
                if (shouldIgnoreJump(source, targetPackageName, settings.ignoreJumpApp)) {
                    recordIgnoredSameApp(context, source, targetPackageName)
                    return@launch
                }
                submitJump(
                    context,
                    PendingJump.IntentJump(
                        title = activeRule.name,
                        intent = intent,
                        packageName = targetPackageName,
                        ruleId = activeRule.id,
                        smallWindow = activeRule.smallWindow,
                    ),
                    activeRule.clearClipboardAfterJump,
                    alternatives = alternatives,
                    sourceText = input,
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
                ruleId = rule.id,
                smallWindow = rule.smallWindow,
            ),
            rule.clearClipboardAfterJump,
            alternatives = alternatives,
            sourceText = input,
        )
    }

    private fun submitJump(
        context: Context,
        jump: PendingJump,
        clearClipboardAfterJump: Boolean,
        alternatives: List<PendingJump> = emptyList(),
        sourceText: String = "",
    ) {
        HyperLog.d(TAG, "submit jump notification: target=${jump.packageName} alternatives=${alternatives.size}")
        PendingJumpCoordinator.submit(context, jump, clearClipboardAfterJump, alternatives, sourceText)
    }

    /** 这次命中的规则最终要落到哪个包——用来判断该听规则的还是该交系统链接。 */
    private fun primaryTargetPackage(context: Context, resolved: ResolvedRule, input: String): String {
        val rule = resolved.rule
        return when (rule.actionMode) {
            RuleActionMode.ParseAndOpen ->
                resolved.match?.let { jumpPackageName(context, rule.target.packageName, it.intent) }
            RuleActionMode.DirectOpen ->
                jumpPackageName(context, rule.target.packageName, rule.directIntent(input, context.packageManager))
            RuleActionMode.WebViewResolveAndOpen -> rule.target.packageName
        }.orEmpty()
    }

    /**
     * 交给系统链接处理。
     *
     * @return true 表示这次已经有人接手（调用方直接 return），false 表示这条不走系统链接
     */
    private fun submitSystemLink(
        context: Context,
        input: String,
        settings: SettingsRepository.ClipboardSettings,
        source: String,
    ): Boolean {
        if (!settings.systemLinkHandling) return false
        val systemJump = SystemLinkHandler.createJump(context, input) ?: return false
        if (shouldIgnoreJump(source, systemJump.packageName, settings.ignoreJumpApp)) return false
        record(context, EventKind.Matched, R.string.event_detail_system_link, context.packageLabel(systemJump.packageName))
        submitJump(context, systemJump, settings.systemLinkClearClipboardAfterJump, sourceText = input)
        return true
    }

    /**
     * 规则解析不到跳转参数时的兜底：把这条链接交给系统里能处理它的 App。
     *
     * 和 [submitSystemLink] 的区别是不再记一条「命中」——命中的记录已经在进入解析前写过了，
     * 这里只负责把链接送出去（送不出去就算了，反正上面已经留了「解析失败」）。
     */
    private fun fallbackToSystemLink(
        context: Context,
        url: String,
        settings: SettingsRepository.ClipboardSettings,
        source: String,
    ): Boolean {
        if (!settings.systemLinkHandling) return false
        val jump = SystemLinkHandler.createJump(context, url) ?: return false
        if (shouldIgnoreJump(source, jump.packageName, settings.ignoreJumpApp)) return false
        HyperLog.d(TAG, "fallback to system link after parse failed: ${jump.packageName}")
        submitJump(context, jump, settings.systemLinkClearClipboardAfterJump, sourceText = url)
        return true
    }

    /**
     * 解析失败后的最后一道兜底：用浏览器打开这条链接。
     *
     * [fallbackToSystemLink] 走的是「专属 App」口径（[SystemLinkHandler.createJump] 明确把通用浏览器
     * 排除在外），所以短链解开后落到一个只有浏览器能打开的普通网页时，那条兜底必然返回 false，
     * 然后整条链路静默结束——用户看到的是「复制完什么都没发生，记录里只有一条解析失败」。
     * 这里直接发 ACTION_VIEW，不指定包名，交给系统去挑默认浏览器。
     */
    private fun fallbackToBrowser(
        context: Context,
        url: String,
        title: String,
        settings: SettingsRepository.ClipboardSettings,
        source: String,
    ): Boolean {
        val uri = runCatching { android.net.Uri.parse(url) }.getOrNull() ?: return false
        val scheme = uri.scheme.orEmpty()
        if (!scheme.equals("http", true) && !scheme.equals("https", true)) return false
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, uri)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        // 连浏览器都没有（干净系统/被禁用的机器）：仍然保持静默，别弹一个必然失败的按钮
        val target = intent.resolveActivity(context.packageManager)?.packageName.orEmpty()
        if (target.isBlank()) return false
        if (shouldIgnoreJump(source, target, settings.ignoreJumpApp)) return false
        HyperLog.d(TAG, "fallback to browser after parse failed: $target")
        submitJump(
            context,
            PendingJump.IntentJump(
                title = title,
                intent = intent,
                packageName = target,
                ruleId = null,
            ),
            settings.systemLinkClearClipboardAfterJump,
            sourceText = url,
        )
        return true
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
            if (rule.actionMode == RuleActionMode.WebViewResolveAndOpen) {
                // 走无头 WebView 解析的规则原来整类被 continue 掉：它明明也是「这条链接还能去
                // 那个 App 打开」，却既不给按钮、也进不了候选页，用户只知道少了几个选项。
                val targetPackageName = rule.target.packageName
                if (targetPackageName.isBlank()) continue
                if (targetPackageName == primaryPackage) continue
                if (shouldIgnoreJump(source, targetPackageName, settings.ignoreJumpApp)) continue
                result += PendingJump.WebViewJump(
                    title = rule.name,
                    url = rule.resolveInputUrl(input),
                    packageName = targetPackageName,
                    ruleId = rule.id,
                    smallWindow = rule.smallWindow,
                )
                continue
            }
            // 上面已经把 WebViewResolveAndOpen 分流出去了，这里只剩两种：分支写全、不留 else，
            // 以后枚举再加一档时编译器会直接报错，而不是悄悄当成「没有跳转意图」吞掉
            val rawIntent = when (rule.actionMode) {
                RuleActionMode.ParseAndOpen -> candidate.match?.intent
                RuleActionMode.DirectOpen -> rule.directIntent(input, context.packageManager)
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
                ruleId = rule.id,
                smallWindow = rule.smallWindow,
            )
        }
        return result
    }

    /**
     * 命中「同 App 不跳」：记一笔说明这次为什么没跳。
     *
     * 三个分支（解析式 / 直接跳 / WebView 解析）本来各抄一遍日志和记录，
     * 其中 WebView 那支还漏了日志——排查时才发现只有它没有痕迹。
     */
    private fun recordIgnoredSameApp(context: Context, source: String, targetPackageName: String) {
        HyperLog.d(TAG, "ignore jump in target app: source=$source target=$targetPackageName")
        record(context, EventKind.Skipped, R.string.event_detail_ignored, context.packageLabel(targetPackageName))
    }

    /** 命中一条规则：三处分支写的是同一句，换文案时不该只改到其中两处。 */
    private fun recordMatched(context: Context, rule: RuleConfig, targetPackageName: String) {
        record(
            context,
            EventKind.Matched,
            R.string.event_detail_matched,
            rule.name,
            context.packageLabel(targetPackageName),
            ruleId = rule.id,
        )
    }

    private fun shouldIgnoreJump(source: String, targetPackageName: String, ignoreJumpApp: Boolean): Boolean {
        return ignoreJumpApp && source.isNotBlank() && source == targetPackageName
    }

    private fun jumpPackageName(context: Context, configPackageName: String, intent: android.content.Intent): String {
        if (configPackageName.isNotBlank()) return configPackageName
        return intent.`package` ?: intent.component?.packageName ?: intent.resolveActivity(context.packageManager)?.packageName.orEmpty()
    }

    /**
     * 打开前把 URL 里的跟踪参数摘掉。没变化就返回原 Intent，避免每次复制都多建一个对象。
     */
    private fun android.content.Intent.stripTrackingParamsOrSelf(): android.content.Intent {
        val current = data ?: return this
        val raw = current.toString()
        // 洗参数是附带动作：洗失败就用原链接跳，不能让它把这次复制整个吞掉
        val cleaned = runCatching { stripTrackingParams(raw) }.getOrElse {
            HyperLog.e(TAG, "strip tracking params failed, keep original", it)
            return this
        }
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

    private fun preview(text: String): String {
        val single = text.replace('\n', ' ').trim()
        return if (single.length <= 48) single else single.take(48) + "…"
    }

    private fun looksLikeUrl(text: String): Boolean {
        val head = text.take(2048)
        return head.contains("://") || head.startsWith("www.", ignoreCase = true)
    }

    /** 复制链路跑在广播/协程线程上，Toast 得回主线程弹。 */
    private fun toastOnMain(context: Context, text: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            runCatching { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
        }
    }
}
