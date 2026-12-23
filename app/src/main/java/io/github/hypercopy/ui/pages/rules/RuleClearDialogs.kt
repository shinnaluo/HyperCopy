package io.github.hypercopy.ui.pages.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.CloudIgnoreStore
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleGroupDef
import io.github.hypercopy.data.rules.RuleGroupRepository
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.cloudIgnoreEntries
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.StatusColors
import io.github.hypercopy.ui.framework.toast
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.window.WindowDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 删除 / 清空 / 清理停用 / 分组管理这几个「做了就回不去」的弹窗。
 *
 * 它们的共同点是动作都落在仓储上、结果只用一句提示收尾，页面除了开关状态没有别的事要做，
 * 所以整段搬出来：页面保留 `showXxx` 状态和「关框 + 清选中」这两步，剩下的读条数、
 * 存快照、写盘、提示都在这里，避免页面主函数里再堆一层 IO。
 */
@Composable
internal fun RuleClearDialogsHost(
    repository: RuleRepository,
    mutator: RuleMutator,
    rules: List<RuleConfig>,
    selectedIds: Set<String>,
    showDelete: Boolean,
    onDismissDelete: () -> Unit,
    onDeleteConfirmed: () -> Unit,
    showClearAll: Boolean,
    onDismissClearAll: () -> Unit,
    onClearAllConfirmed: () -> Unit,
    showClearDisabled: Boolean,
    onDismissClearDisabled: () -> Unit,
    onClearDisabledConfirmed: () -> Unit,
    onClearSnapshotAvailableChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val cloudIgnoreStore = remember { CloudIgnoreStore(context.applicationContext) }

    DeleteRulesDialog(
        show = showDelete,
        count = selectedIds.size,
        onDismiss = onDismissDelete,
        onConfirm = {
            val deleted = selectedIds.size
            onDeleteConfirmed()
            // 逐条删也要留快照：清空和清理停用都能恢复，唯独手选删除不行，删多了更没退路
            mutator.mutateFor({
                repository.snapshotBeforeClear()
                repository.deleteRules(selectedIds)
                // 手选删掉的云规则记一笔：不然「下载全部」会把它装回来，删一次装一次
                cloudIgnoreStore.ignore(cloudIgnoreEntries(rules.filter { it.id in selectedIds }))
                repository.clearSnapshotSize() > 0
            }) { canRestore ->
                onClearSnapshotAvailableChange(canRestore)
                context.toast(context.getString(ruleDeleteDoneRes(canRestore), deleted))
            }
        },
    )

    // 一条不留的出口：清空后规则库为空，重新导入规则包或从云规则下载都能补回来
    ClearRulesDialog(
        show = showClearAll,
        count = rules.size,
        onDismiss = onDismissClearAll,
        onConfirm = {
            val cleared = rules.size
            val ids = rules.map { it.id }.toSet()
            onClearAllConfirmed()
            // 先把整库抄一份快照再删：删错了还能从「更多 → 恢复上次清空」拿回来
            mutator.mutateFor({
                repository.snapshotBeforeClear()
                repository.deleteRules(ids)
                repository.clearSnapshotSize() > 0
            }) { canRestore ->
                onClearSnapshotAvailableChange(canRestore)
                context.toast(context.getString(ruleClearDoneRes(canRestore), cleared))
            }
        },
    )

    // 停用的那批通常就是「留着没用的」：只删它们，启用中的一条都不动
    val disabledRules = rules.filter { !it.enabled }
    ClearRulesDialog(
        show = showClearDisabled,
        count = disabledRules.size,
        onDismiss = onDismissClearDisabled,
        onConfirm = {
            val cleared = disabledRules.size
            val ids = disabledRules.map { it.id }.toSet()
            onClearDisabledConfirmed()
            // 停用的规则也许是「留着待用」的，删前同样留一份快照
            mutator.mutateFor({
                repository.snapshotBeforeClear()
                repository.deleteRules(ids)
                repository.clearSnapshotSize() > 0
            }) { canRestore ->
                onClearSnapshotAvailableChange(canRestore)
                context.toast(context.getString(R.string.rule_clear_disabled_done, cleared))
            }
        },
        titleRes = R.string.rule_dialog_clear_disabled_title,
        summaryRes = R.string.rule_dialog_clear_disabled_summary,
        confirmRes = R.string.action_clear,
    )
}

