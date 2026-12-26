package io.github.hypercopy.ui.pages.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.data.rules.DiagnosticsReport
import io.github.hypercopy.data.rules.RuleDiagnosis
import io.github.hypercopy.data.rules.RuleVerdict
import io.github.hypercopy.data.rules.stripTrackingParams
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.isPermissionGranted
import io.github.hypercopy.ui.framework.toast
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 诊断页里「结果卡」与「逐条判定」两块。
 *
 * 页面本身只管输入、搜索和「显示全部」；一条判定该长什么样（命中、被前面抢、
 * 目标缺失、重复、已停用）全在这里。原来它们挤在页面同一份文件里，595 行里占了一半。
 */
@Composable
internal fun ResultCard(
    report: DiagnosticsReport,
    stripTracking: Boolean,
    ruleCount: Int = 0,
    auditIssueCount: Int = 0,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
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
                // 这份报告要读两整份 JSON（拦截配置、事件记录）外加一串 prefs，点一下按钮
                // 在主线程上做完就是一次可感的卡顿，所以整段挪到 IO 上算，算完再贴出去。
                val reportText: suspend () -> String = {
                    withContext(Dispatchers.IO) {
                        // 报告要能自己说明环境：点链接拦截开没开、名单几个、最近接管的时间
                        val settings = io.github.hypercopy.data.settings.SettingsRepository(context)
                        val linkOn = runCatching { settings.readLinkInterceptEnabled() }.getOrDefault(false)
                        val linkApps = runCatching { settings.readLinkInterceptPackages().size }.getOrDefault(0)
                        val linkExclusions = runCatching {
                            settings.readLinkInterceptExclusions().values.sumOf { it.size }
                        }.getOrDefault(0)
                        val linkLast = io.github.hypercopy.link.LinkInterceptProbe.read(context)?.at ?: 0L
                        // 带上 hook 的回执：报告里若只写「开着、几个应用、从没接管过」，
                        // 「还没点过链接」和「hook 压根没收到配置」抄出来是同一句话
                        val linkAck = io.github.hypercopy.link.LinkInterceptAck.read(context)
                        // 拦截会掐断验证码提取：开关状态、规则条数、最近一次拦下的时间，报告要说得清
                        val blockConfig = runCatching {
                            io.github.hypercopy.data.block.SmsBlockRepository(context).read()
                        }.getOrNull()
                        val blockLastAt = runCatching {
                            io.github.hypercopy.data.events.EventLogRepository.read(context)
                                .firstOrNull { it.kind == io.github.hypercopy.data.events.EventKind.Block }
                                ?.at ?: 0L
                        }.getOrDefault(0L)
                        val fillOn = runCatching { settings.readSmsCodeAutoFill() }.getOrDefault(false)
                        val fillSubmit = runCatching { settings.readSmsCodeAutoSubmit() }.getOrDefault(false)
                        val fillAt = io.github.hypercopy.sms.SmsCodeFillProbe.lastAt(context)
                        val fillReason = io.github.hypercopy.sms.SmsCodeFillProbe.lastReason(context)
                        // 邮件取码是第三条通道：开没开、IMAP 配没配齐、上一轮检查是通还是授权失败，
                        // 报告里各带一句，省得对方只能猜「是不是邮箱那条没生效」
                        val mailOn = runCatching { settings.readMailCodeEnabled() }.getOrDefault(false)
                        val mailImap = runCatching { settings.hasMailImapAccount() }.getOrDefault(false)
                        val mailStatus = runCatching { settings.readMailStatus() }
                            .getOrDefault(io.github.hypercopy.Config.MAIL_STATUS_NONE)
                        val mailStatusAt = runCatching { settings.readMailStatusAt() }.getOrDefault(0L)
                        // 短信提取的总开关和短信权限：关着或没授权时，拦截/填入/规则库全都无关，
                        // 报告第一句就该是这件事
                        val smsOn = runCatching { settings.readSmsCodeEnabled() }.getOrDefault(false)
                        val smsPermission = runCatching {
                            isPermissionGranted(context, android.Manifest.permission.RECEIVE_SMS)
                        }.getOrDefault(false)
                        buildReportText(
                            context = context,
                            report = report,
                            ruleCount = ruleCount,
                            auditIssueCount = auditIssueCount,
                            linkInterceptEnabled = linkOn,
                            linkInterceptApps = linkApps,
                            linkInterceptExclusions = linkExclusions,
                            linkInterceptLastAt = linkLast,
                            linkAckAt = linkAck?.at ?: 0L,
                            linkAckEnabled = linkAck?.enabled ?: false,
                            linkAckPackages = linkAck?.packages ?: 0,
                            linkAckExclusions = linkAck?.exclusions ?: 0,
                            smsBlockEnabled = blockConfig?.enabled ?: false,
                            smsBlockRules = blockConfig?.rules?.size ?: 0,
                            smsBlockLastAt = blockLastAt,
                            fillEnabled = fillOn,
                            fillSubmit = fillSubmit,
                            fillAt = fillAt,
                            fillReason = fillReason,
                            mailCodeEnabled = mailOn,
                            mailImapConfigured = mailImap,
                            mailStatus = mailStatus,
                            mailStatusAt = mailStatusAt,
                            smsCodeEnabled = smsOn,
                            smsPermissionGranted = smsPermission,
                        )
                    }
                }
                TextButton(
                    text = stringResource(R.string.diagnostics_share_report),
                    onClick = {
                        scope.launch {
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
                        }
                    },
                )
                TextButton(
                    text = stringResource(R.string.diagnostics_copy_report),
                    onClick = {
                        scope.launch {
                            // 写和校验都留在主线程：后台进程读剪贴板一律拿到 null，
                            // 挪到 IO 上校验会必然失败
                            val copied = AppClipboard.copyVerified(context, reportText())
                            context.toast(
                                context.getString(
                                    if (copied) R.string.action_copied else R.string.clipboard_copy_failed,
                                ),
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun DiagnosisItemCard(item: RuleDiagnosis) {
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
internal fun verdictLabel(item: RuleDiagnosis): String = stringResource(verdictRes(item.verdict))

internal fun verdictRes(verdict: RuleVerdict): Int = when (verdict) {
    RuleVerdict.Matched -> R.string.diagnostics_verdict_matched
    RuleVerdict.Disabled -> R.string.diagnostics_verdict_disabled
    RuleVerdict.TriggerMiss -> R.string.diagnostics_verdict_trigger_miss
    RuleVerdict.ExtractMiss -> R.string.diagnostics_verdict_extract_miss
    RuleVerdict.TargetMissing -> R.string.diagnostics_verdict_target_missing
}
