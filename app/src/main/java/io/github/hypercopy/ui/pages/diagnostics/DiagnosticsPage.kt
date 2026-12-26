package io.github.hypercopy.ui.pages.diagnostics

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.clipboard.handling.ClipboardEventProbe
import io.github.hypercopy.data.rules.auditRules
import io.github.hypercopy.data.rules.diagnoseRules
import io.github.hypercopy.data.rules.RuleAuditIssue
import io.github.hypercopy.data.rules.RuleChainCheck
import io.github.hypercopy.data.rules.DiagnosticsReport
import io.github.hypercopy.data.rules.RuleDiagnosis
import io.github.hypercopy.data.rules.RuleDuplicates
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleUsageStore
import io.github.hypercopy.data.rules.RuleVerdict
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.framework.AppTimeText
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.StatusColors
import io.github.hypercopy.ui.framework.pageContentPadding
import io.github.hypercopy.ui.framework.toast
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.unit.Dp

/**
 * 规则诊断：把「这条链接会被哪条规则接走、其它规则卡在哪一步」直接摊开。
 * 判定逻辑全在 [diagnoseRules] 里，这里只负责输入与展示。
 */
@Composable
fun DiagnosticsPage(
    modifier: Modifier = Modifier,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = PageBottomInset,
) {
    val context = LocalContext.current.applicationContext
    val repository = remember { RuleRepository(context) }
    val settingsRepository = remember { SettingsRepository(context) }
    // 一页要用的配置一次读齐：以前 6 个 remember 各读一遍 SharedPreferences
    val config = remember { readDiagnosticsConfig(settingsRepository) }
    val usageOrdering = config.usageOrdering
    val stripTracking = config.stripTracking
    val systemLinkHandling = config.systemLinkHandling

    var query by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<DiagnosticsReport?>(null) }
    var showAll by remember { mutableStateOf(false) }

    // 一页到底，不再用「诊断 / 测试」两枚胶囊分区：两个分区都得先点一下才看得到东西，
    // 而这里本来就是「出问题才进来」，多用一次点击都是浪费。往下滑就能把所有功能试一遍。
    // 这几项都是「读错了也只是这一栏难看」的配置：以前任何一个字段读崩，整页直接闪退，
    // 用户连诊断都进不去。现在各自兜底，坏配置当默认值用。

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
            }.onFailure { HyperLog.e(HyperLog.TAG, "refreshRuleStats failed", it) }.getOrNull()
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
            }.onFailure { HyperLog.e(HyperLog.TAG, "diagnoseRules failed", it) }.getOrNull()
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
            contentPadding = pageContentPadding(top = topContentPadding, bottom = bottomContentPadding),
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
            item { IslandProbeCard() }

            // 复制了没反应，是 hook 没送来还是规则没命中？这行时间戳直接回答
            item { ClipboardChainCard() }

            // 点链接拦截跑在 system_server 里，界面上只有结果；这张卡把「hook 在不在跑」摊开
            item { LinkInterceptCard() }
            item { SmsFillCard() }
    

            // 规则库体检：重复项以前只能在规则页筛出来再点清理，这里直接给结论和出口
            item {
                RuleAuditCard(
                    ruleCount = ruleCount,
                    duplicateExtras = duplicateExtras,
                    auditIssues = auditIssues,
                    onDisableDuplicates = {
                        val target = duplicateExtras
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) { repository.setRulesEnabled(target, false) }
                            refreshRuleStats()
                            context.toast(context.getString(R.string.rule_duplicate_disabled, target.size))
                        }
                    },
                    onDeleteDuplicates = {
                        val target = duplicateExtras
                        coroutineScope.launch {
                            withContext(Dispatchers.IO) {
                                // 和规则页的删除对齐：先留一份整库快照，回到规则页能从「更多」里拿回来
                                repository.snapshotBeforeClear()
                                repository.deleteRules(target)
                            }
                            refreshRuleStats()
                            context.toast(context.getString(R.string.rule_duplicate_deleted, target.size))
                        }
                    },
                )
            }

            // 命中次数只增不减，用久了排序就被几条老规则占住；给一个清零出口
            item {
                ResetUsageCard(usageTotal = usageTotal) {
                    coroutineScope.launch {
                        withContext(Dispatchers.IO) { RuleUsageStore.reset(context) }
                        refreshRuleStats()
                        context.toast(R.string.diagnostics_reset_usage_done)
                    }
                }
            }

            item {
                GroupHeader(
                    topPadding = 0.dp,
                    text = stringResource(R.string.diagnostics_section_test),
                )
            }

            item { RuleTestSection(userId = config.systemLinkUserId, smsKeywords = config.smsKeywords, smsPattern = config.smsPattern) }

            diagnosticsResultItems(
                report = report,
                visibleItems = visibleItems,
                showAll = showAll,
                onToggleShowAll = { showAll = !showAll },
                stripTracking = stripTracking,
                systemLinkHandling = systemLinkHandling,
                ruleCount = ruleCount,
                auditIssueCount = auditIssues.size,
            )
        }
    }
}
    
