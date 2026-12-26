package io.github.hypercopy.ui.pages.rules

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleImportPlan
import io.github.hypercopy.data.rules.RuleImportResult
import io.github.hypercopy.data.rules.RuleGroupRepository
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleTransfer
import io.github.hypercopy.data.rules.firstSkipReason
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.framework.toastLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 规则改动的两个入口，和页面里的 `mutateRules` / `mutateRulesFor` 一一对应。
 *
 * 抽成接口是为了让 [RuleImportFlow] 这种独立流程也能走同一条「改完在 IO 回读」的路，
 * 不用把 `RuleRepository` 和重读规则的责任各抄一份。
 */
internal interface RuleMutator {
    fun mutate(block: () -> Unit)

    /**
     * [onError] 传 null 表示「这个入口没什么专门话要说」，由实现兜底弹一句「保存失败」。
     *
     * 以前这里的默认值是空实现，写盘失败就彻底安静：批量换应用、删除规则、点格子设首选
     * 这几个入口点了没反应，用户只能反复点——同一条工具条上的「移动分组」「批量启停」
     * 却会报「保存失败」，同一类失败两种反馈。
     */
    fun <T> mutateFor(
        block: () -> T,
        onError: ((Throwable) -> Unit)? = null,
        after: (T) -> Unit,
    )
}

/**
 * 真正落盘：先补分组，再合并规则。
 *
 * 顺序不能反。规则导入时会给自己没分组的条目按名称/包名推断一个新组，
 * 先把包里带的分组建好，这些 rule 的 `groupKey` 就已经能落到名字正确的组上；
 * 反过来则会先造出一批推断组，再跟包里那份分成两组。
 *
 * 补完分组再读一次分组表做一次换算：本地已经有同名组（id 不同）时，`merge` 不会再建一份，
 * 但规则挂的还是包里那个 id，换算之后才会落到用户自己的那个组上，而不是「未分组」。
 */
internal fun applyRulePlan(context: Context, plan: RuleImportPlan): RuleImportResult {
    val groups = RuleGroupRepository(context.applicationContext)
    val groupsAdded = groups.merge(plan.groups)
    val rules = RuleTransfer.remapGroupKeys(plan.rules, plan.groups, groups.read().groups)
    return RuleRepository(context.applicationContext).importRules(rules).copy(groupsAdded = groupsAdded)
}

/**
 * 「一条规则都没能导入」时该说什么。规则页和设置页共用，免得两边对同一份文件给出两种回执。
 *
 * 包里确实没有规则（空数组、选错文件）只说「没有可导入的规则」；
 * 包里有规则、但每条都被正则或目标校验挡下来时，要把条数和第一条原因一起说出来——
 * 否则用户手上那份文件明明有几十条，界面上只回一句「没有可导入的规则」。
 */
internal fun ruleImportNothingMessage(context: Context, plan: RuleImportPlan): String {
    val reason = firstSkipReason(plan.skipped)
        ?: return context.getString(R.string.rule_import_empty)
    return context.getString(R.string.rule_import_all_skipped, plan.skipped.size, reason)
}

/**
 * 导入结果的结论文案。两个入口共用，免得一边报「新建分组」、另一边漏报。
 */
internal fun ruleImportSummary(context: Context, result: RuleImportResult, skipped: Int): String = when {
    result.groupsAdded > 0 && skipped > 0 -> context.getString(
        R.string.rule_toast_import_groups_skipped,
        result.added,
        result.updated,
        result.unchanged,
        result.groupsAdded,
        skipped,
    )
    result.groupsAdded > 0 -> context.getString(
        R.string.rule_toast_import_groups,
        result.added,
        result.updated,
        result.unchanged,
        result.groupsAdded,
    )
    skipped > 0 -> context.getString(
        R.string.rule_toast_import_summary_skipped,
        result.added,
        result.updated,
        result.unchanged,
        skipped,
    )
    else -> context.getString(
        R.string.rule_toast_import_summary,
        result.added,
        result.updated,
        result.unchanged,
    )
}

/**
 * 规则页的导入流程：粘贴 / 选文件 → 解析算账 → 用户确认 → 增量合并。
 *
 * 这一段原来是页面主函数里的一大坨：一个 launcher 回调体带 IO 读文件，加上两个待确认状态
 * 和两个弹窗的接线，光读代码就要跳转四五次。搬出来后页面只剩「点导入 → 交给 flow」，
 * 是否真的写盘仍由用户在确认框里决定（规则包导入是增量：覆盖 / 新增 / 不动）。
 */
