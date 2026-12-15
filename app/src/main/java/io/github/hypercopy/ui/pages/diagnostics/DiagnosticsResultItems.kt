package io.github.hypercopy.ui.pages.diagnostics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.DiagnosticsReport
import io.github.hypercopy.data.rules.RuleDiagnosis
import io.github.hypercopy.data.rules.stripTrackingParams
import io.github.hypercopy.ui.framework.SpacingXs
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 诊断结果那一段列表：结果卡、系统链接/去参提示、逐条判定、「显示全部」。
 *
 * 抽出来只为把 `DiagnosticsPage` 收窄：上面是输入与体检状态，这里只管把 [report] 摊开，
 * 两边靠参数衔接，不再共用一层作用域。
 */
internal fun LazyListScope.diagnosticsResultItems(
    report: DiagnosticsReport?,
    visibleItems: List<RuleDiagnosis>,
    showAll: Boolean,
    onToggleShowAll: () -> Unit,
    stripTracking: Boolean,
    systemLinkHandling: Boolean,
    ruleCount: Int,
    auditIssueCount: Int,
) {
    val current = report
    // 空态提示已经在输入框下面了，这里只负责不再往下画结果卡
    if (current == null) return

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
        return
    }

    item {
        ResultCard(
            report = current,
            stripTracking = stripTracking,
            ruleCount = ruleCount,
            auditIssueCount = auditIssueCount,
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
                    .clickable { onToggleShowAll() },
            )
        }
    }
}
