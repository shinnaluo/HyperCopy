package io.github.hypercopy.ui.pages.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.DefaultRuleGroups
import io.github.hypercopy.data.rules.RuleGroupDef
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.DialogListMaxHeight
import io.github.hypercopy.ui.framework.StatusColors
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

/**
 * 分组管理：改名、前后挪位、删除。
 *
 * 以前分组只能跟着规则一起自动生成，想改个名字或者把常用的组挪到前面都没有入口；
 * 这里补的是这块，管理范围只到「当前大类」，跨大类挪动没必要。
 */
@Composable
internal fun GroupManageDialog(
    show: Boolean,
    groups: List<RuleGroupDef>,
    onDismiss: () -> Unit,
    onRename: (String, String) -> Unit,
    onMove: (String, Int) -> Unit,
    onDelete: (String) -> Unit,
) {
    var editingId by remember { mutableStateOf<String?>(null) }
    var editingName by remember { mutableStateOf("") }

    WindowDialog(
        title = stringResource(R.string.rule_group_manage_title),
        summary = if (groups.isEmpty()) {
            stringResource(R.string.rule_group_manage_empty)
        } else {
            stringResource(R.string.rule_group_manage_summary, groups.size)
        },
        show = show,
        onDismissRequest = onDismiss,
    ) {
        // 分组一多（截图里 9 个）对话框会顶到底部，「关闭」被裁掉半截。
        // 列表单独装进一个有上限的滚动区，关闭按钮永远留在下面。
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = DialogListMaxHeight)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(SpacingXs),
            ) {
                groups.forEachIndexed { index, group ->
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(text = group.name, style = MiuixTheme.textStyles.body1)
                        if (editingId == group.id) {
                            TextField(
                                value = editingName,
                                onValueChange = { editingName = it },
                                label = stringResource(R.string.rule_group_manage_rename_hint),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            )
                            Row(modifier = Modifier.fillMaxWidth()) {
                                TextButton(
                                    text = stringResource(R.string.action_cancel),
                                    onClick = { editingId = null },
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = stringResource(R.string.action_save),
                                    onClick = {
                                        onRename(group.id, editingName)
                                        editingId = null
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                )
                            }
                        } else {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    text = stringResource(R.string.rule_group_manage_rename),
                                    onClick = {
                                        editingId = group.id
                                        editingName = group.name
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = stringResource(R.string.rule_group_manage_up),
                                    onClick = { onMove(group.id, -1) },
                                    enabled = index > 0,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = stringResource(R.string.rule_group_manage_down),
                                    onClick = { onMove(group.id, 1) },
                                    enabled = index < groups.lastIndex,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = stringResource(R.string.action_delete),
                                    onClick = { onDelete(group.id) },
                                    // 「其他」是兜底分组：没挂组的规则全靠它归堆，删掉这些规则就无处可放，
                                    // 读配置时还会自动补回来（点了等于没反应）。所以这一条不给按。
                                    enabled = group.id != DefaultRuleGroups.UNGROUPED,
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.textButtonColors(textColor = StatusColors.Danger),
                                )
                            }
                        }
                    }
                }
            }
            TextButton(
                text = stringResource(R.string.action_close),
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().padding(top = CardInnerPadding),
            )
        }
    }
}
