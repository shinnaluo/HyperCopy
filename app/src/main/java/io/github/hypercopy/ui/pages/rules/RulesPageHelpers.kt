package io.github.hypercopy.ui.pages.rules

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.data.packageLabelOrNull
import io.github.hypercopy.data.rules.DefaultRuleGroups
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleGroupRepository
import io.github.hypercopy.data.rules.RuleTransfer
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.data.systemlink.SystemLinkRepository
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 规则页的纯逻辑与后台动作。
 *
 * 原来这些都挤在 RulesPage.kt 里，页面文件一个 1400 行既放布局又放线程/数据转换，
 * 改一处要翻半屏。这里只放「与界面无关」的部分：系统链接开关、App 显示名、规则合并、测试执行。
 */

/**
 * 改一个 App 的系统链接开关，返回刷新后的列表。
 *
 * 读改写要走 UserManager / PackageManager，统一丢到 IO 上跑；调用方在自己的 scope 里 `launch`
 * 再收结果，比原来「裸 thread + runOnUiThread 回调」少一层线程切换，异常也不会丢在后台线程里。
 */
internal suspend fun toggleSystemLinkApp(
    repository: SystemLinkRepository,
    userId: Int,
    app: SystemLinkApp,
    enabled: Boolean,
): List<SystemLinkApp> = withContext(Dispatchers.IO) {
    runCatching { repository.setLinkHandlingAllowed(userId, app.packageName, enabled) }
        .onFailure { HyperLog.d(SystemLinkLogTag, "toggle app system link failed", it) }
    runCatching { repository.readApps(userId) }
        .getOrElse { throwable ->
            HyperLog.d(SystemLinkLogTag, "reload system links failed", throwable)
            listOf(app)
        }
}

private const val SystemLinkLogTag = "SystemLink"

internal fun chineseOrdinal(index: Int): String = when (index) {
    1 -> "一"
    2 -> "二"
    3 -> "三"
    4 -> "四"
    5 -> "五"
    6 -> "六"
    7 -> "七"
    8 -> "八"
    9 -> "九"
    10 -> "十"
    else -> index.toString()
}

/** 「第一优先级」；英文环境下退回数字，避免出现中文数字。 */
@Composable
internal fun priorityTierLabel(tier: Int): String {
    val ordinal = if (Locale.getDefault().language.startsWith("zh")) chineseOrdinal(tier) else tier.toString()
    return stringResource(R.string.rule_priority_tier, ordinal)
}

/** 同一个 App 的多条规则（不同正则、甚至分在不同优先级层），界面上合并成一条显示。 */
internal data class RuleAppCell(
    val packageName: String,
    val label: String,
    val rules: List<RuleConfig>,
    val tier: Int,
)

/**
 * 组标题上「首选 xxx」真正该写的那些 App：第一层里还有启用规则的。
 *
 * 以前标题直接拿第一层全部候选，不管规则启没启用。首选那条停用之后，实际生效的是第二层，
 * 标题却还写着「首选 云取」，用户点进去看到的是另一个 App——标题和实际行为对不上。
 * 整层都停用时返回空列表：这时标题只报分组名和候选数，不再替用户点名。
 */
internal fun effectiveFirstTier(cells: List<RuleAppCell>): List<RuleAppCell> =
    cells.filter { cell -> cell.tier == 1 && cell.rules.any { it.enabled } }

internal fun buildAppCells(
    rules: List<RuleConfig>,
    tiers: List<Int>,
    label: (RuleConfig) -> String,
): List<RuleAppCell> {
    val cells = LinkedHashMap<String, RuleAppCell>()
    rules.forEachIndexed { index, rule ->
        val tier = tiers[index]
        // 只按 App 合并：以前 key 里还带层号，同一个 App 的正则落在两层（如淘宝、闲鱼）
        // 就会被拆成两行单条，既看不到「几条规则」也展不开，层级信息交给 tier 取最小层保留
        val key = rule.target.packageName.ifBlank { rule.id }
        val existing = cells[key]
        cells[key] = if (existing == null) {
            RuleAppCell(rule.target.packageName, label(rule), listOf(rule), tier)
        } else {
            existing.copy(rules = existing.rules + rule, tier = minOf(existing.tier, tier))
        }
    }
    // 层号是靠合并后的最小层算的，排一下序才能和「第 N 优先级」小标题对得上
    return cells.values.sortedBy { it.tier }
}

/**
 * 「整组换成同一个 App」到底改哪些规则。
 *
 * 入口在分组标题的首选应用弹窗里，文案是「整组换成同一个 App」，改的自然该是这个分组的全部规则；
 * 以前直接把批量勾选集传下去，而这条路径一般不在多选态，勾选集是空的，确认之后只提示
 * 「已更新 0 条规则的目标应用」。没有分组上下文时才退回勾选集。
 */
internal fun replaceTargetIds(
    rules: List<RuleConfig>,
    groupId: String?,
    selectedIds: Set<String>,
): Set<String> {
    if (groupId == null) return selectedIds
    return rules.filter { it.groupKey == groupId }.map { it.id }.toSet()
}

/**
 * App 显示名：装了就用系统标签，没装先查内置包名表，最后才退回规则名里的别名（「百度网盘（云取）」→「云取」）。
 *
 * 系统标签走 [packageLabelOrNull] 的进程内缓存，组合期反复调用不再每次都查 PackageManager。
 */
internal fun appLabel(context: android.content.Context, rule: RuleConfig): String {
    val packageName = rule.target.packageName
    if (packageName.isBlank()) return rule.name
    context.packageLabelOrNull(packageName)?.let { return it }
    DefaultRuleGroups.displayNameForPackage(packageName)?.let { return it }
    val alias = rule.name.substringAfter("（", "").substringBefore("）", "")
    if (alias.isNotBlank()) return alias
    return rule.name.substringBefore("（")
}
/**
 * 把选中的规则当文本发出去。
 *
 * 走 ACTION_SEND 的纯文本而不是文件：微信、笔记、聊天窗口都能直接接住，
 * 对方把这串 JSON 粘回「导入」框就完成一次增量合并，比传文件少两步。
 *
 * 抽出去的规则要把分组一起带上：只发规则的话，对方那边这些条目全落「未分组」，
 * 「一键更换该平台跳转应用」这类按组操作也就跟着失效了。只带这些规则实际用到的组。
 */
internal fun shareRules(context: android.content.Context, rules: List<RuleConfig>) {
    if (rules.isEmpty()) return
    val groups = RuleTransfer.groupsFor(rules, RuleGroupRepository(context.applicationContext).read().groups)
    val text = RuleTransfer.exportBundle(rules, groups = groups)
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_SUBJECT, context.getString(R.string.rule_share_subject, rules.size))
        putExtra(android.content.Intent.EXTRA_TEXT, text)
    }
    runCatching {
        context.startActivity(
            android.content.Intent.createChooser(send, context.getString(R.string.rule_share_chooser)),
        )
    }
}
