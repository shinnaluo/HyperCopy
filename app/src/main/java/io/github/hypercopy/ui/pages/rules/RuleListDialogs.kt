package io.github.hypercopy.ui.pages.rules

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleGroupConfig
import io.github.hypercopy.data.rules.effectivePriorities
import io.github.hypercopy.ui.components.PackagePickerDialog

/**
 * 规则页那三个「跟选中项有关」的弹窗状态：优先级目录、包名选择、移动到分组。
 *
 * 以前这 7 个字段平铺在 970 行的 RulesPage 里，和云规则、批量选择、排序的状态混在一起；
 * 现在收进一个持有者，页面只调 `openPriority()` / `openMoveGroup()` 这类入口，弹窗连线
 * 全在 [RuleListDialogsHost] 里，改弹窗不用再翻页面。
 */
internal class RuleListDialogState {
    var showPriority by mutableStateOf(false)
        private set
    var priorityGroupId by mutableStateOf<String?>(null)
        private set

    /**
     * 选完包名之后要「给这个分组补一个候选应用」（非空）还是「把选中的规则换成这个包名」（空）。
     *
     * 曾经这里还有第二个字段 `pickingGroupId`，想着「替换某个分组里的全部规则」，但没有任何
     * 入口会把它设成非空——两个写入点都只写 null。它带出来的那条分支（按分组整组换包名）
     * 于是永远走不到，一并删了。
     */
    var addingVariantForGroupId by mutableStateOf<String?>(null)
        private set

    /**
     * 非空表示这次选包名是为了「整组换成同一个 App」，值是要换的那个分组。
     *
     * 和上面的「补候选」共用一个包名选择弹窗：选完之后一个往组里加一条，一个把整组的规则改目标，
     * 光看 `addingVariantForGroupId` 为空分不出来，得单独记。
     */
    var replacingGroupId by mutableStateOf<String?>(null)
        private set
    var showPackagePicker by mutableStateOf(false)
        private set

    var showMoveGroup by mutableStateOf(false)
        private set
    var newGroupName by mutableStateOf("")
        private set

    fun openPriority(groupId: String) {
        priorityGroupId = groupId
        showPriority = true
    }

    fun dismissPriority() {
        showPriority = false
    }

    /**
     * [group] 非空表示「给这个分组补一个候选应用」；[replaceGroup] 非空表示「把这个分组的规则
     * 整组换成同一个包名」。两者互斥，都不传时退回「把选中的规则换成这个包名」。
     */
    fun openPackagePicker(group: String? = null, replaceGroup: String? = null) {
        addingVariantForGroupId = group
        replacingGroupId = replaceGroup
        showPackagePicker = true
    }

    fun dismissPackagePicker() {
        showPackagePicker = false
        addingVariantForGroupId = null
        replacingGroupId = null
    }

    fun openMoveGroup() {
        showMoveGroup = true
    }

    fun dismissMoveGroup() {
        showMoveGroup = false
    }

    fun updateNewGroupName(value: String) {
        newGroupName = value
    }
}

/**
 * 优先级目录 / 包名选择 / 移动到分组三个弹窗的连线。
 *
 * 这里只管「弹窗什么时候开、开给谁」，业务（改优先级、补候选、换包名、移动分组）都由页面回调
 * 带 id 出去：弹窗自己不再直接摸 repository，也不再和页面的选中态抢状态。
 */
@Composable
internal fun RuleListDialogsHost(
    state: RuleListDialogState,
    rules: List<RuleConfig>,
    groupConfig: RuleGroupConfig,
    selectedRuleIds: Set<String>,
    onPickCell: (groupId: String, cell: RuleAppCell) -> Unit,
    onToggleCell: (cell: RuleAppCell, checked: Boolean) -> Unit,
    onVariantPicked: (groupId: String, packageName: String) -> Unit,
    onPackageReplaced: (ids: Set<String>, packageName: String) -> Unit,
    onMoveToGroup: (targetGroupId: String, ids: Set<String>) -> Unit,
    onCreateGroupAndMove: (categoryId: String?, name: String, ids: Set<String>) -> Unit,
) {
    val context = LocalContext.current

    // 首选应用 / 优先级目录：同一优先级可以放多个 App（含同一个 App 的多条正则），点一下就能提到第一优先级
    val priorityGroupId = state.priorityGroupId
    val priorityGroup = remember(groupConfig.groups, priorityGroupId) {
        priorityGroupId?.let { id -> groupConfig.groups.firstOrNull { it.id == id } }
    }
    // 这两个值必须 remember：appLabel 要查 PackageManager，而规则页在搜索输入、勾选、
    // 拖动排序时都会重组；priorityGroupId 在弹窗关掉后并不清空，不缓存就等于每帧都去查一遍包名
    val priorityCells = remember(rules, priorityGroupId) {
        val groupRules = priorityGroupId?.let { id -> rules.filter { it.groupKey == id } }.orEmpty()
        buildAppCells(groupRules, groupRules.effectivePriorities()) { rule -> appLabel(context, rule) }
    }
    PriorityDialog(
        show = state.showPriority,
        groupName = priorityGroup?.name.orEmpty(),
        cells = priorityCells,
        onDismiss = state::dismissPriority,
        onPickCell = { cell ->
            priorityGroupId?.let { onPickCell(it, cell) }
        },
        onToggleCell = onToggleCell,
        onAddVariant = {
            // 补候选应用：先记下是哪个分组，选完包名再回来
            state.openPackagePicker(priorityGroupId)
            state.dismissPriority()
        },
        onReplaceAll = {
            // 「整组换成同一个 App」换的是当前分组的全部规则，不能依赖批量勾选集
            state.openPackagePicker(replaceGroup = priorityGroupId)
            state.dismissPriority()
        },
    )

    PackagePickerDialog(
        show = state.showPackagePicker,
        title = stringResource(R.string.rule_package_picker_title),
        onDismissRequest = state::dismissPackagePicker,
        onPick = { pickedPackage ->
            val variantGroupId = state.addingVariantForGroupId
            val replaceGroupId = state.replacingGroupId
            state.dismissPackagePicker()
            if (variantGroupId != null) {
                onVariantPicked(variantGroupId, pickedPackage)
            } else {
                onPackageReplaced(replaceTargetIds(rules, replaceGroupId, selectedRuleIds), pickedPackage)
            }
        },
    )

    RuleMoveGroupDialog(
        show = state.showMoveGroup,
        categories = groupConfig.categories,
        groups = groupConfig.groups,
        selectedCount = selectedRuleIds.size,
        newGroupName = state.newGroupName,
        onNewGroupNameChange = state::updateNewGroupName,
        onDismiss = state::dismissMoveGroup,
        onApply = { targetId ->
            state.dismissMoveGroup()
            onMoveToGroup(targetId, selectedRuleIds)
        },
        onCreateGroup = { categoryId, name ->
            val trimmed = name.trim()
            if (trimmed.isNotEmpty() && selectedRuleIds.isNotEmpty()) {
                state.updateNewGroupName("")
                state.dismissMoveGroup()
                onCreateGroupAndMove(categoryId, trimmed, selectedRuleIds)
            }
        },
    )
}