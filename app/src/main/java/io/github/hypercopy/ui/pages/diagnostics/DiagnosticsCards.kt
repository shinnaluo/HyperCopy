package io.github.hypercopy.ui.pages.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleAuditIssue
import io.github.hypercopy.data.rules.RuleAuditKind
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.sms.SmsCodeNotifier
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.StatusColors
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
    val tapMenu: Boolean = false,
    val stripTracking: Boolean = false,
    val systemLinkHandling: Boolean = false,
    val smsKeywords: String = "",
    val smsPattern: String = "",
    val systemLinkUserId: Int = 0,
)

internal fun readDiagnosticsConfig(settings: SettingsRepository): DiagnosticsConfig = DiagnosticsConfig(
    usageOrdering = runCatching { settings.readUsageOrdering() }.getOrDefault(false),
    tapMenu = runCatching { settings.readTapMenu() }.getOrDefault(false),
    stripTracking = runCatching { settings.readStripTrackingParams() }.getOrDefault(false),
    systemLinkHandling = runCatching { settings.readSystemLinkHandling() }.getOrDefault(false),
    smsKeywords = runCatching { settings.readSmsCodeKeywords() }.getOrDefault(""),
    smsPattern = runCatching { settings.readSmsCodePattern() }.getOrDefault(""),
    systemLinkUserId = runCatching { settings.readClonedAppUserId() }.getOrDefault(0),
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


/**
 * 点链接拦截到底生效没生效。
 *
 * 这条链路和剪贴板那条是分开装的：剪贴板在系统进程，点击拦截在来源应用自己的进程，
 * 所以「开关开了但没反应」最常见的原因不是模块坏了，而是那个应用没被勾进 LSPosed 作用域。
 * 这里把结论摊开写，省得去翻日志。
 */
@Composable
internal fun TapMenuCard(tapMenu: Boolean) {
    Card {
        Column(
            modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
            verticalArrangement = Arrangement.spacedBy(SpacingXs),
        ) {
            Text(
                text = stringResource(R.string.diagnostics_tap_menu),
                style = MiuixTheme.textStyles.headline1,
            )
            Text(
                text = stringResource(
                    if (tapMenu) R.string.diagnostics_tap_menu_on else R.string.diagnostics_tap_menu_off,
                ),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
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
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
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