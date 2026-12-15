package io.github.hypercopy.ui.pages.rules

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.data.rules.RuleCategory
import io.github.hypercopy.R
import io.github.hypercopy.ui.activities.RuleBrowserActivity
import io.github.hypercopy.ui.activities.RuleEditorActivity
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.RuleTierHeader
import io.github.hypercopy.ui.components.RuleTocRow
import io.github.hypercopy.ui.framework.DialogListMaxHeight
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.StatusColors
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

/**
 * 规则页那三个弹窗：新建规则、首选应用（优先级）、批量删除。
 *
 * 它们原来直接写在 `RulesPage` 的一千三百行里，夹在列表和分组管理中间，翻起来要滚半天。
 * 搬出来之后弹窗只管画，数据回写全部走 `onXxx` 回调，由调用方决定改哪个仓库、要不要 toast。
 */

/** 新建规则：规则库挑一条、写链接规则、写文本规则、写直达规则。 */
@Composable
internal fun AddRuleDialog(
    show: Boolean,
    category: RulePageCategory,
    onDismiss: () -> Unit,
) {
    if (!show) return
    val context = LocalContext.current
    OverlayDialog(
        title = stringResource(R.string.action_add_rule),
        summary = stringResource(R.string.rule_add_dialog_summary),
        show = show,
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(SpacingSm)) {
            if (category == RulePageCategory.Detail || category == RulePageCategory.Link) {
                TextButton(
                    text = stringResource(R.string.rule_menu_browser),
                    onClick = {
                        onDismiss()
                        context.startActivity(Intent(context, RuleBrowserActivity::class.java))
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = stringResource(R.string.rule_menu_new_link),
                    onClick = {
                        onDismiss()
                        context.startActivity(
                            Intent(context, RuleEditorActivity::class.java)
                                .putExtra(RuleEditorActivity.EXTRA_CATEGORY, RuleCategory.Link.value),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (category == RulePageCategory.Detail) {
                TextButton(
                    text = stringResource(R.string.rule_menu_new_text),
                    onClick = {
                        onDismiss()
                        context.startActivity(
                            Intent(context, RuleEditorActivity::class.java)
                                .putExtra(RuleEditorActivity.EXTRA_CATEGORY, RuleCategory.Text.value),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = stringResource(R.string.rule_menu_new_express),
                    onClick = {
                        onDismiss()
                        context.startActivity(
                            Intent(context, RuleEditorActivity::class.java)
                                .putExtra(RuleEditorActivity.EXTRA_CATEGORY, RuleCategory.Express.value),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            TextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 首选应用：同一优先级里可能并列多个 App，点一下就把整行提到第一优先级。 */
@Composable
internal fun PriorityDialog(
    show: Boolean,
    groupName: String,
    cells: List<RuleAppCell>,
    onDismiss: () -> Unit,
    onPickCell: (RuleAppCell) -> Unit,
    onToggleCell: (RuleAppCell, Boolean) -> Unit,
    onAddVariant: () -> Unit,
    onReplaceAll: () -> Unit,
) {
    WindowDialog(
        title = stringResource(R.string.rule_priority_title),
        summary = if (groupName.isBlank()) "" else stringResource(R.string.rule_priority_summary, groupName),
        show = show,
        onDismissRequest = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpacingSm)) {
            Text(
                text = stringResource(R.string.rule_priority_hint),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = DialogListMaxHeight)) {
                var lastTier = -1
                cells.forEachIndexed { index, cell ->
                    val tier = cell.tier
                    if (tier != lastTier) {
                        lastTier = tier
                        val sameTierCount = cells.count { it.tier == tier }
                        item(key = "pri_tier_$tier") {
                            RuleTierHeader(
                                label = priorityTierLabel(tier),
                                detail = if (sameTierCount > 1) {
                                    stringResource(R.string.rule_priority_tier_candidates, sameTierCount)
                                } else {
                                    ""
                                },
                            )
                        }
                    }
                    item(key = "pri_row_${cell.rules.first().id}") {
                        RuleTocRow(
                            numberLabel = (index + 1).toString(),
                            title = cell.label,
                            supporting = if (cell.rules.size > 1) {
                                stringResource(
                                    R.string.rule_app_rules_count,
                                    cell.packageName,
                                    cell.rules.size,
                                )
                            } else {
                                cell.packageName
                            },
                            trailingLabel = if (tier == 1) {
                                stringResource(R.string.rule_priority_current)
                            } else {
                                stringResource(R.string.rule_priority_set_first)
                            },
                            trailingHighlight = tier == 1,
                            enabled = cell.rules.any { it.enabled },
                            tierIndent = (tier - 1).coerceIn(0, 3),
                            onClick = { onPickCell(cell) },
                            onLongClick = {},
                            onEnabledChange = { checked -> onToggleCell(cell, checked) },
                        )
                    }
                }
            }
            TextButton(
                text = stringResource(R.string.rule_priority_add_variant),
                onClick = onAddVariant,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
            TextButton(
                text = stringResource(R.string.rule_priority_replace_all),
                onClick = onReplaceAll,
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 批量删除的确认框：只说条数，不列具体规则。 */
@Composable
internal fun DeleteRulesDialog(
    show: Boolean,
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    WindowDialog(
        title = stringResource(R.string.rule_dialog_delete_title),
        summary = stringResource(R.string.rule_dialog_delete_summary, count),
        show = show,
        onDismissRequest = onDismiss,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(SpacingSm), modifier = Modifier.fillMaxWidth()) {
            TextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = stringResource(R.string.action_confirm),
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColors(textColor = StatusColors.Danger),
            )
        }
    }
}

/**
 * 清空规则库的确认框。
 *
 * 批量删除要先勾选、再全选，规则一多就是几步；这里给一个「一条不留」的出口，
 * 文案里写明含已停用、分组保留、事后可以再导入，避免误点后还要清数据。
 */
@Composable
internal fun ClearRulesDialog(
    show: Boolean,
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    titleRes: Int = R.string.rule_dialog_clear_title,
    summaryRes: Int = R.string.rule_dialog_clear_summary,
    confirmRes: Int = R.string.action_clear,
) {
    WindowDialog(
        title = stringResource(titleRes),
        summary = stringResource(summaryRes, count),
        show = show,
        onDismissRequest = onDismiss,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(SpacingSm), modifier = Modifier.fillMaxWidth()) {
            TextButton(
                text = stringResource(R.string.action_cancel),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = stringResource(confirmRes),
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColors(textColor = StatusColors.Danger),
            )
        }
    }
}
