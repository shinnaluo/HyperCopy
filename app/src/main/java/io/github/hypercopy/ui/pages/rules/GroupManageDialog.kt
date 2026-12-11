package io.github.hypercopy.ui.pages.rules

                                        editingId = group.id
                                        editingId = null
                                        editingName = group.name
                                        onRename(group.id, editingName)
                                    },
                                    },
                                    colors = ButtonDefaults.textButtonColors(textColor = StatusColors.Danger),
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                    enabled = index < groups.lastIndex,
                                    enabled = index > 0,
                                    modifier = Modifier.weight(1f),
                                    modifier = Modifier.weight(1f),
                                    modifier = Modifier.weight(1f),
                                    modifier = Modifier.weight(1f),
                                    modifier = Modifier.weight(1f),
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                    onClick = {
                                    onClick = { editingId = null },
                                    onClick = { onDelete(group.id) },
                                    onClick = { onMove(group.id, 1) },
                                    onClick = { onMove(group.id, -1) },
                                    text = stringResource(R.string.action_cancel),
                                    text = stringResource(R.string.action_delete),
                                    text = stringResource(R.string.action_save),
                                    text = stringResource(R.string.rule_group_manage_down),
                                    text = stringResource(R.string.rule_group_manage_rename),
                                    text = stringResource(R.string.rule_group_manage_up),
                                )
                                )
                                )
                                )
                                )
                                )
                                label = stringResource(R.string.rule_group_manage_rename_hint),
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                onValueChange = { editingName = it },
                                singleLine = true,
                                TextButton(
                                TextButton(
                                TextButton(
                                TextButton(
                                TextButton(
                                TextButton(
                                value = editingName,
                            )
                            }
                            }
                            Row(modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextField(
                        }
                        } else {
                        if (editingId == group.id) {
                        Text(text = group.name, style = MiuixTheme.textStyles.body1)
                    .fillMaxWidth()
                    .heightIn(max = DialogListMaxHeight)
                    .verticalScroll(rememberScrollState()),
                    }
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = SpacingXxs)) {
                }
                groups.forEachIndexed { index, group ->
                modifier = Modifier
                modifier = Modifier.fillMaxWidth().padding(top = CardInnerPadding),
                onClick = onDismiss,
                text = stringResource(R.string.action_close),
                verticalArrangement = Arrangement.spacedBy(SpacingXs),
            )
            ) {
            }
            Column(
            stringResource(R.string.rule_group_manage_empty)
            stringResource(R.string.rule_group_manage_summary, groups.size)
            TextButton(
        // 分组一多（截图里 9 个）对话框会顶到底部，「关闭」被裁掉半截。
        // 列表单独装进一个有上限的滚动区，关闭按钮永远留在下面。
        }
        } else {
        },
        Column(modifier = Modifier.fillMaxWidth()) {
        onDismissRequest = onDismiss,
        show = show,
        summary = if (groups.isEmpty()) {
        title = stringResource(R.string.rule_group_manage_title),
    ) {
    }
    groups: List<RuleGroupDef>,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit,
    onMove: (String, Int) -> Unit,
    onRename: (String, String) -> Unit,
    show: Boolean,
    var editingId by remember { mutableStateOf<String?>(null) }
    var editingName by remember { mutableStateOf("") }
    WindowDialog(
 *
 * 分组管理：改名、前后挪位、删除。
 * 以前分组只能跟着规则一起自动生成，想改个名字或者把常用的组挪到前面都没有入口；
 * 这里补的是这块，管理范围只到「当前大类」，跨大类挪动没必要。
 */
) {
/**
@Composable
}
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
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
import io.github.hypercopy.data.rules.RuleGroupDef
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.DialogListMaxHeight
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.StatusColors
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
internal fun GroupManageDialog(
