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
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.HyperSearchBar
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
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.unit.Dp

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
