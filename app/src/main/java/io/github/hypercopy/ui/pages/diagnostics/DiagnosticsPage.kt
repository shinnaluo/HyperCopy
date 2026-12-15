package io.github.hypercopy.ui.pages.diagnostics

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.clipboard.handling.ClipboardEventProbe
import io.github.hypercopy.Config
import io.github.hypercopy.data.rules.auditRules
import io.github.hypercopy.data.rules.diagnoseRules
import io.github.hypercopy.data.rules.RuleAuditIssue
import io.github.hypercopy.data.rules.RuleAuditKind
import io.github.hypercopy.data.rules.RuleChainCheck
import io.github.hypercopy.data.rules.DiagnosticsReport
import io.github.hypercopy.data.rules.RuleDiagnosis
import io.github.hypercopy.data.rules.RuleDuplicates
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleUsageStore
import io.github.hypercopy.data.rules.RuleVerdict
import io.github.hypercopy.data.rules.stripTrackingParams
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.sms.SmsCodeNotifier
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.StatusColors
import io.github.hypercopy.ui.framework.toast
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.unit.Dp

/**
 * 规则诊断：把「这条链接会被哪条规则接走、其它规则卡在哪一步」直接摊开。
 * 判定逻辑全在 [diagnoseRules] 里，这里只负责输入与展示。
 */
