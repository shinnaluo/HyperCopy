package io.github.hypercopy.ui.pages.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.App
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleAuditIssue
import io.github.hypercopy.data.rules.RuleAuditKind
import io.github.hypercopy.data.settings.CopyDirectStatus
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

/**
 * 复制直达挂上没有。
 *
 * 这个模式没有自己的通知、也没有自己的界面：气泡是系统弹的，模块只在 `com.xiaomi.aicr`
 * 进程里改「打开哪个 App」。所以 hook 没挂上时，用户看到的现象是「一切如常」——
 * 气泡照出、只是跳的还是系统选的 App，最难自查的一种失败。
 *
 * 这里直接显示 hook 侧写回来的原文：`ok:<类名>` 是挂上了，`未找到 …` / `hook 失败 …` 是没挂上，
 * 空则是连状态都没写回来（多半是作用域没勾，或那个进程没被注入）。
 */
@Composable
internal fun CopyDirectCard() {
    Card {
        Column(
            modifier = Modifier.fillMaxWidth().padding(DiagnosticsMargin),
            verticalArrangement = Arrangement.spacedBy(SpacingXs),
        ) {
            Text(
                text = stringResource(R.string.diagnostics_copy_direct),
                style = MiuixTheme.textStyles.headline1,
            )
            // 三种情况必须分开说：写得不一样，用户才知道该去动哪里。
            // 「服务没连上」是这一页自己读不到东西，跟 hook 有没有挂上无关——
            // 以前这两种都落到「没接管」那句上，于是连 LSPosed 都没连上的时候，
            // 页面也在教用户「去 LSPosed 里勾上小米澎湃 AI 引擎」，指错了地方。
            val service = App.xposedService
            val state = CopyDirectStatus.state(service)?.takeIf { it.isNotBlank() }
            Text(
                text = when {
                    state != null -> stringResource(R.string.diagnostics_copy_direct_state, state)
                    service == null -> stringResource(R.string.diagnostics_copy_direct_disconnected)
                    else -> stringResource(R.string.diagnostics_copy_direct_none)
                },
                style = MiuixTheme.textStyles.body2,
                // 只有「确认没接管」才是问题；「读不到状态」是这一页自己没连上，不吓人
                color = diagnosticColor(
                    if (state == null && service != null) DiagnosticLevel.Bad else DiagnosticLevel.Neutral,
                ),
            )
            // 「挂上了」和「系统真的走这条路」是两件事。只显示前者的后果是：状态写着 ok、
            // 气泡却一动不动，用户和我们都没法判断是没注入还是注入了没被调用。
            CopyDirectStatus.called(service)?.let { called ->
                Text(
                    text = stringResource(R.string.diagnostics_copy_direct_call, called),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}