internal class RuleImportFlow(
    private val context: Context,
    private val scope: CoroutineScope,
    private val repository: RuleRepository,
    private val mutator: RuleMutator,
) {
    // 输入框里的内容要留着：确认框点了取消，重新打开导入还能接着改
    var importText by mutableStateOf("")
        private set
    // 先解析算账（覆盖几条 / 新增几条 / 几条不动），用户点头后才真正写盘
    var pendingPlan by mutableStateOf<RuleImportPlan?>(null)
        private set
    var pendingCounts by mutableStateOf<RuleImportResult?>(null)
        private set

    /** 分享 / 打开文件送进来的文本：只负责填框，导不导入仍由用户自己点。 */
    fun fill(text: String) {
        if (text.isNotBlank()) importText = text
    }

    fun updateText(text: String) {
        importText = text
    }

    /** 选文件：几十 KB 到几 MB 的 JSON，读文本不在主线程做。 */
    fun readFile(uri: Uri) {
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: throw IllegalStateException(context.getString(R.string.rule_transfer_stream_failed))
                }
            }
            text.onSuccess { importText = it }
                .onFailure {
                    context.toast(context.getString(R.string.rule_toast_import_failed, it.message.orEmpty()))
                }
        }
    }

    /**
     * 解析 + 算账。一条都不需要改时不再弹确认框，直接用一句提示收尾；
     * 需要改动时交给 [onNeedsConfirm]（页面据此收起导入框、弹出三分支确认）。
     */
    fun plan(onNeedsConfirm: () -> Unit) {
        val text = importText
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val plan = RuleTransfer.planImport(text, context)
                    plan to RuleTransfer.countImport(
                        plan = plan,
                        existing = repository.readRules(),
                        existingGroups = RuleGroupRepository(context.applicationContext).read().groups,
                    )
                }
            }
            outcome.onSuccess { (plan, counts) ->
                // 「包里没有规则」和「包里的规则全被校验挡下来」是两件事，后者要说清条数与原因
                if (plan.rules.isEmpty()) {
                    context.toastLong(ruleImportNothingMessage(context, plan))
                } else if (counts.added == 0 && counts.updated == 0 && counts.groupsAdded == 0) {
                    context.toast(context.getString(R.string.rule_import_all_same, counts.unchanged))
                } else {
                    pendingPlan = plan
                    pendingCounts = counts
                    onNeedsConfirm()
                }
            }.onFailure {
                context.toast(context.getString(R.string.rule_toast_import_failed, it.message.orEmpty()))
            }
        }
    }

    fun cancelConfirm() {
        pendingPlan = null
        pendingCounts = null
    }

    /** 确认导入：走页面的「改动 + 回读」入口，界面不会停在导入前的列表上。 */
    fun confirm() {
        val plan = pendingPlan ?: return
        mutator.mutateFor(
            block = { applyRulePlan(context, plan) },
            onError = { throwable ->
                pendingPlan = null
                pendingCounts = null
                context.toast(context.getString(R.string.rule_toast_import_failed, throwable.message.orEmpty()))
            },
        ) { result ->
            importText = ""
            pendingPlan = null
            pendingCounts = null
            context.toastLong(ruleImportSummary(context, result, plan.skipped.size))
        }
    }
}

/**
 * 导入入口与确认框两个弹窗。
 *
 * 页面只传「导入框现在开没开」和「点叉怎么关」，其余状态与动作都在 [RuleImportFlow] 里。
 */
@Composable
internal fun RuleImportDialogs(
    flow: RuleImportFlow,
    show: Boolean,
    onDismiss: () -> Unit,
    onPickFile: () -> Unit,
) {
    RuleImportDialog(
        show = show,
        importText = flow.importText,
        onImportTextChange = flow::updateText,
        onDismiss = onDismiss,
        onPickFile = onPickFile,
        onImport = { flow.plan(onNeedsConfirm = onDismiss) },
    )

    // 增量导入的确认框：把「覆盖 / 新增 / 不动」三个数字先摆出来，再让用户决定
    val plan = flow.pendingPlan
    val counts = flow.pendingCounts
    if (plan != null && counts != null) {
        RuleImportConfirmDialog(
            plan = plan,
            counts = counts,
            onDismiss = flow::cancelConfirm,
            onConfirm = flow::confirm,
        )
    }
}