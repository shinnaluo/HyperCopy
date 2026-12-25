package io.github.hypercopy.ui.pages.diagnostics

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.Config
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleAuditIssue
import io.github.hypercopy.data.rules.RuleAuditKind
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.link.LinkInterceptAck
import io.github.hypercopy.link.LinkInterceptProbe
import io.github.hypercopy.link.LinkInterceptSync
import io.github.hypercopy.link.LinkProbeVerdict
import io.github.hypercopy.sms.SmsCodeFillProbe
import io.github.hypercopy.sms.SmsCodeNotifier
import io.github.hypercopy.ui.activities.PackageToggleActivity
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.framework.AppTimeText
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.StatusColors
import io.github.hypercopy.ui.framework.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 诊断页要用的几项配置，一次读齐。
 *
 * 以前是 6 个 `remember { settingsRepository.readXxx() }` 散在页面里，进一次诊断页要读 6 遍
 * SharedPreferences，而且其中一个读数崩了就得单独兜底。现在合成一次快照，各字段各自兜底，
 * 读坏了只是那一栏显示默认值。
 */
internal data class DiagnosticsConfig(
    val usageOrdering: Boolean = false,
    val stripTracking: Boolean = false,
    val systemLinkHandling: Boolean = false,
    val smsKeywords: String = "",
    val smsPattern: String = "",
    val systemLinkUserId: Int = 0,
)

internal fun readDiagnosticsConfig(settings: SettingsRepository): DiagnosticsConfig = DiagnosticsConfig(
    usageOrdering = runCatching { settings.readUsageOrdering() }.getOrDefault(false),
    stripTracking = runCatching { settings.readStripTrackingParams() }.getOrDefault(false),
    systemLinkHandling = runCatching { settings.readSystemLinkHandling() }.getOrDefault(false),
    smsKeywords = runCatching { settings.readSmsCodeKeywords() }.getOrDefault(""),
    smsPattern = runCatching { settings.readSmsCodePattern() }.getOrDefault(""),
    // 必须是 SystemLinkHandler 真正读的那个键：这一栏的结论要能代表「交给系统」会发生什么。
    // 以前这里抄成了分身检测的用户号，两处设置不一样时，诊断页测的是另一个用户空间。
    systemLinkUserId = runCatching { settings.readSystemLinkUserId() }.getOrDefault(0),
)

/** 超级岛到底有没有被系统剥掉，以前只写日志；这里直接给结论，省得用户猜。 */
@Composable
internal fun IslandProbeCard() {
    Card {
        Column(
            modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
            verticalArrangement = Arrangement.spacedBy(SpacingXs),
        ) {
            Text(
                text = stringResource(R.string.diagnostics_island_probe),
                style = MiuixTheme.textStyles.headline1,
            )
            val blocked = SmsCodeNotifier.islandProbeState()
            Text(
                text = when (blocked) {
                    null -> stringResource(R.string.diagnostics_island_unknown)
                    true -> stringResource(R.string.diagnostics_island_blocked)
                    false -> stringResource(R.string.diagnostics_island_ok)
                },
                style = MiuixTheme.textStyles.body2,
                // 会被拦是「能跑但打了折扣」，用警告色；判断不了不是毛病，不上色
                color = diagnosticColor(
                    if (blocked == true) DiagnosticLevel.Warn else DiagnosticLevel.Neutral,
                ),
            )
        }
    }
}

/**
 * 规则库体检：条数、重复项、静态体检问题。
 *
 * 重复项以前只能在规则页筛出来再点清理，这里直接给结论和出口。
 */