@Composable
fun DiagnosticsPage(
    modifier: Modifier = Modifier,
    topContentPadding: Dp = 12.dp,
    bottomContentPadding: Dp = 16.dp,
) {
    val context = LocalContext.current.applicationContext
    val repository = remember { RuleRepository(context) }
    val settingsRepository = remember { SettingsRepository(context) }
    val usageOrdering = remember { settingsRepository.readUsageOrdering() }
    val stripTracking = remember { settingsRepository.readStripTrackingParams() }
    val systemLinkHandling = remember { settingsRepository.readSystemLinkHandling() }

    var query by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<DiagnosticsReport?>(null) }
    var showAll by remember { mutableStateOf(false) }

    // 一页到底，不再用「诊断 / 测试」两枚胶囊分区：两个分区都得先点一下才看得到东西，
    // 而这里本来就是「出问题才进来」，多用一次点击都是浪费。往下滑就能把所有功能试一遍。
    // 这几项都是「读错了也只是这一栏难看」的配置：以前任何一个字段读崩，整页直接闪退，
    // 用户连诊断都进不去。现在各自兜底，坏配置当默认值用。
    val smsKeywords = remember { runCatching { settingsRepository.readSmsCodeKeywords() }.getOrDefault("") }
    val smsPattern = remember { runCatching { settingsRepository.readSmsCodePattern() }.getOrDefault("") }
    val systemLinkUserId = remember { runCatching { settingsRepository.readClonedAppUserId() }.getOrDefault(0) }

    // 规则库体检：重复项能直接清，命中次数能清零——都不需要再回规则页翻一遍
    var ruleCount by remember { mutableStateOf(0) }
    var duplicateExtras by remember { mutableStateOf<Set<String>>(emptySet()) }
    var usageTotal by remember { mutableStateOf(0) }
    // 静态体检：不依赖某段文本，正则写错、两条规则抢同一个链接、目标应用卸了都能提前查出来
    var auditIssues by remember { mutableStateOf(emptyList<RuleAuditIssue>()) }
    // 规则库体检要读规则文件、还要逐条问 PackageManager「这个 App 装了没」，都是慢操作。
    // 原来这段直接跑在首帧的 LaunchedEffect 里，规则多的时候进诊断页会明显卡一下，现在整段挪到 IO 线程。
    suspend fun refreshRuleStats() {
        // 规则库里一条坏正则不该让整个诊断页打不开：算不出来的部分留空，页面照常显示
        val stats = withContext(Dispatchers.IO) {
            runCatching {
                val all = repository.readRules()
                val packageManager = context.packageManager
                // 静态体检只报真问题：正则编译失败、捕获组对不上、目标应用没装。
                // 「被前面的规则抢先」不在此列——分层退让本来就是规则库的正常写法。
                RuleStats(
                    count = all.size,
                    extras = RuleDuplicates.extras(all),
                    usageTotal = RuleUsageStore.counts(context).values.sum(),
                    issues = auditRules(
                        rules = all,
                        installed = all.mapNotNull { rule -> rule.target.packageName.takeIf { it.isNotBlank() } }
                            .filter { name -> runCatching { packageManager.getApplicationInfo(name, 0) }.isSuccess }
                            .toSet(),
                    ),
                )
            }.onFailure { HyperLog.e("HyperCopy", "refreshRuleStats failed", it) }.getOrNull()
        } ?: return
        ruleCount = stats.count
        duplicateExtras = stats.extras
        usageTotal = stats.usageTotal
        auditIssues = stats.issues
    }
    LaunchedEffect(Unit) { refreshRuleStats() }

    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(query) {
        val input = query.trim()
        if (input.isEmpty()) {
            report = null
            return@LaunchedEffect
        }
        // 边输入边跑正则是浪费，停手 300ms 再算一次
        delay(300)
        report = withContext(Dispatchers.IO) {
            runCatching {
                val rules = repository.readRules()
                val usage = RuleUsageStore.counts(context)
                val packageManager = context.packageManager
                diagnoseRules(
                    text = input,
                    rules = rules,
                    installed = { packageName -> runCatching { packageManager.getApplicationInfo(packageName, 0) }.isSuccess },
                    usage = usage,
                    orderByUsage = usageOrdering,
                )
            }.onFailure { HyperLog.e("HyperCopy", "diagnoseRules failed", it) }.getOrNull()
        }
    }

    val visibleItems: List<RuleDiagnosis> = run {
        val current = report ?: return@run emptyList()
        if (showAll) {
            current.items
        } else {
            (current.items.filter { it.verdict == RuleVerdict.Matched } + current.items.take(6))
                .distinctBy { it.rule.id }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = PagePadding, top = topContentPadding, end = PagePadding, bottom = bottomContentPadding),
            verticalArrangement = Arrangement.spacedBy(SpacingMd),
        ) {
            // 权限统一放首页那张卡上（含跳转授权），这里只管诊断本身，不再重复一份状态
            item {
                GroupHeader(
                    topPadding = 0.dp,
                    text = stringResource(R.string.diagnostics_section_diagnose),
                )
            }

            item {
                HyperSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    label = stringResource(R.string.diagnostics_input_hint),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // 提示挂在输入框下面：写在最底部既看不到，又是个比卡片窄一截的胶囊，很难看
            if (report == null) {
                item {
                    Text(
                        text = stringResource(R.string.diagnostics_idle),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = SpacingXxs, end = SpacingXxs),
                    )
                }
            }
    
            // 超级岛到底有没有被系统剥掉，以前只写日志；这里直接给结论，省得用户猜
            item {
                Card {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
                        verticalArrangement = Arrangement.spacedBy(SpacingXs),
                    ) {
                        Text(
                            text = stringResource(R.string.diagnostics_island_probe),
                            style = MiuixTheme.textStyles.headline1,
                        )
                        Text(
                            text = when (SmsCodeNotifier.islandProbeState()) {
                                null -> stringResource(R.string.diagnostics_island_unknown)
                                true -> stringResource(R.string.diagnostics_island_blocked)
                                false -> stringResource(R.string.diagnostics_island_ok)
                            },
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }

            // 复制了没反应，是 hook 没送来还是规则没命中？这行时间戳直接回答
            item { ClipboardChainCard() }
    

            // 规则库体检：重复项以前只能在规则页筛出来再点清理，这里直接给结论和出口
            item {
                Card {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
                        verticalArrangement = Arrangement.spacedBy(SpacingXs),
                    ) {
                        Text(
                            text = stringResource(R.string.diagnostics_rules_probe),
                            style = MiuixTheme.textStyles.headline1,
                        )
                        Text(
                            text = if (duplicateExtras.isEmpty()) {
                                stringResource(R.string.diagnostics_rules_ok, ruleCount)
                            } else {
                                stringResource(R.string.diagnostics_rules_duplicated, ruleCount, duplicateExtras.size)
                            },
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        if (duplicateExtras.isNotEmpty()) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                TextButton(
                                    text = stringResource(R.string.rule_duplicate_disable),
                                    onClick = {
                                        val target = duplicateExtras
                                        coroutineScope.launch {
                                            withContext(Dispatchers.IO) { repository.setRulesEnabled(target, false) }
                                            refreshRuleStats()
                                            context.toast(context.getString(R.string.rule_duplicate_disabled, target.size))
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = stringResource(R.string.rule_duplicate_delete),
                                    onClick = {
                                        val target = duplicateExtras
                                        coroutineScope.launch {
                                            withContext(Dispatchers.IO) { repository.deleteRules(target) }
                                            refreshRuleStats()
                                            context.toast(context.getString(R.string.rule_duplicate_deleted, target.size))
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.textButtonColors(
                                        color = StatusColors.Danger,
                                    ),
                                )
                            }
                        }
                        // 静态体检的结论按条铺开：这类问题改法各不相同，汇总成一句「有 3 个问题」没用
                        if (auditIssues.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.diagnostics_audit_summary, auditIssues.size),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(top = SpacingXxs),
                            )
                            auditIssues.take(AUDIT_PREVIEW_LIMIT).forEach { issue ->
                                HintLine(auditIssueText(issue))
                            }
                            if (auditIssues.size > AUDIT_PREVIEW_LIMIT) {
                                HintLine(
                                    stringResource(
                                        R.string.diagnostics_audit_more,
                                        auditIssues.size - AUDIT_PREVIEW_LIMIT,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
    
            // 命中次数只增不减，用久了排序就被几条老规则占住；给一个清零出口
            item {
                Card {
                    SettingsActionWithArrow(
                        icon = MiuixIcons.Refresh,
                        title = stringResource(R.string.diagnostics_reset_usage),
                        summary = stringResource(R.string.diagnostics_reset_usage_summary, usageTotal),
                        onClick = {
                            coroutineScope.launch {
                                withContext(Dispatchers.IO) { RuleUsageStore.reset(context) }
                                refreshRuleStats()
                                context.toast(R.string.diagnostics_reset_usage_done)
                            }
                        },
                    )
                }
            }
    
            item {
                GroupHeader(
                    topPadding = 0.dp,
                    text = stringResource(R.string.diagnostics_section_test),
                )
            }

            item { RuleTestSection(userId = systemLinkUserId, smsKeywords = smsKeywords, smsPattern = smsPattern) }

            val current = report
            // 空态提示已经在输入框下面了，这里只负责不再往下画结果卡
            if (current == null) return@LazyColumn
    
            if (current.empty) {
                item {
                    Card {
                        Text(
                            text = stringResource(R.string.diagnostics_no_rules),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(DiagnosticsMargin),
                        )
                    }
                }
                return@LazyColumn
            }
    
            item {
                ResultCard(
                    report = current,
                    stripTracking = stripTracking,
                    ruleCount = ruleCount,
                    auditIssueCount = auditIssues.size,
                )
            }
    
            if (systemLinkHandling || stripTracking) {
                item {
                    Card {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
                            verticalArrangement = Arrangement.spacedBy(SpacingXs),
                        ) {
                            if (systemLinkHandling) {
                                HintLine(text = stringResource(R.string.diagnostics_system_link))
                            }
                            if (stripTracking) {
                                val url = current.chosen?.resolvedUrl
                                val cleaned = url?.let { stripTrackingParams(it) }
                                if (cleaned != null && cleaned != url) {
                                    HintLine(text = stringResource(R.string.diagnostics_cleaned_url, cleaned))
                                }
                            }
                        }
                    }
                }
            }
    
            items(visibleItems, key = { it.rule.id }) { item ->
                DiagnosisItemCard(item = item)
            }
    
            item {
                val toggleText = if (showAll) {
                    stringResource(R.string.diagnostics_show_key)
                } else {
                    stringResource(R.string.events_show_all, current.items.size)
                }
                Card {
                    Text(
                        text = toggleText,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(DiagnosticsMargin)
                            .clickable { showAll = !showAll },
                    )
                }
            }
        }
    }
}
    
/** 剪贴板链路：系统进程有没有把这段文本送到 App，看这一行时间戳就行。 */
@Composable
private fun ClipboardChainCard() {
    val context = LocalContext.current.applicationContext
    var mode by remember { mutableStateOf("") }
    var event by remember { mutableStateOf<ClipboardEventProbe.Event?>(null) }
    var chain by remember { mutableStateOf(RuleChainCheck.Outcome(ok = true)) }
    var tick by remember { mutableStateOf(0) }
    // 用户往往是「复制一下、抬头看这一栏」，所以进页面时读一次，点一下也能手动刷
    LaunchedEffect(tick) {
        mode = runCatching { SettingsRepository(context).readClipboardMonitorMode() }.getOrDefault("")
        event = ClipboardEventProbe.read(context)
        // 真正跑一遍复制链路要用的那几步：静态初始化、正则编译、排序都在这里过一遍，
        // 免得等到复制时才发现挂了，而那时只剩一句类名可看
        chain = RuleChainCheck.run()
    }
    Card {
        Column(
            modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
            verticalArrangement = Arrangement.spacedBy(SpacingXxs),
        ) {
            Text(
                text = stringResource(R.string.diagnostics_chain_probe),
                style = MiuixTheme.textStyles.headline1,
            )
            Text(
                text = stringResource(R.string.diagnostics_chain_mode, monitorModeLabel(mode)),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = event?.let { stringResource(R.string.diagnostics_chain_last, it.display(context)) }
                    ?: stringResource(R.string.diagnostics_chain_never),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = stringResource(
                    R.string.diagnostics_chain_rules,
                    if (chain.ok) {
                        stringResource(R.string.diagnostics_chain_rules_ok)
                    } else {
                        chain.detail
                    },
                ),
                style = MiuixTheme.textStyles.body2,
                color = if (chain.ok) {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                } else {
                    StatusColors.Danger
                },
            )
            Text(
                text = stringResource(
                    if (mode == Config.CLIPBOARD_MONITOR_MODE_SHIZUKU) {
                        R.string.diagnostics_chain_hint_shizuku
                    } else {
                        R.string.diagnostics_chain_hint
                    },
                ),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(
                    text = stringResource(R.string.diagnostics_chain_refresh),
                    onClick = { tick++ },
                )
            }
        }
    }
}

@Composable
private fun ResultCard(
    report: DiagnosticsReport,
    stripTracking: Boolean,
    ruleCount: Int = 0,
    auditIssueCount: Int = 0,
) {
    val context = LocalContext.current
    val chosen = report.chosen
    Card {
        Column(
            modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
            verticalArrangement = Arrangement.spacedBy(SpacingXs),
        ) {
            if (chosen == null) {
                Text(
                    text = stringResource(R.string.diagnostics_hit_none),
                    style = MiuixTheme.textStyles.headline1,
                )
                val triggerMiss = report.items.count { it.verdict == RuleVerdict.TriggerMiss }
                val targetMissing = report.items.count { it.verdict == RuleVerdict.TargetMissing }
                val disabled = report.items.count { it.verdict == RuleVerdict.Disabled }
                Text(
                    text = stringResource(R.string.diagnostics_hit_none_summary, triggerMiss, targetMissing, disabled),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            } else {
                Text(
                    text = stringResource(R.string.diagnostics_hit, chosen.rule.name),
                    style = MiuixTheme.textStyles.headline1,
                    color = MiuixTheme.colorScheme.primary,
                )
                Text(
                    text = stringResource(
                        R.string.diagnostics_hit_target,
                        chosen.rule.target.packageName.ifBlank { "—" },
                        chosen.tier,
                    ),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                chosen.resolvedUrl?.let { url ->
                    Text(
                        text = stringResource(R.string.diagnostics_final_url, url),
                        style = MiuixTheme.textStyles.body2,
                        modifier = Modifier.padding(top = SpacingXxs),
                    )
                }
                if (stripTracking) {
                    val cleaned = chosen.resolvedUrl?.let { stripTrackingParams(it) }
                    if (cleaned != null && cleaned != chosen.resolvedUrl) {
                        Text(
                            text = stringResource(R.string.diagnostics_cleaned_url, cleaned),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                if (chosen.hits > 0) {
                    Text(
                        text = stringResource(R.string.diagnostics_hits, chosen.hits),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            // 排查问题要贴给别人看，逐条截图太费劲：复制到剪贴板，或直接发到聊天/笔记里
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                val reportText = {
                    buildReportText(
                        context = context,
                        report = report,
                        ruleCount = ruleCount,
                        auditIssueCount = auditIssueCount,
                    )
                }
                TextButton(
                    text = stringResource(R.string.diagnostics_share_report),
                    onClick = {
                        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(android.content.Intent.EXTRA_TEXT, reportText())
                        }
                        runCatching {
                            context.startActivity(
                                android.content.Intent.createChooser(
                                    send,
                                    context.getString(R.string.diagnostics_share_report),
                                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }.onFailure { context.toast(context.getString(R.string.toast_share_failed)) }
                    },
                )
                TextButton(
                    text = stringResource(R.string.diagnostics_copy_report),
                    onClick = {
                        val copied = AppClipboard.copyVerified(context, reportText())
                        context.toast(
                            context.getString(
                                if (copied) R.string.action_copied else R.string.clipboard_copy_failed,
                            ),
                        )
                    },
                )
            }
        }
    }
}
    
/**
 * 拼一份能直接贴出去的诊断报告：先给结论和环境，再列每条规则的判定。
 *
 * 只复制「命中哪条、哪几条没过」太薄，对方拿到手第一句往往是「你版本多少、规则库几条」，
 * 一起带上省一轮来回。
 */
private fun buildReportText(
    context: Context,
    report: DiagnosticsReport,
    ruleCount: Int = 0,
    auditIssueCount: Int = 0,
): String {
    val sb = StringBuilder()
    // 版本号走 PackageManager 读，工程没开 buildConfig，拿不到 BuildConfig.VERSION_NAME
    val versionName = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull().orEmpty()
    sb.appendLine(context.getString(R.string.diagnostics_report_title, versionName))
    sb.appendLine(
        context.getString(
            R.string.diagnostics_report_stats,
            ruleCount,
            report.items.count { it.verdict == RuleVerdict.Matched },
            auditIssueCount,
        ),
    )
    val chosen = report.chosen
    if (chosen == null) {
        sb.appendLine(context.getString(R.string.diagnostics_hit_none))
    } else {
        sb.appendLine(context.getString(R.string.diagnostics_hit, chosen.rule.name))
        sb.appendLine(
            context.getString(
                R.string.diagnostics_hit_target,
                chosen.rule.target.packageName.ifBlank { "—" },
                chosen.tier,
            ),
        )
        chosen.resolvedUrl?.let { sb.appendLine(context.getString(R.string.diagnostics_final_url, it)) }
    }
    report.items.forEach { item ->
        sb.append("- ").append(item.rule.name).append(": ")
            .append(context.getString(verdictRes(item.verdict))).appendLine()
    }
    return sb.toString().trim()
}
    
@Composable
private fun DiagnosisItemCard(item: RuleDiagnosis) {
    val matched = item.verdict == RuleVerdict.Matched
    Card {
        Row(
            modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpacingXxs)) {
                Text(
                    text = item.rule.name,
                    style = MiuixTheme.textStyles.body1,
                    color = if (matched) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = verdictLabel(item),
                    style = MiuixTheme.textStyles.body2,
                    color = if (matched) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                item.hitPattern?.let { pattern ->
                    Text(
                        text = stringResource(R.string.diagnostics_pattern, pattern),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.parameters.isNotEmpty()) {
                    val readable = item.parameters
                        .filterKeys { it.startsWith("r") || it == "code" }
                        .entries
                        .joinToString(" ") { "${it.key}=${it.value}" }
                    if (readable.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.diagnostics_params, readable),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                item.resolvedUrl?.let { url ->
                    Text(
                        text = url,
                        style = MiuixTheme.textStyles.body2,
                        color = if (matched) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.shadowed) {
                    Text(
                        text = stringResource(R.string.diagnostics_shadowed),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            Text(
                text = "#${item.tier}",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(start = SpacingSm),
            )
        }
    }
}

@Composable
private fun verdictLabel(item: RuleDiagnosis): String = stringResource(verdictRes(item.verdict))

private fun verdictRes(verdict: RuleVerdict): Int = when (verdict) {
    RuleVerdict.Matched -> R.string.diagnostics_verdict_matched
    RuleVerdict.Disabled -> R.string.diagnostics_verdict_disabled
    RuleVerdict.TriggerMiss -> R.string.diagnostics_verdict_trigger_miss
    RuleVerdict.ExtractMiss -> R.string.diagnostics_verdict_extract_miss
    RuleVerdict.TargetMissing -> R.string.diagnostics_verdict_target_missing
}

@Composable
private fun HintLine(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

/** 监听模式的显示名；只认两种值，读坏了按 LSPosed 显示。 */
@Composable
private fun monitorModeLabel(value: String): String = stringResource(
    if (value == Config.CLIPBOARD_MONITOR_MODE_SHIZUKU) {
        R.string.clipboard_monitor_mode_shizuku
    } else {
        R.string.clipboard_monitor_mode_lsposed
    },
)

/** 静态体检的预览条数：卡片里铺三条足够定位，再多就该去规则页逐条改了。 */
private const val AUDIT_PREVIEW_LIMIT = 3

/** 一条静态体检发现的说明文案；每种毛病的改法完全不同，各说各的。 */
@Composable
private fun auditIssueText(issue: RuleAuditIssue): String = when (issue.kind) {
    RuleAuditKind.PatternInvalid -> stringResource(R.string.diagnostics_audit_invalid, issue.ruleName, issue.detail)
    RuleAuditKind.PlaceholderMissing -> stringResource(
        R.string.diagnostics_audit_placeholder,
        issue.ruleName,
        issue.groupIndex,
    )
    RuleAuditKind.PackageMissing -> stringResource(R.string.diagnostics_audit_package, issue.ruleName, issue.detail)
}

/** 规则库体检的一次性结果：算在 IO 线程，回主线程只做赋值。 */
private data class RuleStats(
    val count: Int,
    val extras: Set<String>,
    val usageTotal: Int,
    val issues: List<RuleAuditIssue>,
)

/** 日志文件名带上时间，连着导两次不会互相覆盖。 */
private val DiagnosticsMargin = PaddingValues(horizontal = CardInnerPadding, vertical = CardInnerPadding)
