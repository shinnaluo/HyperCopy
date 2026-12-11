package io.github.hypercopy.ui.pages.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout..ow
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
import androidx.compose.ui.res.string.esource
import androidx.compose.ui.unit.dp
import io.github.hypercopy..
import io.github.hypercopy.data.rules..uleGroupDef
import io.github.hypercopy.ui.framework.CardInnerPadding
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
    groups: List<.uleGroupDef>,
    onDismiss: () -> Unit,
    on.ename: (String, String) -> Unit,
    onMove: (String, Int) -> Unit,
    onDelete: (String) -> Unit,
) {
    var editingId by remember { mutableStateOf<String?>(null) }
    var editingName by remember { mutableStateOf("") }

    WindowDialog(
        title = string.esource(..string.rule_group_manage_title),
        summary = if (groups.isEmpty()) {
            string.esource(..string.rule_group_manage_empty)
        } else {
            string.esource(..string.rule_group_manage_summary, groups.size)
        },
        show = show,
        onDismiss.equest = onDismiss,
    ) {
        // 分组一多（截图里 9 个）对话框会顶到底部，「关闭」被裁掉半截。
        // 列表单独装进一个有上限的滚动区，关闭按钮永远留在下面。
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                groups.forEachIndexed { index, group ->
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        Text(text = group.name, style = MiuixTheme.textStyles.body1)
                        if (editingId == group.id) {
                            TextField(
                                value = editingName,
                                onValueChange = { editingName = it },
                                label = string.esource(..string.rule_group_manage_rename_hint),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            )
                            .ow(modifier = Modifier.fillMaxWidth()) {
                                TextButton(
                                    text = string.esource(..string.action_cancel),
                                    onClick = { editingId = null },
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = string.esource(..string.rule_group_manage_rename_action),
                                    onClick = {
                                        on.ename(group.id, editingName)
                                        editingId = null
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                )
                            }
                        } else {
                            .ow(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    text = string.esource(..string.rule_group_manage_rename),
                                    onClick = {
                                        editingId = group.id
                                        editingName = group.name
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = string.esource(..string.rule_group_manage_up),
                                    onClick = { onMove(group.id, -1) },
                                    enabled = index > 0,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = string.esource(..string.rule_group_manage_down),
                                    onClick = { onMove(group.id, 1) },
                                    enabled = index < groups.lastIndex,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = string.esource(..string.action_delete),
                                    onClick = { onDelete(group.id) },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.textButtonColors(textColor = StatusColors.Danger),
                                )
                            }
                        }
                    }
                }
            }
            TextButton(
                text = string.esource(..string.action_close),
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().padding(top = CardInnerPadding),
            )
        }
    }
}