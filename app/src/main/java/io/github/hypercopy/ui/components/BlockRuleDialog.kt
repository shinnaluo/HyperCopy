package io.github.hypercopy.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.data.block.BlockAction
import io.github.hypercopy.data.block.BlockTarget
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.window.WindowDialog

/**
 * 新增一条拦截规则的弹窗：比对方式 + 内容 + 命中后怎么办。
 *
 * 三件事都在一个弹窗里选完，不跳第二个页面——规则就一行，跳页反而更慢。
 * 每次打开都重置回默认值（号段 + 直接拦下），避免把上一次的输入带进来。
 */
@Composable
internal fun BlockRuleDialog(
    show: Boolean,
    onDismissRequest: () -> Unit,
    onSave: (BlockTarget, String, BlockAction) -> Unit,
) {
    if (!show) return
    var target by remember(show) { mutableStateOf(BlockTarget.Segment) }
    var pattern by remember(show) { mutableStateOf("") }
    var action by remember(show) { mutableStateOf(BlockAction.Skip) }

    WindowDialog(
        title = stringResource(R.string.sms_block_add_rule),
        summary = stringResource(R.string.sms_block_add_rule_summary),
        show = show,
        onDismissRequest = onDismissRequest,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpacingMd)) {
            // 四个中文标签挤一行在 360dp 上会各自缩成一两个字，分两行摆
            BlockTarget.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(SpacingSm), modifier = Modifier.fillMaxWidth()) {
                    pair.forEach { entry ->
                        TextButton(
                            text = stringResource(entry.labelRes),
                            onClick = { target = entry },
                            modifier = Modifier.weight(1f),
                            colors = if (entry == target) {
                                ButtonDefaults.textButtonColorsPrimary()
                            } else {
                                ButtonDefaults.textButtonColors()
                            },
                        )
                    }
                }
            }
            TextField(
                value = pattern,
                onValueChange = { pattern = it },
                label = stringResource(target.hintRes),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(SpacingSm), modifier = Modifier.fillMaxWidth()) {
                BlockAction.entries.forEach { entry ->
                    TextButton(
                        text = stringResource(entry.labelRes),
                        onClick = { action = entry },
                        modifier = Modifier.weight(1f),
                        colors = if (entry == action) {
                            ButtonDefaults.textButtonColorsPrimary()
                        } else {
                            ButtonDefaults.textButtonColors()
                        },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(SpacingSm), modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismissRequest,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.action_save),
                    onClick = { onSave(target, pattern, action) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}

private val BlockTarget.labelRes: Int
    get() = when (this) {
        BlockTarget.Sender -> R.string.sms_block_target_sender
        BlockTarget.Segment -> R.string.sms_block_target_segment
        BlockTarget.SenderRegex -> R.string.sms_block_target_sender_regex
        BlockTarget.ContentRegex -> R.string.sms_block_target_content_regex
    }

/** 输入框的提示语随比对方式变：号码写号码、正则写正则，填错方向一眼能看出来。 */
private val BlockTarget.hintRes: Int
    get() = when (this) {
        BlockTarget.Sender -> R.string.sms_block_hint_sender
        BlockTarget.Segment -> R.string.sms_block_hint_segment
        BlockTarget.SenderRegex -> R.string.sms_block_hint_sender_regex
        BlockTarget.ContentRegex -> R.string.sms_block_hint_content_regex
    }

private val BlockAction.labelRes: Int
    get() = when (this) {
        BlockAction.Record -> R.string.sms_block_action_record
        BlockAction.Skip -> R.string.sms_block_action_skip
    }