@Composable
internal fun RuleAuditCard(
    ruleCount: Int,
    duplicateExtras: Set<String>,
    auditIssues: List<RuleAuditIssue>,
    onDisableDuplicates: () -> Unit,
    onDeleteDuplicates: () -> Unit,
) {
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
                color = diagnosticColor(
                    if (duplicateExtras.isEmpty()) DiagnosticLevel.Neutral else DiagnosticLevel.Warn,
                ),
            )
            if (duplicateExtras.isNotEmpty()) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    TextButton(
                        text = stringResource(R.string.rule_duplicate_disable),
                        onClick = onDisableDuplicates,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = stringResource(R.string.rule_duplicate_delete),
                        onClick = onDeleteDuplicates,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.textButtonColors(color = StatusColors.Danger),
                    )
                }
            }
            // 静态体检的结论按条铺开：这类问题改法各不相同，汇总成一句「有 3 个问题」没用
            if (auditIssues.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.diagnostics_audit_summary, auditIssues.size),
                    style = MiuixTheme.textStyles.body2,
                    color = diagnosticColor(DiagnosticLevel.Warn),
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

/**
 * 点链接拦截到底有没有在跑。
 *
 * 这个功能的判定发生在 system_server 里，App 这边看不到过程，只能看结果：
 * 开关开着、名单也选了，点链接却照旧由原 App 打开——到底哪一步断了？
 * 落点（[io.github.hypercopy.clipboard.handling.LinkInterceptActivity]）会记一行时间，
 * 于是「这一行有没有时间」就够了：有时间 = hook 在跑，没时间 = hook 没装上或没勾选模块。
 */