/** 剪贴板链路：系统进程有没有把这段文本送到 App，看这一行时间戳就行。 */
@Composable
private fun ClipboardChainCard() {
    val context = LocalContext.current.applicationContext
    var event by remember { mutableStateOf<ClipboardEventProbe.Event?>(null) }
    var chain by remember { mutableStateOf(RuleChainCheck.Outcome(ok = true)) }
    var tick by remember { mutableStateOf(0) }
    // 用户往往是「复制一下、抬头看这一栏」，所以进页面时读一次，点一下也能手动刷
    LaunchedEffect(tick) {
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
                text = stringResource(R.string.diagnostics_chain_hint),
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

    
/**
 * 拼一份能直接贴出去的诊断报告：先给结论和环境，再列每条规则的判定。
 *
 * 只复制「命中哪条、哪几条没过」太薄，对方拿到手第一句往往是「你版本多少、规则库几条」，
 * 一起带上省一轮来回。
 */
internal fun buildReportText(
    context: Context,
    report: DiagnosticsReport,
    ruleCount: Int = 0,
    auditIssueCount: Int = 0,
    linkInterceptEnabled: Boolean = false,
    linkInterceptApps: Int = 0,
    linkInterceptExclusions: Int = 0,
    linkInterceptLastAt: Long = 0L,
    // hook 最近一条配置回执。at=0 表示从没收到过——那本身就是结论，不能用「还没接管过链接」含糊过去
    linkAckAt: Long = 0L,
    linkAckEnabled: Boolean = false,
    linkAckPackages: Int = 0,
    linkAckExclusions: Int = 0,
    // 短信拦截会掐断验证码提取，报告必须能看出它开没开、有没有真的拦下过
    smsBlockEnabled: Boolean = false,
    smsBlockRules: Int = 0,
    smsBlockLastAt: Long = 0L,
    fillEnabled: Boolean = false,
    fillSubmit: Boolean = false,
    fillAt: Long = 0L,
    fillReason: String = "",
    mailCodeEnabled: Boolean = false,
    mailImapConfigured: Boolean = false,
    mailStatus: String = "",
    mailStatusAt: Long = 0L,
    // 短信验证码提取的总开关与短信权限：关掉或没权限时后面几条链路全都白搭，
    // 报告里必须先说这一句，不然「收不到验证码」只能靠反问
    smsCodeEnabled: Boolean = false,
    smsPermissionGranted: Boolean = true,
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
    // 短信验证码提取的总开关排在最前面：关着的时候拦截、填入、规则库统统无关，
    // 后面几行写得再清楚也是在解释一件根本没发生的事。权限单列一句——开关开着、
    // 权限没给，症状和关掉一模一样，但处理办法完全不同（去设置里授权）
    sb.appendLine(
        when {
            !smsCodeEnabled -> context.getString(R.string.diagnostics_report_sms_off)
            !smsPermissionGranted -> context.getString(R.string.diagnostics_report_sms_no_permission)
            else -> context.getString(R.string.diagnostics_report_sms_on)
        },
    )
    // 点链接拦截是另一条链路（跑在 system_server 里），报告里带一行，对方一眼能看出
    // 「这条链接为什么不归 HyperCopy 管」是没开，还是开了但队列里一个应用都没有
    sb.appendLine(
        when {
            !linkInterceptEnabled -> context.getString(R.string.diagnostics_report_link_off)
            linkInterceptLastAt > 0L -> context.getString(
                R.string.diagnostics_report_link_on,
                linkInterceptApps,
                AppTimeText.stampSeconds(linkInterceptLastAt),
            )
            else -> context.getString(R.string.diagnostics_report_link_never, linkInterceptApps)
        },
    )
    // 配置到底进没进 hook，是这条链路唯一一个「不点链接也能查」的事实：
    // 诊断卡上写着，报告里却漏了，于是同一份状态「开着的」和「hook 压根没收到、等重启」
    // 抄出来一模一样，拿到报告的人只能让对方再点一次链接试——那正是这张卡想省掉的动作。
    // 注意开关关掉时也要看：hook 那边若还留着「开着」的一份（sync 没送到 / 模块被停用过），
    // 链接照旧会被接管，而报告只写一句「没开启」，对方会当成一切正常
    val ackMatters = linkInterceptEnabled || (linkAckAt > 0L && linkAckEnabled)
    if (ackMatters) {
        sb.appendLine(
            when {
                linkAckAt <= 0L -> context.getString(R.string.diagnostics_report_ack_missing)
                linkAckEnabled != linkInterceptEnabled ||
                    linkAckPackages != linkInterceptApps ||
                    linkAckExclusions != linkInterceptExclusions ->
                    context.getString(
                        R.string.diagnostics_report_ack_stale,
                        AppTimeText.stampSeconds(linkAckAt),
                        context.getString(
                            if (linkAckEnabled) {
                                R.string.diagnostics_link_ack_on
                            } else {
                                R.string.diagnostics_link_ack_off
                            },
                        ),
                        linkAckPackages,
                        linkAckExclusions,
                    )
                else -> context.getString(
                    R.string.diagnostics_report_ack_synced,
                    AppTimeText.stampSeconds(linkAckAt),
                )
            },
        )
    }
    // 短信拦截排在验证码填入之前：命中「不处理」的规则会把整条链掐断（SmsIntake 直接返回 false，
    // 验证码不再提取），所以「验证码收不到」的第一嫌疑就是它。报告里以前一个字都没有，
    // 拿到手只能问「你是不是配了拦截规则」，而报告本来就该回答这个。
    sb.appendLine(
        when {
            !smsBlockEnabled -> context.getString(R.string.diagnostics_report_block_off)
            smsBlockLastAt > 0L -> context.getString(
                R.string.diagnostics_report_block_on,
                smsBlockRules,
                AppTimeText.stampSeconds(smsBlockLastAt),
            )
            else -> context.getString(R.string.diagnostics_report_block_never, smsBlockRules)
        },
    )
    // 验证码填入是另一条链路（走输入法服务），同样带一行：没填进去时，
    // 对方能立刻分清是「没开」「没有可填的框」还是「被排除名单挡了」
    sb.appendLine(
        when {
            !fillEnabled -> context.getString(R.string.diagnostics_report_fill_off)
            fillAt > 0L -> context.getString(
                R.string.diagnostics_report_fill_on,
                if (fillSubmit) context.getString(R.string.diagnostics_report_fill_submit_suffix) else "",
                AppTimeText.stampSeconds(fillAt),
                context.getString(fillReasonRes(fillReason)),
            )
            else -> context.getString(R.string.diagnostics_report_fill_never)
        },
    )
    // 邮箱验证码是第三条取码通道（走通知监听 + IMAP 兜底），和填不填得进去是两件事：
    // 只报短信那条时，用户用邮箱收码却填不进去，报告里一个字都看不出这条链路是关着、
    // 没配账号，还是授权码已失效——那三种情况的处理办法完全不同。
    sb.appendLine(
        when {
            !mailCodeEnabled -> context.getString(R.string.diagnostics_report_mail_off)
            !mailImapConfigured -> context.getString(R.string.diagnostics_report_mail_unconfigured)
            mailStatusAt > 0L -> context.getString(
                R.string.diagnostics_report_mail_on,
                AppTimeText.stampSeconds(mailStatusAt),
                context.getString(mailStatusRes(mailStatus)),
            )
            else -> context.getString(R.string.diagnostics_report_mail_never)
        },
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
    


/** 规则库体检的一次性结果：算在 IO 线程，回主线程只做赋值。 */
private data class RuleStats(
    val count: Int,
    val extras: Set<String>,
    val usageTotal: Int,
    val issues: List<RuleAuditIssue>,
)
