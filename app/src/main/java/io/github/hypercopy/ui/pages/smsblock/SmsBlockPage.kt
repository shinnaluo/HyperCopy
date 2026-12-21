package io.github.hypercopy.ui.pages.smsblock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.data.block.BlockAction
import io.github.hypercopy.data.block.BlockTarget
import io.github.hypercopy.data.block.SmsBlockConfig
import io.github.hypercopy.data.block.SmsBlockRule
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.components.SmallIconButton
import io.github.hypercopy.ui.components.SwitchAction
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ListRowVerticalPadding
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.StatusColors
import io.github.hypercopy.ui.framework.pageContentPadding
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Blocklist
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 短信拦截规则页。
 *
 * 页面只负责画和回调，改哪一条由 Activity 那边用 `SmsBlockDraft` 改完再写盘——
 * 归一、去重、校验全在数据层，界面不重复判断一遍。
 */
@Composable
fun SmsBlockPage(
    config: SmsBlockConfig,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleRule: (SmsBlockRule, Boolean) -> Unit,
    onDeleteRule: (SmsBlockRule) -> Unit,
    onAddRule: () -> Unit,
    onAddWhitelist: () -> Unit,
    onDeleteWhitelist: (String) -> Unit,
    modifier: Modifier = Modifier,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = PageBottomInset,
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = pageContentPadding(top = topContentPadding, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(SpacingMd),
    ) {
        item {
            Card {
                SwitchAction(
                    icon = MiuixIcons.Blocklist,
                    title = stringResource(R.string.sms_block_enabled),
                    summary = stringResource(R.string.sms_block_enabled_summary),
                    checked = config.enabled,
                    onCheckedChange = { onToggleEnabled(!config.enabled) },
                )
                Hint(
                    text = stringResource(R.string.sms_block_priority_hint),
                )
            }
        }

        item { GroupHeader(topPadding = 0.dp, text = stringResource(R.string.sms_block_section_rules)) }
        item {
            Card {
                if (config.rules.isEmpty()) {
                    Hint(stringResource(R.string.sms_block_rules_empty))
                } else {
                    config.rules.forEach { rule ->
                        RuleRow(
                            rule = rule,
                            onToggle = { onToggleRule(rule, it) },
                            onDelete = { onDeleteRule(rule) },
                        )
                    }
                }
                SettingsRow(
                    icon = MiuixIcons.Add,
                    title = stringResource(R.string.sms_block_add_rule),
                    summary = stringResource(R.string.sms_block_add_rule_summary),
                    onClick = onAddRule,
                )
            }
        }

        item { GroupHeader(topPadding = 0.dp, text = stringResource(R.string.sms_block_section_whitelist)) }
        item {
            Card {
                if (config.whitelist.isEmpty()) {
                    Hint(stringResource(R.string.sms_block_whitelist_empty))
                } else {
                    config.whitelist.forEach { entry ->
                        SettingsRow(
                            title = entry,
                            summary = stringResource(R.string.sms_block_whitelist_row_summary),
                            trailing = {
                                SmallIconButton(
                                    icon = MiuixIcons.Delete,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = StatusColors.Danger,
                                    onClick = { onDeleteWhitelist(entry) },
                                )
                            },
                        )
                    }
                }
                SettingsRow(
                    icon = MiuixIcons.Add,
                    title = stringResource(R.string.sms_block_add_whitelist),
                    summary = stringResource(R.string.sms_block_add_whitelist_summary),
                    onClick = onAddWhitelist,
                )
            }
        }
    }
}

@Composable
private fun RuleRow(rule: SmsBlockRule, onToggle: (Boolean) -> Unit, onDelete: () -> Unit) {
    SettingsRow(
        title = rule.pattern,
        summary = ruleSummary(rule),
        trailing = {
            SmallIconButton(
                icon = MiuixIcons.Delete,
                contentDescription = stringResource(R.string.action_delete),
                tint = StatusColors.Danger,
                onClick = onDelete,
            )
            Switch(checked = rule.enabled, onCheckedChange = onToggle)
        },
    )
}

/** 「号段 · 直接拦下」这种一行说清是什么、拦到什么程度。 */
@Composable
private fun ruleSummary(rule: SmsBlockRule): String {
    val target = when (rule.target) {
        BlockTarget.Sender -> stringResource(R.string.sms_block_target_sender)
        BlockTarget.Segment -> stringResource(R.string.sms_block_target_segment)
        BlockTarget.SenderRegex -> stringResource(R.string.sms_block_target_sender_regex)
        BlockTarget.ContentRegex -> stringResource(R.string.sms_block_target_content_regex)
    }
    val action = when (rule.action) {
        BlockAction.Record -> stringResource(R.string.sms_block_action_record)
        BlockAction.Skip -> stringResource(R.string.sms_block_action_skip)
    }
    return stringResource(R.string.sms_block_rule_summary, target, action)
}

@Composable
private fun Hint(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CardInnerPadding, vertical = ListRowVerticalPadding),
        verticalArrangement = Arrangement.spacedBy(SpacingSm),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}