@Composable
internal fun LinkInterceptCard() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(false) }
    var packageCount by remember { mutableStateOf(0) }
    var exclusionCount by remember { mutableStateOf(0) }
    // hook 手上的那份配置：没回执 = 没收到，数字对不上 = 收到的是旧的一份
    var ack by remember { mutableStateOf<LinkInterceptAck.Snapshot?>(null) }
    var event by remember { mutableStateOf<LinkInterceptProbe.Event?>(null) }
    var attempts by remember { mutableStateOf<List<LinkInterceptProbe.Attempt>>(emptyList()) }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(tick) {
        val settings = SettingsRepository(context)
        enabled = runCatching { settings.readLinkInterceptEnabled() }.getOrDefault(false)
        packageCount = runCatching { settings.readLinkInterceptPackages().size }.getOrDefault(0)
        exclusionCount = runCatching {
            settings.readLinkInterceptExclusions().values.sumOf { it.size }
        }.getOrDefault(0)
        ack = LinkInterceptAck.read(context)
        event = LinkInterceptProbe.read(context)
        attempts = LinkInterceptProbe.readAttempts(context)
    }
    Card {
        Column(
            modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
            verticalArrangement = Arrangement.spacedBy(SpacingXs),
        ) {
            Text(
                text = stringResource(R.string.diagnostics_link_probe),
                style = MiuixTheme.textStyles.headline1,
            )
            Text(
                text = when {
                    !enabled -> stringResource(R.string.diagnostics_link_off)
                    packageCount == 0 -> stringResource(R.string.diagnostics_link_no_apps)
                    else -> stringResource(R.string.diagnostics_link_apps, packageCount)
                },
                style = MiuixTheme.textStyles.body2,
                // 开着却没选应用，和没开没区别：这不是「正常」也不是「坏了」，单独标一档
                color = diagnosticColor(
                    when {
                        !enabled -> DiagnosticLevel.Neutral
                        packageCount == 0 -> DiagnosticLevel.Warn
                        else -> DiagnosticLevel.Neutral
                    },
                ),
            )
            Text(
                text = event?.let {
                    stringResource(R.string.diagnostics_link_last, linkEventText(it))
                } ?: stringResource(R.string.diagnostics_link_never),
                style = MiuixTheme.textStyles.body2,
                color = diagnosticColor(
                    if (event == null && enabled && packageCount > 0) {
                        DiagnosticLevel.Warn
                    } else {
                        DiagnosticLevel.Neutral
                    },
                ),
            )
            if (attempts.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.diagnostics_link_attempts_title),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                attempts.take(3).forEach { attempt ->
                    val tone = diagnosticColor(
                        if (attempt.verdict == LinkProbeVerdict.OK) {
                            DiagnosticLevel.Neutral
                        } else {
                            DiagnosticLevel.Warn
                        },
                    )
                    // 站点和来源都在才有得排除：排除项是「这个 App 里这个站」，缺一头写不进去
                    if (attempt.host.isBlank() || attempt.source.isBlank()) {
                        Text(text = linkAttemptText(attempt), style = MiuixTheme.textStyles.body2, color = tone)
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = linkAttemptText(attempt),
                                style = MiuixTheme.textStyles.body2,
                                color = tone,
                                modifier = Modifier.weight(1f),
                            )
                            // 看到误拦就地排掉，不用记住域名再跑去设置页手打一遍
                            TextButton(
                                text = stringResource(R.string.diagnostics_link_exclude),
                                onClick = {
                                    val host = attempt.host
                                    val source = attempt.source
                                    scope.launch {
                                        withContext(Dispatchers.IO) {
                                            val repository = SettingsRepository(context)
                                            val updated =
                                                repository.readLinkInterceptExclusions().toMutableMap()
                                            updated[source] =
                                                (updated[source].orEmpty() + host).distinct()
                                            repository.persistLinkInterceptExclusions(updated)
                                        }
                                        // 落盘即推给 hook，不然要等下一次冷启动才生效
                                        LinkInterceptSync.sync(context)
                                        context.toast(
                                            context.getString(
                                                R.string.diagnostics_link_excluded,
                                                host,
                                                source,
                                            ),
                                        )
                                        tick++
                                    }
                                },
                            )
                        }
                    }
                }
            }
            // 回执行：把「推了但没人接」和「接住了只是还没点过链接」分开。
            // 没收到过就直说没收到——那是可执行的结论（去勾模块 / 重启），不是缺数据。
            val snapshot = ack
            val ackStale = snapshot != null && (
                snapshot.enabled != enabled ||
                    snapshot.packages != packageCount ||
                    snapshot.exclusions != exclusionCount
                )
            Text(
                text = if (snapshot == null) {
                    stringResource(R.string.diagnostics_link_ack_missing)
                } else {
                    stringResource(
                        R.string.diagnostics_link_ack,
                        AppTimeText.stampSeconds(snapshot.at),
                        stringResource(
                            if (snapshot.enabled) {
                                R.string.diagnostics_link_ack_on
                            } else {
                                R.string.diagnostics_link_ack_off
                            },
                        ),
                        stringResource(
                            R.string.diagnostics_link_ack_detail,
                            snapshot.packages,
                            snapshot.exclusions,
                        ),
                    )
                },
                style = MiuixTheme.textStyles.body2,
                color = diagnosticColor(
                    when {
                        snapshot == null -> if (enabled && packageCount > 0) {
                            DiagnosticLevel.Warn
                        } else {
                            DiagnosticLevel.Neutral
                        }
                        ackStale -> DiagnosticLevel.Warn
                        else -> DiagnosticLevel.Neutral
                    },
                ),
            )
            if (ackStale) {
                Text(
                    text = stringResource(R.string.diagnostics_link_ack_stale),
                    style = MiuixTheme.textStyles.body2,
                    color = diagnosticColor(DiagnosticLevel.Warn),
                )
            }
            Text(
                text = stringResource(R.string.diagnostics_link_hint),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = stringResource(R.string.link_intercept_apps),
                    onClick = {
                        context.startActivity(
                            PackageToggleActivity.intent(
                                context,
                                PackageToggleActivity.Mode.LinkIntercept,
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                        // 从名单页回来时名单可能变了，回来先按旧值显示也没关系：点刷新就对上
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.diagnostics_chain_refresh),
                    onClick = { tick++ },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * 验证码填入的现场：开着没有、上一次填成了没有、没成是什么原因。
 *
 * 这张卡也是「不依赖无障碍」的凭证——焦点信息取自系统输入法服务，
 * 不存在「无障碍服务掉了、界面还以为一切正常」这种情况。
 */
@Composable
internal fun SmsFillCard() {
    val context = LocalContext.current.applicationContext
    var enabled by remember { mutableStateOf(false) }
    var submit by remember { mutableStateOf(false) }
    var at by remember { mutableStateOf(0L) }
    var reason by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(tick) {
        val settings = SettingsRepository(context)
        enabled = runCatching { settings.readSmsCodeAutoFill() }.getOrDefault(false)
        submit = runCatching { settings.readSmsCodeAutoSubmit() }.getOrDefault(false)
        at = SmsCodeFillProbe.lastAt(context)
        reason = SmsCodeFillProbe.lastReason(context)
    }
    Card {
        Column(
            modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
            verticalArrangement = Arrangement.spacedBy(SpacingXs),
        ) {
            Text(
                text = stringResource(R.string.diagnostics_fill_probe),
                style = MiuixTheme.textStyles.headline1,
            )
            Text(
                text = stringResource(
                    if (enabled) R.string.diagnostics_fill_on else R.string.diagnostics_fill_off,
                ),
                style = MiuixTheme.textStyles.body2,
                color = diagnosticColor(DiagnosticLevel.Neutral),
            )
            if (enabled) {
                Text(
                    text = stringResource(
                        if (submit) {
                            R.string.diagnostics_fill_submit
                        } else {
                            R.string.diagnostics_fill_no_submit
                        },
                    ),
                    style = MiuixTheme.textStyles.body2,
                    color = diagnosticColor(DiagnosticLevel.Neutral),
                )
            }
            Text(
                text = if (at <= 0L) {
                    stringResource(R.string.diagnostics_fill_never)
                } else {
                    stringResource(
                        R.string.diagnostics_fill_last,
                        AppTimeText.stampSeconds(at),
                        fillReasonText(reason),
                    )
                },
                style = MiuixTheme.textStyles.body2,
                // 填过但没成功才值得标黄：从没填过只是「还没用上」，不是毛病
                color = diagnosticColor(
                    if (at > 0L && !SmsCodeFillProbe.isSuccess(reason)) {
                        DiagnosticLevel.Warn
                    } else {
                        DiagnosticLevel.Neutral
                    },
                ),
            )
            Text(
                text = stringResource(R.string.diagnostics_fill_hint),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = stringResource(R.string.diagnostics_fill_refresh),
                    onClick = { tick++ },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** 原因码 → 文案资源。码是 hook 侧写回来的内部标记，换语言不影响判定。 */
internal fun fillReasonRes(reason: String): Int = when (reason) {
    Config.INJECT_REASON_OK -> R.string.diagnostics_fill_reason_ok
    Config.INJECT_REASON_SUBMITTED -> R.string.diagnostics_fill_reason_submitted
    Config.INJECT_REASON_NO_FOCUS -> R.string.diagnostics_fill_reason_no_focus
    Config.INJECT_REASON_SMS_FOREGROUND -> R.string.diagnostics_fill_reason_sms_foreground
    Config.INJECT_REASON_BLOCKED_APP -> R.string.diagnostics_fill_reason_blocked_app
    Config.INJECT_REASON_EMPTY -> R.string.diagnostics_fill_reason_empty
    Config.INJECT_REASON_FAILED -> R.string.diagnostics_fill_reason_failed
    else -> R.string.diagnostics_fill_reason_unknown
}

@Composable
private fun fillReasonText(reason: String): String = stringResource(fillReasonRes(reason))

/**
 * IMAP 检查结果 → 文案资源。和邮箱验证码页用的是同一套说法，报告里不能另起一套，
 * 否则用户在页面上看到「授权失败」，贴出去的报告却写着「未配置」，两边对不上。
 */
internal fun mailStatusRes(status: String): Int = when (status) {
    Config.MAIL_STATUS_OK -> R.string.mail_code_progress_status_ok
    Config.MAIL_STATUS_AUTH -> R.string.mail_code_progress_status_auth
    Config.MAIL_STATUS_NETWORK -> R.string.mail_code_progress_status_network
    else -> R.string.mail_code_progress_status_none
}

/** 最近一次接管的显示：时间 · 来源 App · 站点。来源和站点缺哪个少哪个。 */
private fun linkEventText(event: LinkInterceptProbe.Event): String = buildString {
    append(AppTimeText.stampSeconds(event.at))
    if (event.source.isNotBlank()) append(" · ").append(event.source)
    if (event.host.isNotBlank()) append(" · ").append(event.host)
}

/**
 * 一条判定：时间 · 结论 · 来源 · 站点。
 *
 * 结论在最前，因为用户唯一关心的是「卡在哪一步」。
 */
@Composable
private fun linkAttemptText(attempt: LinkInterceptProbe.Attempt): String {
    val parts = ArrayList<String>(4)
    if (attempt.at > 0L) parts.add(AppTimeText.stampSeconds(attempt.at))
    parts.add(linkVerdictText(attempt.verdict))
    if (attempt.source.isNotBlank()) parts.add(attempt.source)
    if (attempt.host.isNotBlank()) parts.add(attempt.host)
    return parts.joinToString(" · ")
}

@Composable
private fun linkVerdictText(verdict: String): String = stringResource(
    when (verdict) {
        LinkProbeVerdict.OK -> R.string.diagnostics_link_verdict_ok
        LinkProbeVerdict.NO_RULE -> R.string.diagnostics_link_verdict_no_rule
        LinkProbeVerdict.EXCLUDED -> R.string.diagnostics_link_verdict_excluded
        LinkProbeVerdict.POLICY -> R.string.diagnostics_link_verdict_policy
        else -> R.string.diagnostics_link_verdict_unknown
    },
)

/** 命中次数只增不减，用久了排序就被几条老规则占住；给一个清零出口。 */
@Composable
internal fun ResetUsageCard(usageTotal: Int, onReset: () -> Unit) {
    Card {
        SettingsActionWithArrow(
            icon = MiuixIcons.Refresh,
            title = stringResource(R.string.diagnostics_reset_usage),
            summary = stringResource(R.string.diagnostics_reset_usage_summary, usageTotal),
            onClick = onReset,
        )
    }
}

@Composable
internal fun HintLine(text: String) {
    Text(
        text = text,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

/** 静态体检的预览条数：卡片里铺三条足够定位，再多就该去规则页逐条改了。 */
private const val AUDIT_PREVIEW_LIMIT = 3

/**
 * 诊断结论的轻重。只用来决定这行字要不要上色，不参与任何判定。
 *
 * 诊断页里「结论」和「细节」是两种东西：结论要一眼看出有没有毛病，细节（每条静态问题、
 * 每一行提示）保持中性即可。以前四张卡的结论行全是 `onSurfaceVariantSummary`，
 * 而剪贴板链路那张卡早就把失败标成了 `StatusColors.Danger`——同一页两套表达，
 * 用户扫一眼分不出「正常」和「没接管」。
 */
internal enum class DiagnosticLevel { Neutral, Warn, Bad }

/** 结论行的颜色：中性 / 要注意 / 出问题。12sp 正文用 Text 那组深色，别用图标色压倒白底。 */
@Composable
internal fun diagnosticColor(level: DiagnosticLevel): Color = when (level) {
    DiagnosticLevel.Neutral -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    DiagnosticLevel.Warn -> StatusColors.WarningText
    DiagnosticLevel.Bad -> StatusColors.Danger
}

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

internal val DiagnosticsMargin = PaddingValues(horizontal = CardInnerPadding, vertical = CardInnerPadding)

