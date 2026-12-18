package io.github.hypercopy.ui.pages.rules

import android.content.Context
import androidx.compose.runtime.Composable
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleGroupConfig
import io.github.hypercopy.data.rules.RuleGroupDef
import io.github.hypercopy.data.rules.RuleGroupRepository
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.framework.toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 规则页五个对话框的接线集中在这里：新增规则、优先级目录/包名/归组、分组管理、清空与删除、导入。
 *
 * 这些弹窗原来直接长在 `RulesPage` 的函数体末尾，页面因此同时背着列表状态和五套弹窗回调；
 * 抽出来之后页面只负责「什么时候把哪个弹窗打开」。
 *
 * 改动落地仍然走 [RuleMutator]：和页面里的列表改动是同一条路（IO 里改、改完回读），
 * 不在这里另开一套读写顺序。
 */
internal class RulesPageDialogWiring(
    val context: Context,
    val selectedCategory: RulePageCategory,
    val rules: List<RuleConfig>,
    val groupConfig: RuleGroupConfig,
    val selectedRuleIds: Set<String>,
    val listDialogs: RuleListDialogState,
    val importFlow: RuleImportFlow,
    val repository: RuleRepository,
    val groupRepository: RuleGroupRepository,
    val scope: CoroutineScope,
    val activeCategoryId: String?,
    val showAddRuleDialog: Boolean,
    val onDismissAddRuleDialog: () -> Unit,
    val showGroupManage: Boolean,
    val onDismissGroupManage: () -> Unit,
    val showDeleteDialog: Boolean,
    val onDismissDelete: () -> Unit,
    val showClearRulesDialog: Boolean,
    val onDismissClearAll: () -> Unit,
    val showClearDisabledDialog: Boolean,
    val onDismissClearDisabled: () -> Unit,
    val showImportDialog: Boolean,
    val onDismissImport: () -> Unit,
    val onPickImportFile: () -> Unit,
    val onSelectedRuleIdsChange: (Set<String>) -> Unit,
    val onGroupConfigChange: (RuleGroupConfig) -> Unit,
    val onClearSnapshotAvailableChange: (Boolean) -> Unit,
)