/**
 * 删除 / 清空完成后的文案：只有真留下快照才提「可以恢复」。
 *
 * 快照写盘失败时 `snapshotBeforeClear()` 返回 0，`canRestore` 就是 false，「更多」里也不会出现
 * 恢复入口。原来三支提示写死带「可恢复」的那一条，等于在最需要说清楚的那次给了一句做不到的承诺。
 */
internal fun ruleDeleteDoneRes(canRestore: Boolean): Int =
    if (canRestore) R.string.rule_delete_done_undoable else R.string.rule_delete_done

internal fun ruleClearDoneRes(canRestore: Boolean): Int =
    if (canRestore) R.string.rule_clear_done_undoable else R.string.rule_clear_done

/** 分组管理：改名、上下移、删除。改完统一回调一次，页面据此重读分组配置。 */
@Composable
internal fun RuleGroupManageDialogHost(
    groupRepository: RuleGroupRepository,
    groups: List<RuleGroupDef>,
    ruleCountOf: (String) -> Int,
    /** 分组删掉之后要顺手把组内规则的 groupKey 清掉，否则提示里的「移到『其他』」只是显示上的。 */
    onDetachGroupRules: (String) -> Unit,
    show: Boolean,
    onDismiss: () -> Unit,
    onGroupsChanged: () -> Unit,
) {
    val context = LocalContext.current
    // 分组配置的落盘要整份原子重写，改名/挪位/删组都走一次：不能在点击回调（主线程）里做
    val scope = rememberCoroutineScope()
    // 删除是不可逆的一步：先弹一句确认，并且告诉用户组里那些规则去哪了
    var pendingDeleteAll by remember { mutableStateOf<Pair<String, String>?>(null) }
    val pendingDelete = pendingDeleteAll
    GroupManageDialog(
        show = show,
        groups = groups,
        onDismiss = onDismiss,
        onRename = { groupId, name ->
            scope.launch {
                val renamed = withContext(Dispatchers.IO) { groupRepository.rename(groupId, name) }
                if (renamed) {
                    onGroupsChanged()
                } else {
                    context.toast(R.string.rule_group_manage_rename_failed)
                }
            }
        },
        onMove = { groupId, delta ->
            scope.launch {
                val moved = withContext(Dispatchers.IO) { groupRepository.move(groupId, delta) }
                if (moved) onGroupsChanged()
            }
        },
        onDelete = { groupId ->
            groups.firstOrNull { it.id == groupId }?.let { group ->
                pendingDeleteAll = group.id to group.name
            }
        },
    )
    if (pendingDelete != null) {
        val groupId = pendingDelete.first
        val groupName = pendingDelete.second
        val affected = ruleCountOf(groupId)
        WindowDialog(
            title = stringResource(R.string.rule_group_delete_title),
            summary = stringResource(R.string.rule_group_delete_summary, groupName, affected),
            show = true,
            onDismissRequest = { pendingDeleteAll = null },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(SpacingSm), modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = { pendingDeleteAll = null },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.action_delete),
                    onClick = {
                        pendingDeleteAll = null
                        scope.launch {
                            val deleted = withContext(Dispatchers.IO) { groupRepository.delete(groupId) }
                            if (deleted) {
                                onDetachGroupRules(groupId)
                                onGroupsChanged()
                                context.toast(
                                    context.getString(R.string.rule_group_manage_deleted, groupName, affected),
                                )
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(textColor = StatusColors.Danger),
                )
            }
        }
    }
}