@Composable
internal fun RulesPageDialogHosts(wiring: RulesPageDialogWiring, mutator: RuleMutator) {
    AddRuleDialog(
        show = wiring.showAddRuleDialog,
        category = wiring.selectedCategory,
        onDismiss = wiring.onDismissAddRuleDialog,
    )

    // 首选应用 / 优先级目录、包名选择、移动到分组：连线在 RuleListDialogs，这里只给业务回调
    RuleListDialogsHost(
        state = wiring.listDialogs,
        rules = wiring.rules,
        groupConfig = wiring.groupConfig,
        selectedRuleIds = wiring.selectedRuleIds,
        onPickCell = { groupId, cell ->
            mutator.mutateFor(
                block = { wiring.repository.setAppFirstPriority(groupId, cell.packageName) },
            ) { changed ->
                wiring.context.toast(
                    wiring.context.getString(
                        if (changed) R.string.rule_toast_priority_set else R.string.rule_toast_priority_already,
                        cell.label,
                    ),
                )
            }
        },
        onToggleCell = { cell, checked ->
            // 整格开关要一次读一次写：逐条 setRuleEnabled 是每条约一次整库读 + 一次全量序列化写盘，
            // 网盘类这种 9 条一组的合并行点一下就写 9 遍，还要顺带触发 9 次触发索引同步。
            mutator.mutate { wiring.repository.setRulesEnabled(cell.rules.map { it.id }.toSet(), checked) }
        },
        onVariantPicked = { groupId, pickedPackage ->
            // 补充候选应用：复制组首规则的匹配条件，只换目标包名，插到第一优先级末尾
            val groupName = wiring.groupConfig.groups.firstOrNull { it.id == groupId }?.name.orEmpty()
            val shortPackage = pickedPackage.substringAfterLast('.')
            val variantName = if (groupName.isBlank()) shortPackage else "$groupName（$shortPackage）"
            mutator.mutateFor(
                block = { wiring.repository.addGroupVariant(groupId, pickedPackage, variantName) },
            ) { variant ->
                wiring.listDialogs.openPriority(groupId)
                if (variant == null) wiring.listDialogs.dismissPriority()
                wiring.context.toast(
                    wiring.context.getString(
                        if (variant != null) R.string.rule_toast_variant_added else R.string.rule_toast_variant_exists,
                        pickedPackage,
                    ),
                )
            }
        },
        onPackageReplaced = { groupId, ids, pickedPackage ->
            mutator.mutateFor(
                block = {
                    if (groupId != null) {
                        wiring.repository.replacePackageByGroup(groupId, pickedPackage)
                    } else {
                        wiring.repository.replaceTargetPackage(ids, pickedPackage)
                    }
                },
            ) { changed ->
                wiring.onSelectedRuleIdsChange(emptySet())
                wiring.context.toast(wiring.context.getString(R.string.rule_toast_package_replaced, changed))
            }
        },
        onMoveToGroup = { targetId, ids ->
            val target = wiring.groupConfig.groups.firstOrNull { it.id == targetId }
            if (target == null) {
                // 弹窗开着的时候分组被删掉了：别把规则写进一个不存在的分组，
                // 那会变成列表里查不到名字的「未分组」，看着像规则丢了
                wiring.context.toast(wiring.context.getString(R.string.rule_toast_group_missing))
            } else {
                mutator.mutateFor(
                    block = { wiring.repository.assignGroup(ids, targetId) },
                    onError = {
                        wiring.context.toast(wiring.context.getString(R.string.rule_toast_save_failed))
                    },
                ) {
                    wiring.onSelectedRuleIdsChange(emptySet())
                    wiring.context.toast(wiring.context.getString(R.string.rule_toast_group_moved, target.name))
                }
            }
        },
        onCreateGroupAndMove = { categoryId, name, ids ->
            val groupId = "custom.${System.currentTimeMillis()}"
            // 新建的分组归到当前选中的分类下，行为可预期
            val targetCategoryId = categoryId
                ?: wiring.groupConfig.categories.lastOrNull()?.id
                ?: "other"
            val maxSort = wiring.groupConfig.groups.filter { it.categoryId == targetCategoryId }
                .maxOfOrNull { it.sort } ?: 0
            val updated = wiring.groupConfig.copy(
                groups = wiring.groupConfig.groups + RuleGroupDef(
                    id = groupId,
                    name = name,
                    categoryId = targetCategoryId,
                    sort = maxSort + 1,
                ),
            )
            wiring.groupRepository.persist(updated)
            wiring.onGroupConfigChange(updated)
            // 新建分组并移动原来一声不响：列表只是换了个分组标题，用户不知道成没成
            mutator.mutateFor(
                block = { wiring.repository.assignGroup(ids, groupId) },
                onError = {
                    wiring.context.toast(wiring.context.getString(R.string.rule_toast_save_failed))
                },
            ) {
                wiring.onSelectedRuleIdsChange(emptySet())
                wiring.context.toast(wiring.context.getString(R.string.rule_toast_group_moved, name))
            }
        },
    )

    // 重复规则的处理只留诊断页一处出口：这里既弹窗又给按钮，和「规则库体检」重复，
    // 两边的停用/删除逻辑还得各维护一套。规则页只负责筛出来看。

    RuleGroupManageDialogHost(
        groupRepository = wiring.groupRepository,
        groups = wiring.groupConfig.groups
            .filter { it.categoryId == wiring.activeCategoryId }
            .sortedBy { it.sort },
        ruleCountOf = { groupId -> wiring.rules.count { it.groupKey == groupId } },
        onDetachGroupRules = { groupId ->
            mutator.mutate { wiring.repository.detachGroup(groupId) }
        },
        show = wiring.showGroupManage,
        onDismiss = wiring.onDismissGroupManage,
        // 分组配置文件不大，但也没必要在点击回调（主线程）里读盘
        onGroupsChanged = {
            wiring.scope.launch {
                wiring.onGroupConfigChange(withContext(Dispatchers.IO) { wiring.groupRepository.read() })
            }
        },
    )

    RuleClearDialogsHost(
        repository = wiring.repository,
        mutator = mutator,
        rules = wiring.rules,
        selectedIds = wiring.selectedRuleIds,
        showDelete = wiring.showDeleteDialog,
        onDismissDelete = wiring.onDismissDelete,
        onDeleteConfirmed = {
            wiring.onSelectedRuleIdsChange(emptySet())
            wiring.onDismissDelete()
        },
        showClearAll = wiring.showClearRulesDialog,
        onDismissClearAll = wiring.onDismissClearAll,
        onClearAllConfirmed = {
            wiring.onSelectedRuleIdsChange(emptySet())
            wiring.onDismissClearAll()
        },
        showClearDisabled = wiring.showClearDisabledDialog,
        onDismissClearDisabled = wiring.onDismissClearDisabled,
        onClearDisabledConfirmed = {
            wiring.onSelectedRuleIdsChange(emptySet())
            wiring.onDismissClearDisabled()
        },
        onClearSnapshotAvailableChange = wiring.onClearSnapshotAvailableChange,
    )

    RuleImportDialogs(
        flow = wiring.importFlow,
        show = wiring.showImportDialog,
        onDismiss = wiring.onDismissImport,
        onPickFile = wiring.onPickImportFile,
    )
}
